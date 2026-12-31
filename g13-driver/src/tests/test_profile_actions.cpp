#include "ConfigPath.h"
#include "MacroAction.h"
#include "ChordAction.h"
#include <filesystem>
#include <fstream>
#include <cassert>
#include <mutex>
#include <tuple>
#include <iostream>
#include <map>
#include <algorithm>
#include <csignal>
#include <libusb-1.0/libusb.h>
#include <unistd.h>
#include <fcntl.h>
#define private public
#include "G13.h"
#undef private
volatile sig_atomic_t daemon_keep_running = 1;
// Capture LCD and backlight reports without opening a device.
static std::vector<ScreenColor> backlight;
static std::vector<std::vector<unsigned char>> lcd_frames;
extern "C" int libusb_interrupt_transfer(libusb_device_handle*, unsigned char endpoint, unsigned char* data,
                                         int length, int* transferred, unsigned int) {
    assert(endpoint == G13_LCD_ENDPOINT && length == 992 && data[0] == 3);
    lcd_frames.emplace_back(data + 32, data + length);
    *transferred = length;
    return 0;
}
extern "C" int libusb_open(libusb_device*, libusb_device_handle**) { return LIBUSB_ERROR_NO_DEVICE; }
extern "C" int libusb_control_transfer(libusb_device_handle*, uint8_t, uint8_t, uint16_t report, uint16_t,
                                       unsigned char* data, uint16_t length, unsigned int) {
    if (report == 0x307) {
        assert(length == 5 && data[0] == 5);
        backlight.push_back({data[1], data[2], data[3]});
    }
    return length;
}


std::mutex eventsMutex;
std::vector<std::tuple<int,int,int>> events;
static int joystick_users = 0;
static int joystick_opens = 0;
static bool fail_joystick = false;
bool UInput::acquire_joystick() {
    if (fail_joystick) return false;
    ++joystick_users;
    ++joystick_opens;
    return true;
}
void UInput::release_joystick() {
    // A synchronized neutral frame has to reach the old device before teardown.
    std::lock_guard<std::mutex> lock(eventsMutex);
    assert(joystick_users > 0 && events.size() >= 3);
    assert((events[events.size() - 3] == std::tuple<int,int,int>{EV_ABS, ABS_X, 128}));
    assert((events[events.size() - 2] == std::tuple<int,int,int>{EV_ABS, ABS_Y, 128}));
    assert((events.back() == std::tuple<int,int,int>{EV_SYN, SYN_REPORT, 0}));
    --joystick_users;
}
void UInput::send_event(int type, int code, int value) {
    std::lock_guard<std::mutex> lock(eventsMutex);
    events.emplace_back(type, code, value);
}
static bool contains(int code, int value) {
    std::lock_guard<std::mutex> lock(eventsMutex);
    for (auto [type, c, v] : events) if (type == EV_KEY && c == code && v == value) return true;
    return false;
}
static bool contains_axis(int code, int value) {
    std::lock_guard<std::mutex> lock(eventsMutex);
    return std::find(events.begin(), events.end(), std::tuple<int,int,int>{EV_ABS, code, value}) != events.end();
}
static bool contains_center_frame() {
    std::lock_guard<std::mutex> lock(eventsMutex);
    for (size_t i = 0; i + 2 < events.size(); ++i)
        if (events[i] == std::tuple<int,int,int>{EV_ABS, ABS_X, 128}
                && events[i + 1] == std::tuple<int,int,int>{EV_ABS, ABS_Y, 128}
                && events[i + 2] == std::tuple<int,int,int>{EV_SYN, SYN_REPORT, 0}) return true;
    return false;
}
int main(int argc, char** argv) {
    assert(argc == 2);
    setenv("XDG_CONFIG_HOME", argv[1], 1);
    setenv("XDG_RUNTIME_DIR", argv[1], 1);
    auto check_lcd_frame = [&] {
        // Verify the GUI gets exactly the bitmap from the last USB payload.
        std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
        std::string line;
        while (std::getline(state, line)) {
            if (line.rfind("lcd-frame=", 0) != 0) continue;
            const auto& frame = lcd_frames.back();
            assert(line.size() == 10 + frame.size() * 2);
            for (size_t i = 0; i < frame.size(); ++i)
                assert(std::stoi(line.substr(10 + 2 * i, 2), nullptr, 16) == frame[i]);
            return;
        }
        assert(false && "missing LCD feedback");
    };
    std::string root = std::string(argv[1]) + "/g13";
    std::string proc = std::string(argv[1]) + "/proc";
    setenv("G13_PROC_ROOT", proc.c_str(), 1);
    std::filesystem::create_directories(root);
    std::filesystem::create_directories(proc);
    assert(!ConfigPath::activateGui());
    auto editor = root + "/editor.lock";
    int owner = open(editor.c_str(), O_CREAT | O_WRONLY, 0600);
    assert(owner >= 0);
    assert(!ConfigPath::activateGui()); // Leftover file after shutdown.
    // An independent open-file-description lock conflicts with the driver's POSIX query.
    struct flock lock{};
    lock.l_type = F_WRLCK;
    lock.l_whence = SEEK_SET;
    assert(fcntl(owner, F_OFD_SETLK, &lock) == 0);
    std::filesystem::last_write_time(editor, std::filesystem::file_time_type::clock::now() - std::chrono::hours(1));
    auto before = std::filesystem::last_write_time(editor);
    assert(ConfigPath::activateGui());
    assert(std::filesystem::last_write_time(editor) != before);
    close(owner);
    assert(!ConfigPath::activateGui());
    assert(!ConfigPath::shouldRestoreGui());
    std::ofstream(root + "/window.properties") << "# window state\nx=-1500\nopen=true\n";
    assert(ConfigPath::shouldRestoreGui());
    std::ofstream(root + "/window.properties") << "open=false\n";
    assert(!ConfigPath::shouldRestoreGui());
    assert(ConfigPath::getActiveProfileDir() == root);
    std::string id = "12345678-1234-1234-1234-123456789abc";
    std::string dir = root + "/profiles/" + id;
    std::filesystem::create_directories(dir);
    std::ofstream(dir + "/profile.properties") << "name=Test\napplication.0=example-game\n";
    assert(ConfigPath::getActiveProfileDir() == root); // incomplete imports are never loaded
    for (int i = 0; i < 4; ++i) std::ofstream(dir + "/bindings-" + std::to_string(i) + ".properties") << "color=255,255,255\n";
    std::ofstream(root + "/default-profile") << id << '\n';
    assert(ConfigPath::getActiveProfileDir() == dir);
    std::ofstream(root + "/default-profile") << "default\n";
    assert(ConfigPath::getActiveProfileDir() == root);
    std::filesystem::create_directories(proc + "/123");
    {
        std::ofstream command(proc + "/123/cmdline", std::ios::binary);
        const std::string value = "/games/example-game";
        command.write(value.c_str(), value.size() + 1);
    }
    assert(ConfigPath::getSelectedProfileId() == id); // running application wins
    std::ofstream(root + "/automatic-selection") << "disabled\n";
    assert(ConfigPath::getSelectedProfileId() == "default"); // disabled ignores running matches
    std::ofstream(root + "/default-profile") << id << '\n';
    assert(ConfigPath::getSelectedProfileId() == id); // disabled uses configured default
    std::ofstream(root + "/persistent-profile") << "default\n";
    assert(ConfigPath::getSelectedProfileId() == "default"); // manual override still wins
    std::filesystem::remove(root + "/persistent-profile");
    std::ofstream(root + "/default-profile") << "default\n";
    std::ofstream(root + "/automatic-selection") << "enabled\n";
    assert(ConfigPath::getSelectedProfileId() == id); // re-enable resumes matching
    std::string alphabetical_id = "00000000-0000-0000-0000-000000000001";
    std::string alphabetical_dir = root + "/profiles/" + alphabetical_id;
    std::filesystem::create_directories(alphabetical_dir);
    std::ofstream(alphabetical_dir + "/profile.properties") << "name=Aardvark\napplication.0=example-game\n";
    for (int i = 0; i < 4; ++i)
        std::ofstream(alphabetical_dir + "/bindings-" + std::to_string(i) + ".properties") << "color=255,255,255\n";
    assert(ConfigPath::getSelectedProfileId() == alphabetical_id); // deterministic priority when both match
    std::filesystem::remove_all(proc + "/123");
    std::ofstream(alphabetical_dir + "/profile.properties") << "name=Aardvark\napplication.0=native-game\n";
    std::filesystem::create_directories(proc + "/124");
    std::filesystem::create_symlink("/games/native-game", proc + "/124/exe");
    assert(ConfigPath::getSelectedProfileId() == alphabetical_id); // native executable link is detected
    std::filesystem::remove_all(proc + "/124");
    std::ofstream(alphabetical_dir + "/profile.properties") << "name=Aardvark\napplication.0=game.exe\n";
    std::filesystem::create_directories(proc + "/125");
    {
        std::ofstream command(proc + "/125/cmdline", std::ios::binary);
        for (const std::string token : {"/usr/bin/wine64-preloader", "\"C:\\Program Files\\Game\\GAME.EXE\"", "--option"})
            command.write(token.c_str(), token.size() + 1);
    }
    assert(ConfigPath::getSelectedProfileId() == alphabetical_id); // quoted Wine path, spaces, case
    std::ofstream(alphabetical_dir + "/profile.properties") << "name=Aardvark\napplication.0=GAME.EXE\n";
    {
        std::ofstream command(proc + "/125/cmdline", std::ios::binary);
        const std::string token = "/steam/compatdata/pfx/drive_c/Game/game.exe";
        command.write(token.c_str(), token.size() + 1);
    }
    assert(ConfigPath::getSelectedProfileId() == alphabetical_id); // Proton Unix path, reverse case
    std::ofstream(alphabetical_dir + "/profile.properties") << "name=Aardvark\napplication.0=Game\n";
    assert(ConfigPath::getSelectedProfileId() == "default"); // no partial Windows match
    std::ofstream(alphabetical_dir + "/profile.properties") << "name=Aardvark\napplication.0=NATIVE-GAME\n";
    std::filesystem::create_symlink("/games/native-game", proc + "/125/exe");
    assert(ConfigPath::getSelectedProfileId() == "default"); // Linux names remain case-sensitive
    std::filesystem::remove_all(proc + "/125");
    std::filesystem::remove_all(alphabetical_dir);
    std::filesystem::create_directories(proc + "/123");
    {
        std::ofstream command(proc + "/123/cmdline", std::ios::binary);
        const std::string value = "/games/example-game";
        command.write(value.c_str(), value.size() + 1);
    }
    std::ofstream(root + "/persistent-profile") << "default\n";
    assert(ConfigPath::getActiveProfileDir() == root); // persistence overrides a match
    std::ofstream(root + "/persistent-profile") << id << '\n';
    assert(ConfigPath::getActiveProfileDir() == dir);
    std::filesystem::remove(root + "/persistent-profile");
    std::filesystem::remove_all(proc + "/123");
    assert(ConfigPath::getActiveProfileDir() == root); // configured default fallback
    {
        // Match the locale's hour cycle and day order, omitting seconds and AM/PM.
        tm local{};
        local.tm_year = 126;
        local.tm_mon = 11;
        local.tm_mday = 30;
        local.tm_wday = 3;
        local.tm_hour = 21;
        local.tm_min = 5;
        assert(G13::clock_line(local, "%m/%d/%y", "%H:%M:%S") == "21:05 Wed 12/30 2026");
        assert(G13::clock_line(local, "%d.%m.%Y", "%T") == "21:05 Wed 30/12 2026");
        assert(G13::clock_line(local, "%Y-%m-%d", "%r") == "09:05 Wed 12/30 2026");
        local.tm_hour = 0;
        assert(G13::clock_line(local, "%d/%m/%Y", "%I:%M:%S %p") == "12:05 Wed 30/12 2026");
        assert(G13::clock_line(local, "%d/%m/%Y", "%H:%M") == "00:05 Wed 30/12 2026");

        G13 device(nullptr);
        device.loadBindings();
        device.loaded = 1;
        time_t minute = 1798675200;
        device.draw_idle_lcd(minute);
        assert(device.idle_profile == "Default");
        auto frames = lcd_frames.size();
        auto first = lcd_frames.back();
        device.draw_idle_lcd(minute + 1);
        device.update_display(std::chrono::steady_clock::now());
        check_lcd_frame();
        assert(lcd_frames.size() == frames);
        device.draw_idle_lcd(minute + 60);
        device.update_display(std::chrono::steady_clock::now());
        check_lcd_frame();
        assert(lcd_frames.size() == frames + 1 && lcd_frames.back() != first);
        assert(std::equal(first.begin(), first.begin() + 2 * 160, lcd_frames.back().begin()));
        std::ofstream(root + "/persistent-profile") << id << '\n';
        device.loadBindings();
        assert(device.idle_profile == "Test");
        std::ofstream(dir + "/profile.properties") << "name=Area\\: One\n";
        device.draw_idle_lcd(minute);
        assert(device.idle_profile == "Area: One");
        std::ofstream(dir + "/profile.properties") << "name=12345678901234567890 extra\n";
        device.draw_idle_lcd(minute);
        assert(device.idle_profile == "12345678901234567890");
        auto clipped = lcd_frames.back();
        device.update_display(std::chrono::steady_clock::now());
        check_lcd_frame();
        std::ofstream(dir + "/profile.properties") << "name=12345678901234567890\n";
        device.draw_idle_lcd(minute);
        assert(lcd_frames.back() == clipped);
        std::ofstream(dir + "/profile.properties") << "name=Test\napplication.0=example-game\n";
        device.loaded = 0;
    }
    std::ofstream(root + "/persistent-profile") << id << '\n';
    {
        G13 device(nullptr);
        std::ofstream(dir + "/bindings-0.properties") << "format=2\nG0=p,k.31\nG30=b,1\n";
        device.loadBindings();
        assert(std::filesystem::exists(std::string(argv[1]) + "/g13-state.properties"));
        {
            std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
            std::string contents((std::istreambuf_iterator<char>(state)), std::istreambuf_iterator<char>());
            assert(contents.find("profile=" + id) != std::string::npos && contents.find("layout=0") != std::string::npos);
        }
        assert(device.bindings_loaded);
        // Idle devices publish fresh status without changing hardware layout events.
        std::ofstream(std::string(argv[1]) + "/g13-state.properties") << "stale\n";
        device.last_profile_scan = 0;
        device.check_for_config_update();
        {
            std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
            std::string contents((std::istreambuf_iterator<char>(state)), std::istreambuf_iterator<char>());
            assert(contents.find("updated-at=") != std::string::npos);
            assert(contents.find("bindings-loaded=true") != std::string::npos);
        }
        device.actions[0]->set(1);
        assert(contains(31, 1));
        unsigned char report[5] = {};
        report[G13_KEY_M2 / 8] = 1 << (G13_KEY_M2 % 8);
        device.parse_key(G13_KEY_M2, report);
        assert(device.bindings == 1);
        {
            std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
            std::string contents((std::istreambuf_iterator<char>(state)), std::istreambuf_iterator<char>());
            assert(contents.find("layout=1") != std::string::npos);
            assert(!device.layout_event.empty());
            assert(contents.find("layout-event=" + device.layout_event) != std::string::npos);
        }
        const std::string first_layout_event = device.layout_event;
        device.parse_key(G13_KEY_M2, report); // held report must not publish another press
        assert(device.layout_event == first_layout_event);
        assert(contains(31, 0));
        unsigned char released[5] = {};
        device.parse_key(G13_KEY_M2, released);
        device.parse_key(G13_KEY_M2, report); // reselecting M2 still notifies the GUI
        assert(device.bindings == 1 && device.layout_event != first_layout_event);
        {
            std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
            std::string contents((std::istreambuf_iterator<char>(state)), std::istreambuf_iterator<char>());
            assert(contents.find("layout-event=" + device.layout_event) != std::string::npos);
        }
        const std::string reselected_event = device.layout_event;
        device.loadBindings(); // ordinary config reload must not look like a hardware press
        assert(device.layout_event == reselected_event);
        device.parse_key(G13_KEY_M2, released);
        unsigned char m1[5] = {};
        m1[G13_KEY_M1 / 8] = 1 << (G13_KEY_M1 % 8);
        device.parse_key(G13_KEY_M1, m1);
        assert(device.bindings == 0);
        device.parse_key(G13_KEY_M1, released);
        device.parse_key(G13_KEY_M2, report);
        assert(device.bindings == 1);
        device.parse_key(G13_KEY_M2, released);
        {
            std::lock_guard<std::mutex> lock(eventsMutex);
            events.clear();
        }
        device.actions[0]->set(1);
        assert(!contains(31, 1)); // absent entry must not survive bank change
        std::ofstream(dir + "/bindings-1.properties") << "format=2\nG30=p,k.272\nG0=b,2\n";
        device.loadBindings();
        device.parse_key(G13_KEY_M2, report);
        device.parse_key(G13_KEY_M2, released);
        assert(device.bindings == 1 && contains(272, 1) && contains(272, 0)); // M2 can be a mouse button
        unsigned char g1[5] = {};
        g1[G13_KEY_G1 / 8] = 1 << (G13_KEY_G1 % 8);
        device.parse_key(G13_KEY_G1, g1);
        assert(device.bindings == 2); // any physical key can select a layout
        std::ofstream(dir + "/bindings-2.properties") << "format=2\nG1=p,k.164\n";
        device.loadBindings();
        assert(device.stick_mode == STICK_KEYS);
        device.actions[1]->set(1);
        device.actions[1]->set(0);
        assert(contains(164, 1) && contains(164, 0)); // media key range is accepted
        std::ofstream(dir + "/bindings-2.properties") << "format=2\nstick=absolute\nG35=p,k.289\n";
        device.loadBindings();
        assert(device.stick_mode == STICK_ABSOLUTE); // imported joystick mode is applied per layout
        device.actions[35]->set(1);
        device.actions[35]->set(0);
        assert(contains(289, 1) && contains(289, 0));
        std::ofstream(root + "/bindings-2.properties") << "format=2\nG0=p,k.32\n";
        std::ofstream(root + "/persistent-profile") << "default\n";
        device.last_profile_scan = 0;
        device.check_for_config_update();
        assert(device.bindings == 2 && device.profile_directory == root);
        device.actions[0]->set(1);
        assert(contains(32, 1));
        std::ofstream(root + "/bindings-2.properties") << "format=2\nG0=p,k.33\n";
        device.check_for_config_update();
        assert(contains(32, 0));
        device.actions[0]->set(1);
        assert(contains(33, 1));
    }
    {
        std::filesystem::create_directories(root + "/commands");
        std::ofstream(root + "/commands/shared.properties") << "name=Shared\naction=p,k.48\n";
        std::ofstream(root + "/commands/layout.properties") << "name=Layout\naction=b,1\n";
        std::ofstream(root + "/commands/toggle.properties") << "name=Toggle\naction=s\nsequence=kd.49,d.60000,ku.49\nrepeatmode=toggle\nrepeatdelay=10\n";
        std::ofstream(root + "/bindings-0.properties") << "format=3\nG0=q,shared\nG1=q,shared\nG29=q,layout\nG2=q,toggle\nG3=q,../escape\n";
        G13 device(nullptr); device.loadBindings();
        assert(device.bank_targets[29] == 1 && device.bank_targets[30] == -1);
        device.actions[0]->set(1); device.actions[0]->set(0);
        device.actions[1]->set(1); device.actions[1]->set(0);
        assert(contains(48, 1) && contains(48, 0));
        device.actions[2]->set(1); device.actions[2]->set(0);
        for (int i = 0; i < 200 && !contains(49, 1); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        assert(contains(49, 1) && !contains(49, 0)); // toggle survives physical release
        device.actions[2]->set(1); device.actions[2]->set(0);
        assert(contains(49, 0)); // second press cancels even during a long delay
        device.actions[2]->set(1); device.actions[2]->set(0);
        device.loadBindings(); // profile/bank reload cancels a toggled command
        assert(contains(49, 0));
        std::ofstream(root + "/commands/shared.properties") << "name=Changed\naction=c,42,50\n";
        device.loadBindings();
        device.actions[0]->set(1); device.actions[0]->set(0);
        device.actions[1]->set(1); device.actions[1]->set(0);
        assert(contains(50, 1) && contains(50, 0));
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        device.actions[0]->set(1); // edit an actively held reusable chord
        std::ofstream(root + "/commands/shared.properties") << "name=Edited\naction=c,97,17\n";
        device.loadBindings();
        assert(contains(42, 0) && contains(50, 0));
        device.actions[0]->set(1);
        assert(contains(97, 1) && contains(17, 1) && !contains(17, 0));
        std::ofstream(root + "/persistent-profile") << id << '\n';
        device.last_profile_scan = 0;
        device.check_for_config_update();
        assert(device.profile_directory == dir && contains(97, 0) && contains(17, 0));
        std::ofstream(root + "/persistent-profile") << "default\n";
    }
    {
        using namespace std::chrono_literals;
        std::ofstream(root + "/commands/red.properties")
            << "name=Auto\\: Fire\naction=s\nsequence=d.60000\nrepeatmode=toggle\ncolor=255,0,0\n";
        std::ofstream(root + "/commands/green.properties")
            << "name=Heal\naction=s\nsequence=d.60000\nrepeatmode=pressed\ncolor=0,255,0\n";
        std::ofstream(root + "/commands/invalid.properties")
            << "name=Walk\naction=s\nsequence=d.60000\nrepeatmode=toggle\ncolor=0,999,0\n";
        std::ofstream(root + "/bindings-0.properties")
            << "format=3\ncolor=1,2,3\nG0=q,red\nG1=q,green\nG2=q,invalid\nG3=q,red\n";
        G13 device(nullptr);
        backlight.clear();
        device.loadBindings();
        auto check_screen = [&](const std::string& rgb) {
            std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
            std::string line;
            while (std::getline(state, line)) if (line == "screen-color=" + rgb) return;
            assert(false && "driver state did not follow the USB backlight");
        };
        check_screen("1,2,3");
        device.loaded = 1; // Only the mocked USB endpoints above can receive these frames.
        device.draw_idle_lcd();
        auto idle = lcd_frames.back();
        auto now = std::chrono::steady_clock::now();
        auto tap = [&](int key) { device.actions[key]->set(1); device.actions[key]->set(0); };
        tap(2);
        device.update_display(now);
        assert((device.lcd_names == std::vector<std::string>{"Walk"}));
        assert(lcd_frames.back() != idle);
        check_lcd_frame(); // An uncolored macro needs no backlight or key report to update the GUI.
        assert(backlight.size() == 1);
        tap(0);
        device.update_display(now);
        assert((device.lcd_names == std::vector<std::string>{"Auto: Fire", "Walk"}));
        auto two_names = lcd_frames.back();
        auto writes = lcd_frames.size();
        device.update_display(now + 249ms);
        assert(backlight.size() == 2);
        check_screen("255,0,0");
        device.update_display(now + 250ms);
        assert(backlight.size() == 3);
        check_screen("1,2,3");
        device.update_display(now + 500ms);
        assert(lcd_frames.size() == writes && lcd_frames.back() == two_names);
        check_lcd_frame();
        ScreenColor base{1,2,3}, red{255,0,0}, green{0,255,0};
        assert((backlight == std::vector<ScreenColor>{base, red, base, red}));

        device.actions[1]->set(1);
        tap(3); // A second assignment of red shares its time slot.
        device.update_display(now + 550ms);
        assert((device.lcd_names == std::vector<std::string>{"Auto: Fire", "Heal", "Walk"}));
        device.update_display(now + 666ms);
        assert(backlight.size() == 4);
        device.update_display(now + 667ms);
        check_screen("0,255,0");
        device.update_display(now + 833ms);
        assert(backlight.size() == 5);
        device.update_display(now + 834ms);
        check_screen("1,2,3");
        device.update_display(now + 1s);
        check_screen("255,0,0");
        device.update_display(now + 1167ms);
        check_screen("0,255,0");
        assert((backlight == std::vector<ScreenColor>{base, red, base, red, green, base, red, green}));
        device.actions[1]->set(0);
        device.update_display(now + 1200ms);
        assert(lcd_frames.back() == two_names);
        assert(backlight.back() == red);
        tap(0);
        tap(3);
        device.update_display(now + 1300ms);
        assert((device.lcd_names == std::vector<std::string>{"Walk"}));
        assert(backlight.back() == base);
        check_screen("1,2,3");
        tap(0);
        device.update_display(now + 1400ms);
        assert(backlight.back() == red);
        std::ofstream(root + "/commands/once.properties") << "action=s\nsequence=d.100\ncolor=0,0,255\n";
        std::ofstream(root + "/bindings-0.properties") << "format=3\ncolor=4,5,6\nG0=q,once\n";
        device.loadBindings();
        device.update_display(now + 10s);
        assert(device.lcd_names.empty() && !device.idle_clock.empty() && lcd_frames.back() != two_names);
        assert((backlight.back() == ScreenColor{4,5,6}));
        tap(0);
        device.update_display(now + 10s);
        assert((backlight.back() == ScreenColor{0,0,255}));
        for (int i = 0; i < 500 && device.actions[0]->running_macro(); ++i) std::this_thread::sleep_for(1ms);
        device.update_display(now + 10100ms);
        assert(device.lcd_names.empty() && !device.idle_clock.empty() && lcd_frames.back() != two_names);
        device.loaded = 0;
        assert((backlight.back() == ScreenColor{4,5,6}));
    }
    {
        using namespace std::chrono_literals;
        // Five macros without colors, including an old inline assignment.
        std::ofstream(root + "/macro-8.properties") << "name=Five\nsequence=d.60000\n";
        std::ofstream(root + "/bindings-0.properties")
            << "format=3\nG0=q,a\nG1=q,b\nG2=q,c\nG3=q,d\nG4=m,8,-1\n";
        for (auto name : {"a", "b", "c", "d"}) {
            std::ofstream(root + "/commands/" + name + ".properties")
                << "name=" << name << "\naction=s\nsequence=d.60000\nrepeatmode=toggle\n";
        }
        G13 device(nullptr);
        device.loadBindings();
        device.loaded = 1;
        auto now = std::chrono::steady_clock::now();
        auto tap = [&](int key) { device.actions[key]->set(1); device.actions[key]->set(0); };
        for (int key = 0; key < 4; ++key) tap(key);
        device.update_display(now);
        assert((device.lcd_names == std::vector<std::string>{"a", "b", "c", "d"}));
        auto first = lcd_frames.back();
        auto pixel = [](const auto& frame, int x, int y) { return frame[x + (y / 8) * 160] & (1 << (y % 8)); };
        for (int row = 0; row < 4; ++row) {
            bool ink = false;
            for (int y = 0; y < 9; ++y)
                for (int x = 0; x < 7; ++x) if (pixel(first, x, 11 * row + y)) ink = true;
            assert(ink);
        }
        device.update_display(now + 3s);
        assert(lcd_frames.back() == first);
        tap(4);
        device.update_display(now + 4s);
        assert(device.lcd_names.back() == "Five" && lcd_frames.back() == first);
        device.update_display(now + 5999ms);
        assert(lcd_frames.back() == first);
        device.update_display(now + 6s);
        assert(lcd_frames.back() != first && device.lcd_page == 4);
        check_lcd_frame();
        device.update_display(now + 8s);
        assert(lcd_frames.back() == first);
        check_lcd_frame();

        int pipe_fds[2];
        assert(pipe(pipe_fds) == 0);
        device.fifo_fd = pipe_fds[0];
        assert(write(pipe_fds[1], "New stats\n", 10) == 10);
        device.check_fifo();
        assert(lcd_frames.back() == first);
        for (int key = 0; key < 5; ++key) tap(key);
        device.update_display(now + 8100ms);
        auto restored = lcd_frames.back();
        check_lcd_frame();
        device.clear_lcd_buffer();
        device.write_text(2, 0, "New stats");
        assert(std::equal(restored.begin(), restored.end(), device.lcd_buffer));
        assert(write(pipe_fds[1], "\n", 1) == 1);
        device.check_fifo();
        assert(!device.idle_clock.empty() && lcd_frames.back() != restored);
        close(pipe_fds[1]);
        device.loaded = 0;
    }
    // Imported format-3 bank commands follow the physical M-key transition even
    // with a chord held and a macro waiting in a long delay.
    for (int switch_key : {G13_KEY_G1, G13_KEY_M2}) for (const char* mode : {"pressed", "toggle"}) {
        std::ofstream(root + "/commands/switch.properties") << "action=b,1\n";
        std::ofstream(root + "/commands/chord.properties") << "action=c,29,44\n";
        std::ofstream(root + "/commands/running.properties")
            << "action=s\nsequence=kd.18,d.60000,ku.18\nrepeatmode=" << mode << "\n";
        std::ofstream(root + "/bindings-0.properties")
            << "format=3\nG0=q,switch\nG30=q,switch\nG1=q,chord\nG2=q,running\n";
        std::ofstream(root + "/bindings-1.properties") << "format=3\nG1=p,k.32\n";
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        G13 device(nullptr); device.loadBindings();
        unsigned char held[5] = {}, released[5] = {};
        held[0] = (1 << G13_KEY_G2) | (1 << G13_KEY_G3);
        device.parse_key(G13_KEY_G2, held);
        device.parse_key(G13_KEY_G3, held);
        if (std::string(mode) == "toggle") device.parse_key(G13_KEY_G3, released);
        for (int i = 0; i < 200 && !contains(18, 1); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        assert(contains(29, 1) && contains(44, 1) && contains(18, 1) && !contains(18, 0));
        held[switch_key / 8] |= 1 << (switch_key % 8);
        auto started = std::chrono::steady_clock::now();
        device.parse_key(switch_key, held);
        assert(device.bindings == 1 && contains(29, 0) && contains(44, 0) && contains(18, 0));
        assert(std::chrono::steady_clock::now() - started < std::chrono::milliseconds(200));
        device.parse_key(switch_key, released);
        device.parse_key(G13_KEY_G2, released);
        device.parse_key(G13_KEY_G3, released);
        assert(!contains(32, 1)); // releasing an old binding must not press its replacement
        device.parse_key(G13_KEY_G2, held);
        device.parse_key(G13_KEY_G2, released);
        assert(contains(32, 1) && contains(32, 0));
    }
    for (const char* mode : {"none", "pressed", "toggle", "count"}) for (int transition = 0; transition < 3; ++transition) {
        std::ofstream(root + "/persistent-profile") << "default\n";
        std::ofstream(root + "/commands/lifecycle.properties")
            << "action=s\nsequence=kd.54,d.60000,ku.54\nrepeatmode=" << mode << "\nrepeatcount=3\nrepeatdelay=0\n";
        std::ofstream(root + "/bindings-0.properties") << "format=3\nG0=q,lifecycle\nG1=p,k.61\nG30=b,1\n";
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        {
            G13 device(nullptr); device.loadBindings();
            device.actions[0]->set(1);
            if (std::string(mode) != "pressed") device.actions[0]->set(0);
            device.actions[1]->set(1);
            for (int i = 0; i < 200 && !contains(54, 1); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
            assert(contains(54, 1) && contains(61, 1) && !contains(54, 0));
            if (transition == 0) device.handle_key_state(G13_KEY_M2, 1);
            if (transition == 1) {
                std::ofstream(root + "/persistent-profile") << id << '\n';
                device.last_profile_scan = 0; device.check_for_config_update();
            }
            if (transition != 2) assert(contains(54, 0) && contains(61, 0));
        }
        assert(contains(54, 0) && contains(61, 0)); // teardown also cancels every mode and releases passthrough keys
    }
    std::ofstream(root + "/persistent-profile") << "default\n";
    {
        auto count_event = [](int type, int code, int value) {
            std::lock_guard<std::mutex> lock(eventsMutex);
            return std::count(events.begin(), events.end(), std::tuple<int,int,int>{type, code, value});
        };
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        {
            MacroAction mixed("kd.42,kd.272,ku.272,d.50,kd.272,ku.272,wv.1,wv.-1,wh.-1,wh.1,ku.42,"
                              "kd.30,d.100,ku.30,kd.164,ku.164,kd.194,ku.194,kd.29,kd.17,ku.17,ku.29");
            mixed.set(1); mixed.set(0);
            for (int i = 0; i < 500 && count_event(EV_KEY, 29, 0) == 0; ++i)
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
            for (int value : {0, 1}) {
                for (int code : {42, 30, 164, 194, 29, 17}) assert(count_event(EV_KEY, code, value) == 1);
                assert(count_event(EV_KEY, 272, value) == 2);
            }
            for (int value : {-1, 1}) for (int axis : {REL_WHEEL, REL_HWHEEL})
                assert(count_event(EV_REL, axis, value) == 1);
        }
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        auto click_started = std::chrono::steady_clock::now();
        {
            MacroAction double_click("kd.272,ku.272,d.50,kd.272,ku.272");
            double_click.set(1); double_click.set(0);
            for (int i = 0; i < 200 && count_event(EV_KEY, 272, 0) < 2; ++i)
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
            assert(count_event(EV_KEY, 272, 1) == 2 && count_event(EV_KEY, 272, 0) == 2);
            assert(std::chrono::steady_clock::now() - click_started >= std::chrono::milliseconds(50));
        }
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        {
            MacroAction wheel("wv.1,wv.-1,wh.1,wh.-1");
            wheel.setRepeats(3); wheel.setRepeatDelay(5); wheel.set(1); wheel.set(0);
            for (int i = 0; i < 200 && count_event(EV_REL, REL_HWHEEL, -1) < 3; ++i)
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
            for (int value : {-1, 1}) for (int axis : {REL_WHEEL, REL_HWHEEL})
                assert(count_event(EV_REL, axis, value) == 3);
        }
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        {
            MacroAction invalid("kd.273,wh.0,ku.273"); invalid.set(1); invalid.set(0);
        }
        assert(!contains(273, 1)); // never play a partially understood sequence
        std::ofstream(root + "/persistent-profile") << "default\n";
        std::ofstream(root + "/commands/wheel.properties")
            << "action=s\nsequence=wv.1,wh.-1,kd.273,d.60000,ku.273\nrepeatmode=toggle\nrepeatdelay=75\n";
        std::ofstream(root + "/bindings-0.properties") << "format=3\nG0=q,wheel\nG1=p,k.274\n";
        G13 device(nullptr); device.loadBindings();
        device.actions[0]->set(1); device.actions[0]->set(0);
        for (int i = 0; i < 200 && !contains(273, 1); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        device.actions[1]->set(1);
        assert(contains(273, 1) && contains(274, 1));
        assert(count_event(EV_REL, REL_WHEEL, 1) == 1 && count_event(EV_REL, REL_HWHEEL, -1) == 1);
        device.loadBindings(); // cancellation during the long delay releases both macro and passthrough buttons
        assert(contains(273, 0) && contains(274, 0));
        assert(count_event(EV_REL, REL_WHEEL, 1) == 1 && count_event(EV_REL, REL_HWHEEL, -1) == 1);
    }
    {
        auto count = [](int code, int value) {
            std::lock_guard<std::mutex> lock(eventsMutex);
            return std::count(events.begin(), events.end(), std::tuple<int,int,int>{EV_KEY, code, value});
        };
        int before = count(51, 1);
        auto repeat_started = std::chrono::steady_clock::now();
        { MacroAction macro("kd.51,ku.51"); macro.setRepeats(3); macro.setRepeatDelay(10); macro.set(1); macro.set(0);
          for (int i = 0; i < 200 && count(51, 1) < before + 3; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1)); }
        assert(count(51, 1) == before + 3 && count(51, 0) == before + 3);
        assert(std::chrono::steady_clock::now() - repeat_started >= std::chrono::milliseconds(20));
        before = count(52, 1);
        MacroAction held("kd.52,ku.52"); held.setRepeats(1); held.setRepeatDelay(10); held.set(1);
        for (int i = 0; i < 200 && count(52, 1) < before + 2; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        assert(count(52, 1) >= before + 2); held.set(0);
        std::this_thread::sleep_for(std::chrono::milliseconds(20));
        int stopped = count(52, 1); std::this_thread::sleep_for(std::chrono::milliseconds(20));
        assert(count(52, 1) == stopped && count(52, 0) == stopped);
        held.set(1); held.set(0); held.set(1); // re-press during cancellation must restart
        for (int i = 0; i < 200 && count(52, 1) == stopped; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        assert(count(52, 1) > stopped); held.set(0);
        int zero_before = count(53, 1);
        auto zero_started = std::chrono::steady_clock::now();
        {
            MacroAction zero("kd.53,ku.53"); zero.setRepeats(3); zero.setRepeatDelay(0); zero.set(1); zero.set(0);
            for (int i = 0; i < 200 && count(53, 0) < zero_before + 3; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        }
        assert(count(53, 1) == zero_before + 3 && count(53, 0) == zero_before + 3);
        assert(std::chrono::steady_clock::now() - zero_started >= std::chrono::milliseconds(2));
        MacroAction toggle("kd.55,d.60000,ku.55"); toggle.setRepeats(-1);
        int toggle_before = count(55, 1);
        for (int i = 0; i < 30; ++i) {
            toggle.set(1); toggle.set(0);
            for (int wait = 0; wait < 200 && count(55, 1) < toggle_before + i + 1; ++wait)
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
            assert(count(55, 1) == toggle_before + i + 1);
            toggle.set(1); toggle.set(0); // cancel during the long delay and immediately allow another toggle
            assert(count(55, 0) == toggle_before + i + 1);
        }
    }
    {
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        ChordAction chord({42, 17});
        chord.set(1);
        assert(contains(42, 1) && contains(17, 1));
        assert(!contains(17, 0)); // hold until physical release or destruction
    }
    assert(contains(17, 0) && contains(42, 0));
    {
        MacroAction macro("kd.18,d.60000,ku.18");
        macro.set(1);
        for (int i = 0; i < 200 && !contains(18, 1); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        assert(contains(18, 1));
    } // must interrupt long delay and balance pressed key
    assert(contains(18, 0));
    for (int i = 0; i < 200; ++i) {
        MacroAction macro("kd.30,d.1,ku.30");
        macro.setRepeats(1);
        macro.set(1);
    } // exercises stop-before-worker-start race
    {
        G13 device(nullptr);
        device.handle_key_state(0, 1); // even an unassigned physical key is visible
        device.handle_key_state(35, 1);
        assert(device.hardware_pressed[0] && device.hardware_pressed[35]);
        const auto stamp = device.press_events[0];
        assert(stamp > 0);
        device.publish_state();
        assert(!device.input_state_dirty);
        device.handle_key_state(0, 1);
        assert(device.press_events[0] == stamp && !device.input_state_dirty);
        device.handle_key_state(0, 0);
        assert(!device.hardware_pressed[0] && device.press_events[0] == stamp && device.input_state_dirty);
        device.publish_state();
        {
            std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
            std::string contents((std::istreambuf_iterator<char>(state)), std::istreambuf_iterator<char>());
            assert(contents.find("pressed=35\n") != std::string::npos);
            assert(contents.find("press-events=" + std::to_string(stamp)) != std::string::npos);
        }
        device.stick_mode = STICK_ABSOLUTE;
        unsigned char stick[G13_REPORT_SIZE] = {};
        device.parse_joystick(stick);
        assert(device.hardware_pressed[36] && device.hardware_pressed[37]);
        stick[1] = 128; stick[2] = 128;
        device.parse_joystick(stick);
        assert(!device.hardware_pressed[36] && !device.hardware_pressed[37]);
        device.actions[1]->set(1);
        assert(!device.hardware_pressed[1]); // synthetic output does not masquerade as physical input
    }
    {
        auto clear_events = [] { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); };
        std::ofstream(root + "/persistent-profile") << "default\n";
        std::ofstream(root + "/bindings-0.properties") << "format=2\nstick=absolute\nG35=p,k.289\nG33=p,k.272\nG0=b,1\n";
        std::ofstream(root + "/bindings-1.properties") << "format=2\nstick=keys\nG36=p,k.17\nG39=p,k.31\nG33=p,k.273\n";
        unsigned char deflected[G13_REPORT_SIZE] = {}, centered[G13_REPORT_SIZE] = {};
        deflected[1] = 0; deflected[2] = 255;
        centered[1] = centered[2] = 128;
        clear_events();
        {
            G13 device(nullptr); device.loadBindings();
            assert(device.stick_mode == STICK_ABSOLUTE && contains_center_frame());
            assert(joystick_users == 1);
            int opens = joystick_opens;
            clear_events();
            device.parse_joystick(deflected);
            assert(contains_axis(ABS_X, 0) && contains_axis(ABS_Y, 255)); // raw full-range output
            device.handle_key_state(35, 1); device.handle_key_state(33, 1);
            assert(contains(289, 1) && contains(272, 1));
            clear_events();
            device.loadBindings(); // same-profile, same-mode edits reset old axes and held buttons
            assert(contains_center_frame() && contains(289, 0) && contains(272, 0));
            assert(joystick_users == 1 && joystick_opens == opens);
            assert(device.stick_mode == STICK_ABSOLUTE);
            clear_events();
            device.parse_joystick(deflected);
            assert(contains_axis(ABS_X, 0) && contains_axis(ABS_Y, 255)); // next report resumes current position
            device.handle_key_state(33, 0); device.handle_key_state(33, 1);
            assert(contains(272, 1)); // thumb binding survived reload
            clear_events();
            device.handle_key_state(0, 1); device.handle_key_state(0, 0); // G-key bank switch to mapped keys
            assert(device.bindings == 1 && device.stick_mode == STICK_KEYS);
            assert(joystick_users == 0);
            assert(contains_center_frame() && contains(272, 0));
            clear_events();
            device.parse_joystick(deflected);
            assert(contains(31, 1) && !contains_axis(ABS_X, 0) && !contains_axis(ABS_Y, 255));
            device.handle_key_state(33, 0); device.handle_key_state(33, 1);
            assert(contains(273, 1)); // destination thumb binding remains independent of stick mode
            std::ofstream(dir + "/bindings-1.properties") << "format=2\nstick=absolute\nG35=p,k.289\n";
            std::ofstream(root + "/persistent-profile") << id << '\n';
            clear_events(); device.last_profile_scan = 0; device.check_for_config_update();
            assert(device.profile_directory == dir && device.bindings == 1 && device.stick_mode == STICK_ABSOLUTE);
            assert(contains(31, 0) && contains(273, 0) && contains_center_frame()); // mapped -> analog
            ++opens;
            assert(joystick_users == 1 && joystick_opens == opens);
            device.parse_joystick(deflected);
            std::ofstream(root + "/bindings-1.properties") << "format=2\nstick=absolute\nG35=p,k.289\n";
            std::ofstream(root + "/persistent-profile") << "default\n";
            clear_events(); device.last_profile_scan = 0; device.check_for_config_update();
            assert(device.profile_directory == root && device.stick_mode == STICK_ABSOLUTE && contains_center_frame());
            assert(joystick_users == 1 && joystick_opens == opens);
            clear_events(); device.parse_joystick(centered);
            assert(contains_axis(ABS_X, 128) && contains_axis(ABS_Y, 128));
            assert(!device.hardware_pressed[36] && !device.hardware_pressed[37]
                    && !device.hardware_pressed[38] && !device.hardware_pressed[39]);
            device.parse_joystick(deflected); device.handle_key_state(35, 1);
            device.actions[2] = std::make_unique<MacroAction>("kd.20,d.60000,ku.20");
            static_cast<MacroAction*>(device.actions[2].get())->setRepeats(-1);
            device.actions[2]->set(1); device.actions[2]->set(0);
            for (int i = 0; i < 200 && !contains(20, 1); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
            assert(contains(20, 1) && !contains(20, 0));
            clear_events();
        } // disconnect/shutdown destruction centers axes, releases buttons and cancels macros
        assert(contains_center_frame() && contains(289, 0) && contains(20, 0));
        assert(joystick_users == 0);
    }
    {
        // Only effective assignments in the selected bank count. Even an unused
        // joystick command or a joystick on another bank must leave games alone.
        std::ofstream(root + "/commands/stick.properties") << "action=joystick\n";
        std::ofstream(root + "/commands/pad.properties") << "action=s\nsequence=kd.304,d.10,ku.304\n";
        std::ofstream(root + "/bindings-1.properties") << "stick=absolute\n";
        const std::string layout = root + "/bindings-0.properties";
        auto load = [&](G13& device, const std::string& assignments) {
            std::ofstream(layout) << "format=3\n" << assignments;
            device.loadBindings();
        };
        G13 device(nullptr);
        int opens = joystick_opens;
        load(device, "stick=keys\nG36=p,k.17\nG35=p,k.272\nG37=q,stick\n");
        assert(device.stick_mode == STICK_KEYS && joystick_users == 0 && joystick_opens == opens);
        load(device, "G36=q,stick\n"); // legacy direction command implies absolute mode
        assert(device.stick_mode == STICK_ABSOLUTE && joystick_users == 1);
        load(device, "stick=keys\nG35=q,stick\n"); // stick press remains independently assignable
        assert(device.stick_mode == STICK_KEYS && joystick_users == 1 && joystick_opens == opens + 1);
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        device.handle_key_state(35, 1);
        load(device, "G0=c,42,304\n");
        assert(contains(289, 0) && joystick_users == 1);
        load(device, "G0=q,pad\n");
        assert(joystick_users == 1 && joystick_opens == opens + 1);
        load(device, "G0=p,k.17\nG1=c,29,30\nG2=p,k.272\n");
        assert(joystick_users == 0);
        std::ofstream(root + "/macro-7.properties") << "sequence=kd.289,ku.289\n";
        load(device, "G0=m,7,0\n");
        assert(joystick_users == 1);
        load(device, "G0=q,missing\nG1=p,k.272\n");
        assert(joystick_users == 0);
        fail_joystick = true;
        load(device, "stick=absolute\nG1=p,k.30\n");
        assert(!device.bindings_loaded && joystick_users == 0);
        device.handle_key_state(1, 1);
        assert(contains(30, 1)); // joystick failure leaves keyboard output usable
        fail_joystick = false;
        load(device, "stick=absolute\n");
        assert(device.bindings_loaded && joystick_users == 1);
    }
    {
        // An unwritable configuration path must never acknowledge loaded bindings.
        G13 device(nullptr);
        device.loadBindings();
        assert(joystick_users == 1);
        std::string blocked = std::string(argv[1]) + "/blocked";
        std::ofstream(blocked) << "not a directory\n";
        setenv("XDG_CONFIG_HOME", blocked.c_str(), 1);
        unsigned char deflected[G13_REPORT_SIZE] = {};
        device.parse_joystick(deflected);
        { std::lock_guard<std::mutex> lock(eventsMutex); events.clear(); }
        device.loadBindings();
        assert(!device.bindings_loaded && contains_center_frame() && joystick_users == 0);
        std::ifstream state(std::string(argv[1]) + "/g13-state.properties");
        std::string contents((std::istreambuf_iterator<char>(state)), std::istreambuf_iterator<char>());
        assert(contents.find("bindings-loaded=false") != std::string::npos);
    }
    std::cout << "Native bank mapping, hardware input state, profile reload, chord lifetime and macro cancellation tests passed.\n";
}
