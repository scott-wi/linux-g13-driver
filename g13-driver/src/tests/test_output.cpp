#include "Output.h"
#include <linux/uinput.h>
#include <cassert>
#include <cstdarg>
#include <cstring>
#include <cerrno>
#include <vector>
#include <tuple>
#include <algorithm>
#include <iostream>

// Linker wrappers keep every uinput operation in memory; no real device is opened.
static int next_file = 101;
static bool fail_wheel = false;
static bool fail_joystick = false;
static std::vector<int> created, destroyed;
static std::vector<std::tuple<int, unsigned long, int>> capabilities;
static std::vector<std::tuple<int, int, int, int>> output;
static std::vector<int> closed;
extern "C" int __wrap_access(const char* path, int) {
    assert(std::strcmp(path, "/dev/input/uinput") == 0); return 0;
}
extern "C" int __wrap_open(const char* path, int, ...) {
    assert(std::strcmp(path, "/dev/input/uinput") == 0); return next_file++;
}
extern "C" int __wrap_ioctl(int file, unsigned long request, ...) {
    if (request == UI_DEV_CREATE) {
        if (fail_joystick && file > 102) { errno = EINVAL; return -1; }
        created.push_back(file);
        return 0;
    }
    if (request == UI_DEV_DESTROY) { destroyed.push_back(file); return 0; }
    va_list arguments; va_start(arguments, request); int value = va_arg(arguments, int); va_end(arguments);
    capabilities.emplace_back(file, request, value);
    if (fail_wheel && request == UI_SET_RELBIT && value == REL_WHEEL) { errno = EINVAL; return -1; }
    return 0;
}
extern "C" ssize_t __wrap_write(int file, const void* bytes, size_t size) {
    assert(file >= 101 && file < next_file);
    if (size == sizeof(input_event)) {
        const auto* event = static_cast<const input_event*>(bytes);
        output.emplace_back(file, event->type, event->code, event->value);
    } else assert(size == sizeof(uinput_user_dev));
    return size;
}
extern "C" int __wrap_close(int file) { closed.push_back(file); return 0; }

int main() {
    assert(UInput::create_uinput());
    assert(next_file == 103 && (created == std::vector<int>{101, 102})); // keyboard and pointer only
    UInput::send_event(EV_ABS, ABS_X, 128);
    UInput::send_event(EV_KEY, BTN_THUMB, 1);
    assert(output.empty() && next_file == 103);
    UInput::send_event(EV_SYN, SYN_REPORT, 0);
    assert(output.size() == 2);
    for (int axis : {REL_WHEEL, REL_HWHEEL})
        assert(std::find(capabilities.begin(), capabilities.end(), std::tuple<int, unsigned long, int>{102, UI_SET_RELBIT, axis}) != capabilities.end());
    for (int value : {-1, 1}) for (int axis : {REL_WHEEL, REL_HWHEEL}) {
        output.clear(); UInput::send_event(EV_REL, axis, value);
        assert(output.size() == 1 && (output[0] == std::tuple<int,int,int,int>{102, EV_REL, axis, value}));
    }
    output.clear(); UInput::send_event(EV_KEY, BTN_MIDDLE, 1); UInput::send_event(EV_KEY, BTN_MIDDLE, 0);
    assert(output.size() == 2 && std::get<0>(output[0]) == 102 && std::get<0>(output[1]) == 102);
    assert(UInput::acquire_joystick() && UInput::acquire_joystick());
    assert(next_file == 104 && created.size() == 3); // two handlers, one virtual device
    assert(std::find(capabilities.begin(), capabilities.end(),
            std::tuple<int,unsigned long,int>{103, UI_SET_ABSBIT, ABS_X}) != capabilities.end());
    output.clear(); UInput::send_event(EV_KEY, BTN_SOUTH, 1);
    assert(output.size() == 1 && std::get<0>(output.front()) == 103);
    UInput::release_joystick();
    assert(closed.empty() && destroyed.empty());
    output.clear(); UInput::send_event(EV_KEY, KEY_F24, 1); UInput::send_event(EV_ABS, ABS_X, 128);
    assert(output.size() == 2 && std::get<0>(output[0]) == 101 && std::get<0>(output[1]) == 103);
    output.clear(); UInput::send_event(EV_SYN, SYN_REPORT, 0);
    assert(output.size() == 3); // sync all three devices
    UInput::release_joystick();
    assert(closed == std::vector<int>{103} && destroyed == closed);
    output.clear();
    UInput::send_event(EV_ABS, ABS_X, 45);
    UInput::send_event(EV_KEY, BTN_THUMB, 0);
    UInput::send_event(EV_SYN, SYN_REPORT, 0);
    assert(output.size() == 2 && next_file == 104); // a sync or late event cannot recreate the joystick

    fail_joystick = true;
    assert(!UInput::acquire_joystick() && closed.back() == 104 && destroyed.size() == 1);
    output.clear();
    UInput::send_event(EV_KEY, KEY_W, 1);
    UInput::send_event(EV_REL, REL_Y, 3);
    assert(output.size() == 2 && std::get<0>(output[0]) == 101 && std::get<0>(output[1]) == 102);
    fail_joystick = false;
    assert(UInput::acquire_joystick() && created.back() == 105);
    UInput::close_uinput();
    assert((destroyed == std::vector<int>{103, 101, 102, 105}) && closed.size() == 5);
    UInput::close_uinput();
    assert(closed.size() == 5);
    next_file = 101; fail_wheel = true; closed.clear();
    assert(!UInput::create_uinput() && closed.size() == 2); // missing wheel capability is a fatal setup error
    std::cout << "Mocked uinput joystick lifetime, wheel capabilities, event routing and setup failures passed.\n";
}
