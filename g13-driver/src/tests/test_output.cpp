#include "Output.h"
#include <linux/uinput.h>
#include <cassert>
#include <cstdarg>
#include <cstring>
#include <cerrno>
#include <cstdio>
#include <string>
#include <vector>
#include <tuple>
#include <algorithm>
#include <iostream>

// Linker wrappers keep every uinput operation in memory; no real device is opened.
static int next_file = 101;
static bool fail_wheel = false;
static bool fail_events = false;
static std::vector<std::tuple<int, unsigned long, int>> capabilities;
static std::vector<std::tuple<int, int, int, int>> output;
static std::vector<int> closed;
static std::vector<std::string> logs;
extern "C" void __wrap_syslog(int, const char* format, ...) {
    char message[256];
    va_list arguments;
    va_start(arguments, format);
    std::vsnprintf(message, sizeof(message), format, arguments);
    va_end(arguments);
    logs.emplace_back(message);
}
extern "C" int __wrap_access(const char* path, int) {
    assert(std::strcmp(path, "/dev/input/uinput") == 0); return 0;
}
extern "C" int __wrap_open(const char* path, int, ...) {
    assert(std::strcmp(path, "/dev/input/uinput") == 0); return next_file++;
}
extern "C" int __wrap_ioctl(int file, unsigned long request, ...) {
    if (request == UI_DEV_CREATE || request == UI_DEV_DESTROY) return 0;
    va_list arguments; va_start(arguments, request); int value = va_arg(arguments, int); va_end(arguments);
    capabilities.emplace_back(file, request, value);
    if (fail_wheel && request == UI_SET_RELBIT && value == REL_WHEEL) { errno = EINVAL; return -1; }
    return 0;
}
extern "C" ssize_t __wrap_write(int file, const void* bytes, size_t size) {
    assert(file >= 101 && file <= 103);
    if (size == sizeof(input_event)) {
        if (fail_events) { errno = EBADF; return -1; }
        const auto* event = static_cast<const input_event*>(bytes);
        output.emplace_back(file, event->type, event->code, event->value);
    } else assert(size == sizeof(uinput_user_dev));
    return size;
}
extern "C" int __wrap_close(int file) { closed.push_back(file); return 0; }

int main() {
    assert(UInput::create_uinput());
    for (int axis : {REL_WHEEL, REL_HWHEEL})
        assert(std::find(capabilities.begin(), capabilities.end(), std::tuple<int, unsigned long, int>{102, UI_SET_RELBIT, axis}) != capabilities.end());
    for (int value : {-1, 1}) for (int axis : {REL_WHEEL, REL_HWHEEL}) {
        output.clear(); UInput::send_event(EV_REL, axis, value);
        assert(output.size() == 1 && (output[0] == std::tuple<int,int,int,int>{102, EV_REL, axis, value}));
    }
    output.clear(); UInput::send_event(EV_KEY, BTN_MIDDLE, 1); UInput::send_event(EV_KEY, BTN_MIDDLE, 0);
    assert(output.size() == 2 && std::get<0>(output[0]) == 102 && std::get<0>(output[1]) == 102);
    output.clear(); UInput::send_event(EV_KEY, KEY_F24, 1); UInput::send_event(EV_ABS, ABS_X, 128);
    assert(output.size() == 2 && std::get<0>(output[0]) == 101 && std::get<0>(output[1]) == 103);
    output.clear(); UInput::send_event(EV_SYN, SYN_REPORT, 0);
    assert(output.size() == 3); // sync all three devices
    fail_events = true;
    for (int report = 0; report < 100; ++report)
        UInput::send_event(EV_SYN, SYN_REPORT, 0);
    assert(logs.size() == 3);
    assert(logs[0].find("G13 Keyboard") != std::string::npos);
    assert(logs[1].find("G13 Pointer") != std::string::npos);
    assert(logs[2].find("G13 Joystick") != std::string::npos);
    fail_events = false;
    UInput::close_uinput(); assert(closed.size() == 3);
    next_file = 101; fail_wheel = true; closed.clear();
    assert(!UInput::create_uinput() && closed.size() == 3); // missing wheel capability is a fatal setup error
    std::cout << "Mocked uinput wheel capabilities, event routing and setup failure tests passed.\n";
}
