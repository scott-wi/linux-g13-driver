#include <iostream> 
#include <fstream>
#include <vector>
#include <sys/stat.h>
#include <stdio.h>
#include <string.h>
#include <signal.h>
#include <stdlib.h>
#include <unistd.h>
#include <libusb-1.0/libusb.h>
#include <iomanip>
#include <langinfo.h>
#include <linux/uinput.h>
#include <fcntl.h>
#include <algorithm>
#include <sstream>
#include <istream>
#include <map>
#include <cctype>
#include <chrono> 
#include <syslog.h> 

#include "Constants.h"
#include "G13.h"
#include "G13Action.h"
#include "PassThroughAction.h"
#include "MacroAction.h"
#include "ChordAction.h"
#include "Output.h"
#include "Font.h"
#include "ConfigPath.h" // NEW: Include Helper

extern volatile sig_atomic_t daemon_keep_running;
const int G13_MAX_MACROS = 200;

std::string trim_string(const std::string& str) {
    const std::string whitespace = " \t\n\r\f\v";
    size_t start = str.find_first_not_of(whitespace);
    if (start == std::string::npos) return "";
    size_t end = str.find_last_not_of(whitespace);
    return str.substr(start, end - start + 1);
}

G13::G13(libusb_device *device) {
    this->device = device;
    this->loaded = 0;
    this->bindings = 0;
    this->stick_mode = STICK_KEYS;
    this->last_config_mtime = 0;

    actions.resize(G13_NUM_KEYS);
    for (int i = 0; i < G13_NUM_KEYS; i++) {
        actions[i] = std::make_unique<G13Action>();
        bank_targets[i] = -1;
        bank_switch_held[i] = false;
    }

    if (libusb_open(device, &handle) != 0) {
        syslog(LOG_ERR, "Error opening G13 device");
        return;
    }

    if (libusb_kernel_driver_active(handle, 0) == 1) {
        if (libusb_detach_kernel_driver(handle, 0) == 0) {
            syslog(LOG_INFO, "Kernel driver detached");
        }
    }

    if (libusb_claim_interface(handle, 0) < 0) {
        syslog(LOG_ERR, "Cannot Claim Interface");
        return;
    }

    syslog(LOG_INFO, "Initializing G13 display...");
    unsigned char lcd_init_payload[] = { 0x01 };
    libusb_control_transfer(handle,
        (LIBUSB_REQUEST_TYPE_CLASS | LIBUSB_RECIPIENT_INTERFACE), 0x09, 0x0300, 0x0000,
        lcd_init_payload, sizeof(lcd_init_payload), 1000);

    display_color(layout_color);
    clear_lcd_buffer();
    this->loaded = 1;

    init_fifo();
}

G13::~G13() {
    // Release passthrough buttons and stop/join macros before losing the handler.
    for (auto& action : actions) if (action) action->set(0);
    actions.clear();
    if (loaded && !lcd_names.empty()) draw_idle_lcd();
    if (loaded && displayed_color != layout_color) display_color(layout_color);
    update_joystick(false);
    cleanup_fifo(); 
    if (!this->loaded) return;
    libusb_release_interface(this->handle, 0);
    libusb_close(this->handle);
}

void G13::start() {
    if (!this->loaded) return;
    loadBindings();
    keepGoing = 1;

    while (keepGoing && daemon_keep_running) {
        check_for_config_update();
        check_fifo();
        update_display(std::chrono::steady_clock::now());

        if (read() == -4) {
            break; 
        }
    }
    unlink(ConfigPath::getStatePath().c_str());
}

void G13::stop() {
    if (!this->loaded) return;
    keepGoing = 0;
}

// --- Live-Reload Implementation ---
void G13::check_for_config_update() {
    time_t now = time(nullptr);
    if (now != last_profile_scan) {
        last_profile_scan = now;
        const std::string selected = ConfigPath::getActiveProfileDir();
        if (selected != profile_directory) {
            // M1-M3 are device-wide mode buttons. Keep the selected mode when
            // automatic or persistent profile selection changes the profile;
            // silently returning to M1 makes the illuminated/expected mode and
            // the bindings emitted by the driver disagree.
            loadBindings();
            return;
        }
        if (lcd_names.empty() && !fifo_text) draw_idle_lcd(now);
        publish_state(); // Heartbeat also confirms an idle device is still serviced.
    }
    std::string filename = profile_directory + "/bindings-" + std::to_string(bindings) + ".properties";
    
    struct stat file_stat;
    if (stat(filename.c_str(), &file_stat) == 0) {
        if (file_stat.st_mtime != last_config_mtime || file_stat.st_mtim.tv_nsec != last_config_nsec) {
            syslog(LOG_INFO, "Config file change detected. Reloading...");
            loadBindings();
        }
    }
}

void G13::publish_state() {
    const std::string path = ConfigPath::getStatePath();
    const std::string temporary = path + ".tmp." + std::to_string(getpid());
    std::ofstream state(temporary, std::ios::trunc);
    if (!state.is_open()) return;
    state << "profile=" << active_profile_id << '\n'
          << "layout=" << bindings << '\n'
          << "layout-event=" << layout_event << '\n'
          << "lcd-frame=" << lcd_frame << '\n'
          << "screen-color=" << displayed_color[0] << ',' << displayed_color[1] << ',' << displayed_color[2] << '\n'
          << "bindings-loaded=" << (bindings_loaded ? "true" : "false") << '\n'
          << "updated-at=" << std::chrono::duration_cast<std::chrono::milliseconds>(
              std::chrono::system_clock::now().time_since_epoch()).count() << '\n';
    state << "pressed=";
    bool separator = false;
    for (int key = 0; key < G13_NUM_KEYS; ++key) if (hardware_pressed[key]) {
        if (separator) state << ',';
        state << key;
        separator = true;
    }
    state << "\npress-events=";
    for (int key = 0; key < G13_NUM_KEYS; ++key) {
        if (key) state << ',';
        state << press_events[key];
    }
    state << '\n';
    state.close();
    chmod(temporary.c_str(), 0600);
    if (rename(temporary.c_str(), path.c_str()) != 0) unlink(temporary.c_str());
    else {
        input_state_dirty = false;
        lcd_dirty = false;
    }
}

std::unique_ptr<Macro> G13::loadMacro(int num) {
    // NEW: Use ConfigPath helper
    std::string filename = profile_directory + "/macro-" + std::to_string(num) + ".properties";
    std::ifstream file(filename);

    if (!file.is_open()) return nullptr;

    auto macro = std::make_unique<Macro>();
    macro->setId(num);
    std::string macro_name, macro_sequence;

    std::string line;
    while (getline(file, line)) {
        std::string trimmed_line = trim_string(line);
        if (!trimmed_line.empty() && trimmed_line[0] != '#') {
            size_t eq_pos = trimmed_line.find('=');
            if (eq_pos != std::string::npos) {
                std::string key = trim_string(trimmed_line.substr(0, eq_pos));
                std::string value = trim_string(trimmed_line.substr(eq_pos + 1));
                if (key == "name") macro_name = value;
                else if (key == "sequence") macro_sequence = value;
            }
        }
    }
    macro->setName(macro_name);
    macro->setSequence(macro_sequence);
    return macro;
}

// Properties.store escapes punctuation and non-ASCII characters. The LCD
// font only has printable ASCII glyphs.
static std::string lcd_text(const std::string& value) {
    std::string name;
    for (size_t i = 0; i < value.size(); ++i) {
        unsigned char c = value[i];
        if (c == '\\' && i + 1 < value.size()) {
            c = value[++i];
            if (c == 'u' && i + 4 < value.size()) {
                i += 4;
                c = '?';
            } else if (c == 'n' || c == 'r' || c == 't' || c == 'f') {
                c = ' ';
            }
        } else if ((c & 0xc0) == 0x80) continue; // UTF-8 continuation byte
        name += c >= 32 && c <= 126 ? c : '?';
    }
    return name;
}

static std::string lcd_name(const std::string& value, int key) {
    return value.empty() ? "Macro " + std::to_string(key + 1) : lcd_text(value);
}

static std::optional<ScreenColor> parse_color(const std::string& value) {
    std::istringstream input(value);
    int r, g, b;
    char first, second;
    if (!(input >> r >> first >> g >> second >> b) || first != ',' || second != ',' ||
        !(input >> std::ws).eof() || r < 0 || r > 255 || g < 0 || g > 255 || b < 0 || b > 255)
        return std::nullopt;
    return ScreenColor{r, g, b};
}

void G13::parse_bindings_from_stream(std::istream& stream) {
    std::ostringstream raw;
    raw << stream.rdbuf();
    const std::string contents = raw.str();
    bool modern_format = false;
    bool explicit_stick_mode = false;
    std::istringstream format_lines(contents);
    std::string line;
    while (std::getline(format_lines, line)) {
        auto equals = line.find('=');
        if (equals == std::string::npos) continue;
        std::string key = trim_string(line.substr(0, equals));
        std::string value = trim_string(line.substr(equals + 1));
        if (key == "format" && (value == "2" || value == "3")) modern_format = true;
        if (key == "stick") explicit_stick_mode = true;
    }
    if (!modern_format)
        for (int key = G13_KEY_M1; key <= G13_KEY_M3; ++key) bank_targets[key] = key - G13_KEY_M1;

    std::istringstream lines(contents);
    while (std::getline(lines, line)) {
        std::string trimmed_line = trim_string(line);
        if (trimmed_line.empty() || trimmed_line[0] == '#') continue;
        size_t eq_pos = trimmed_line.find('=');
        if (eq_pos == std::string::npos) continue;
        std::string key = trim_string(trimmed_line.substr(0, eq_pos));
        std::string value = trim_string(trimmed_line.substr(eq_pos + 1));

        if (key == "color") {
            if (auto color = parse_color(value)) layout_color = *color;
        }
        else if (key == "stick") {
            stick_mode = value == "absolute" ? STICK_ABSOLUTE : STICK_KEYS;
        }
        else if (!key.empty() && key.rfind("G", 0) == 0) {
            try {
                int gKey = std::stoi(key.substr(1));
                if (value.rfind("q,", 0) == 0) {
                    std::string id = value.substr(2);
                    if (id.empty() || id.size() > 80 || !std::all_of(id.begin(), id.end(), [](unsigned char c) {
                        return std::isalnum(c) || c == '-';
                    })) continue;
                    std::ifstream command(profile_directory + "/commands/" + id + ".properties");
                    std::map<std::string, std::string> fields;
                    std::string entry;
                    while (std::getline(command, entry)) {
                        auto equals = entry.find('=');
                        if (equals != std::string::npos) fields[trim_string(entry.substr(0, equals))] = trim_string(entry.substr(equals + 1));
                    }
                    value = fields["action"];
                    if (gKey < 0 || gKey >= G13_NUM_KEYS) continue;
                    if (value == "s") {
                        auto action = std::make_unique<MacroAction>(fields["sequence"],
                                MacroDisplay{lcd_name(fields["name"], gKey), parse_color(fields["color"])});
                        std::string mode = fields["repeatmode"];
                        int repeat = mode == "toggle" ? -1 : mode == "pressed" ? 1 : mode == "count" ? std::stoi(fields["repeatcount"]) : 0;
                        if (mode == "count" && (repeat < 2 || repeat > 100000)) continue;
                        action->setRepeats(repeat);
                        int pause = fields["repeatdelay"].empty() ? 0 : std::stoi(fields["repeatdelay"]);
                        action->setRepeatDelay(std::clamp(pause, 0, 60000));
                        actions[gKey] = std::move(action);
                        continue;
                    }
                    if (value == "joystick") {
                        if (gKey == 35) value = "p,k.289";
                        else if (gKey >= 36 && gKey <= 39) { if (!explicit_stick_mode) stick_mode = STICK_ABSOLUTE; }
                        else continue;
                    }
                }
                std::stringstream ss(value);
                std::string type;
                if (!std::getline(ss, type, ',')) continue;
                type = trim_string(type);

                if (type == "p") { 
                    std::string keytype_str;
                    if (!std::getline(ss, keytype_str, ',')) continue;
                    keytype_str = trim_string(keytype_str);
                    if (keytype_str.rfind("k.", 0) == 0) {
                        int keycode = std::stoi(keytype_str.substr(2));
                        if (gKey >= 0 && gKey < G13_NUM_KEYS) {
                            if (keycode >= 1 && keycode <= KEY_MAX)
                                actions[gKey] = std::make_unique<PassThroughAction>(keycode);
                        }
                    }
                }
                else if (type == "b") {
                    std::string target;
                    if (!std::getline(ss, target, ',')) continue;
                    int bank = std::stoi(trim_string(target));
                    if (bank >= 0 && bank < 3 && gKey >= 0 && gKey < G13_NUM_KEYS)
                        bank_targets[gKey] = bank;
                }
                else if (type == "c") {
                    std::vector<int> codes;
                    std::string token;
                    while (std::getline(ss, token, ',')) {
                        int code = std::stoi(token);
                        if (code < 1 || code > KEY_MAX) throw std::invalid_argument("Invalid chord key");
                        codes.push_back(code);
                    }
                    if (!codes.empty() && gKey >= 0 && gKey < G13_NUM_KEYS)
                        actions[gKey] = std::make_unique<ChordAction>(std::move(codes));
                }
                else if (type == "m") { 
                    std::string macroId_str, repeats_str;
                    if (!std::getline(ss, macroId_str, ',') || !std::getline(ss, repeats_str, ',')) continue;
                    int macroId = std::stoi(trim_string(macroId_str));
                    int repeats = std::stoi(trim_string(repeats_str));

                    if (macroId >= 0 && macroId < G13_MAX_MACROS) {
                        auto macro = loadMacro(macroId);
                        if (macro && gKey >= 0 && gKey < G13_NUM_KEYS) {
                            actions[gKey] = std::make_unique<MacroAction>(macro->getSequence(),
                                    MacroDisplay{lcd_name(macro->getName(), gKey), std::nullopt});
                            static_cast<MacroAction*>(actions[gKey].get())->setRepeats(repeats);
                        }
                    }
                }
            } catch (...) {}
        }
    }
}

void G13::loadBindings() {
    bindings_loaded = false;
    // Snapshot the directory so the bank and all referenced macros come from one profile.
    profile_directory = ConfigPath::getActiveProfileDir();
    const std::string directory_name = profile_directory.substr(profile_directory.find_last_of('/') + 1);
    active_profile_id = directory_name.size() == 36 ? directory_name : "default";
    ConfigPath::ensureConfigDirExists();
    std::string filename = profile_directory + "/bindings-" + std::to_string(bindings) + ".properties";
    // Missing entries must become unassigned rather than retain the preceding bank's actions.
    for (auto& action : actions) {
        if (action) action->set(0);
        action = std::make_unique<G13Action>();
    }
    std::fill(std::begin(bank_targets), std::end(bank_targets), -1);
    stick_mode = STICK_KEYS;

    // Update timestamp for Live-Reload
    struct stat file_stat;
    if (stat(filename.c_str(), &file_stat) == 0) {
        last_config_mtime = file_stat.st_mtime;
        last_config_nsec = file_stat.st_mtim.tv_nsec;
    }

    std::ifstream file(filename);
    if (!file.is_open()) {
        syslog(LOG_WARNING, "Config file not found: %s. Creating defaults.", filename.c_str());
        
        // --- Create Default File ---
        // If the file doesn't exist, we write the default settings to it
        // so the user has something to edit in ~/.config/g13/
        std::ofstream outfile(filename);
        if (outfile.is_open()) {
             const std::string default_bindings = R"RAW(
# Default G13 Key Bindings
format=2
G19=p,k.42
G18=p,k.18
G17=p,k.16
G16=p,k.10
G9=p,k.3
G15=p,k.9
G8=p,k.2
G14=p,k.8
G7=p,k.15
G13=p,k.7
G12=p,k.6
G6=p,k.46
G11=p,k.5
G5=p,k.76
G10=p,k.4
G4=p,k.75
G3=p,k.81
G2=p,k.80
G1=p,k.79
G0=p,k.1
G39=p,k.31
color=0,0,255
G38=p,k.32
G37=p,k.30
G36=p,k.17
G35=p,k.11
G34=p,k.72
G33=p,k.71
G32=p,k.62
G31=b,2
G30=b,1
G29=b,0
G23=p,k.58
G22=p,k.57
G21=p,k.57
G20=p,k.50
)RAW";
            outfile << default_bindings;
            outfile.close();
            
            // Now parse what we just wrote
            std::stringstream ss(default_bindings);
            parse_bindings_from_stream(ss);
            bindings_loaded = true;
        } else {
            syslog(LOG_ERR, "Could not create config file: %s", filename.c_str());
        }
    }
    else {
        syslog(LOG_INFO, "Loading config file: %s", filename.c_str());
        parse_bindings_from_stream(file);
        bindings_loaded = !file.bad();
        file.close();
    }
    // Resolve the entire active bank before changing the device, including legacy
    // analog directions and buttons referenced indirectly through commands.
    cycle_start.reset();
    display_color(layout_color);
    update_joystick(bindings_loaded && needs_joystick());
    if (loaded && lcd_names.empty() && !fifo_text) draw_idle_lcd();
    publish_state();
}

void G13::update_display(std::chrono::steady_clock::time_point now) {
    // Sample each worker once so the text and backlight see the same active set.
    color_cycle.clear();
    std::vector<std::string> names;
    for (const auto& action : actions) {
        const auto* macro = action->running_macro();
        if (!macro) continue;
        if (std::find(names.begin(), names.end(), macro->name) == names.end())
            names.push_back(macro->name);
        auto color = macro->color;
        if (!color || *color == layout_color) continue;
        if (std::find(color_cycle.begin(), color_cycle.end(), *color) == color_cycle.end())
            color_cycle.push_back(*color);
    }
    update_macro_lcd(std::move(names), now);
    const auto previous = displayed_color;
    update_backlight(now);
    // Uncolored macros and page changes can update the LCD between input reports.
    if (lcd_dirty || displayed_color != previous) publish_state();
}

void G13::update_backlight(std::chrono::steady_clock::time_point now) {
    if (color_cycle.empty()) {
        cycle_start.reset();
        if (displayed_color != layout_color) display_color(layout_color);
        return;
    }

    // Keep each rotation on the same beat even when a USB read returns late.
    constexpr std::chrono::steady_clock::duration beat = std::chrono::milliseconds(500);
    if (!cycle_start) cycle_start = now;
    color_cycle.push_back(layout_color);
    const auto phase = (now - *cycle_start) % beat;
    const auto slots = static_cast<int>(color_cycle.size());
    const auto slot = phase * slots / beat;
    next_color_change = now - phase + beat * (slot + 1) / slots;
    if (displayed_color != color_cycle[slot]) display_color(color_cycle[slot]);
}

void G13::display_color(ScreenColor color) {
    auto [red, green, blue] = color;
    unsigned char usb_data[] = { 5, (unsigned char)red, (unsigned char)green, (unsigned char)blue, 0 };
    libusb_control_transfer(handle, LIBUSB_REQUEST_TYPE_CLASS | LIBUSB_RECIPIENT_INTERFACE, 9, 0x307, 0, usb_data, 5, 1000);
    displayed_color = color;
}

int G13::read() {
    // (Existing read implementation)
    unsigned char buffer[G13_REPORT_SIZE];
    int size;
    using namespace std::chrono_literals;
    auto timeout = 100ms;
    if (cycle_start) {
        auto remaining = next_color_change - std::chrono::steady_clock::now();
        timeout = std::clamp(std::chrono::ceil<std::chrono::milliseconds>(remaining), 1ms, timeout);
    }
    int error = libusb_interrupt_transfer(handle, LIBUSB_ENDPOINT_IN | G13_KEY_ENDPOINT, buffer, G13_REPORT_SIZE, &size, timeout.count());

    if (error == LIBUSB_ERROR_NO_DEVICE) {
        syslog(LOG_ERR, "G13 device disconnected.");
        return -4; 
    }
    
    if (error && error != LIBUSB_ERROR_TIMEOUT) {
        syslog(LOG_ERR, "Error while reading keys: %s", libusb_error_name(error));
        return -1;
    }

    if (size == G13_REPORT_SIZE) {
        parse_joystick(buffer);
        parse_keys(buffer);
        if (input_state_dirty) publish_state();
        UInput::send_event(EV_SYN, SYN_REPORT, 0);
    }
    return 0;
}

bool G13::needs_joystick() const {
    if (stick_mode == STICK_ABSOLUTE) return true;
    for (int key = 0; key < G13_NUM_KEYS; ++key) {
        if (bank_targets[key] < 0 && actions[key] && actions[key]->uses_joystick()) return true;
    }
    return false;
}

void G13::update_joystick(bool needed) {
    if (needed && !joystick_acquired) {
        joystick_acquired = UInput::acquire_joystick();
        if (!joystick_acquired) bindings_loaded = false;
    }
    if (!joystick_acquired) return;

    // Start neutral and clear old axes after held actions have released. Keep the
    // same device across joystick-to-joystick reloads to avoid game hotplug churn.
    UInput::send_event(EV_ABS, ABS_X, G13_STICK_CENTER);
    UInput::send_event(EV_ABS, ABS_Y, G13_STICK_CENTER);
    UInput::send_event(EV_SYN, SYN_REPORT, 0);
    if (!needed) {
        UInput::release_joystick();
        joystick_acquired = false;
    }
}

void G13::parse_joystick(unsigned char *buf) {
    // (Existing implementation)
    int stick_x = buf[1];
    int stick_y = buf[2];

    if (stick_mode == STICK_ABSOLUTE) {
        record_key_state(36, stick_y <= 96);
        record_key_state(37, stick_x <= 96);
        record_key_state(38, stick_x >= 160);
        record_key_state(39, stick_y >= 160);
        if (joystick_acquired) {
            UInput::send_event(EV_ABS, ABS_X, stick_x);
            UInput::send_event(EV_ABS, ABS_Y, stick_y);
        }
    } else if (stick_mode == STICK_KEYS) {
        int pressed[4];
        if (stick_y <= 96) { pressed[0] = 1; pressed[3] = 0; }
        else if (stick_y >= 160) { pressed[0] = 0; pressed[3] = 1; }
        else { pressed[0] = 0; pressed[3] = 0; }

        if (stick_x <= 96) { pressed[1] = 1; pressed[2] = 0; }
        else if (stick_x >= 160) { pressed[1] = 0; pressed[2] = 1; }
        else { pressed[1] = 0; pressed[2] = 0; }

        int codes[4] = {36, 37, 38, 39};
        for (int i = 0; i < 4; i++) {
            handle_key_state(codes[i], pressed[i]);
        }
    }
}

void G13::record_key_state(int key, bool pressed) {
    if (key < 0 || key >= G13_NUM_KEYS || hardware_pressed[key] == pressed) return;
    hardware_pressed[key] = pressed;
    if (pressed) press_events[key] = std::chrono::steady_clock::now().time_since_epoch().count();
    input_state_dirty = true;
}

void G13::handle_key_state(int key, int pressed) {
    if (key < 0 || key >= G13_NUM_KEYS) return;
    record_key_state(key, pressed != 0);
#ifdef G13_INPUT_DEBUG
    const char* input_debug = getenv("G13_INPUT_DEBUG");
    if (pressed != (actions[key] && actions[key]->isPressed()))
        if (input_debug && strcmp(input_debug, "1") == 0)
            syslog(LOG_DEBUG, "Input key G%d %s on M%d%s", key, pressed ? "down" : "up", bindings + 1,
                   bank_targets[key] >= 0 ? " (layout switch)" : "");
#endif
    if (bank_switch_held[key]) {
        if (!pressed) bank_switch_held[key] = false;
        return;
    }
    if (pressed && bank_targets[key] >= 0) {
        bank_switch_held[key] = true;
        // A fresh event also lets the GUI follow a press of the already-active M-key.
        // Keep it stable across config reloads so saving edits cannot reset the GUI layout.
        layout_event = std::to_string(std::chrono::steady_clock::now().time_since_epoch().count());
        if (bindings != bank_targets[key]) {
            bindings = bank_targets[key];
            loadBindings();
        } else {
            publish_state();
        }
        return;
    }
    if (actions[key]) actions[key]->set(pressed);
}

void G13::parse_key(int key, unsigned char *byte) {
    // (Existing implementation)
    if (key < 0 || key >= G13_NUM_KEYS) return;

    unsigned char actual_byte = byte[key / 8];
    unsigned char mask = 1 << (key % 8);
    int pressed = actual_byte & mask;

    switch (key) {
    case 36: case 37: case 38: case 39:
        return;
    }
    handle_key_state(key, pressed);
}

void G13::parse_keys(unsigned char *buf) {
    // (Existing implementation)
    parse_key(G13_KEY_G1, buf + 3);
    parse_key(G13_KEY_G2, buf + 3);
    parse_key(G13_KEY_G3, buf + 3);
    parse_key(G13_KEY_G4, buf + 3);
    parse_key(G13_KEY_G5, buf + 3);
    parse_key(G13_KEY_G6, buf + 3);
    parse_key(G13_KEY_G7, buf + 3);
    parse_key(G13_KEY_G8, buf + 3);
    parse_key(G13_KEY_G9, buf + 3);
    parse_key(G13_KEY_G10, buf + 3);
    parse_key(G13_KEY_G11, buf + 3);
    parse_key(G13_KEY_G12, buf + 3);
    parse_key(G13_KEY_G13, buf + 3);
    parse_key(G13_KEY_G14, buf + 3);
    parse_key(G13_KEY_G15, buf + 3);
    parse_key(G13_KEY_G16, buf + 3);
    parse_key(G13_KEY_G17, buf + 3);
    parse_key(G13_KEY_G18, buf + 3);
    parse_key(G13_KEY_G19, buf + 3);
    parse_key(G13_KEY_G20, buf + 3);
    parse_key(G13_KEY_G21, buf + 3);
    parse_key(G13_KEY_G22, buf + 3);
    parse_key(G13_KEY_BD, buf + 3);
    parse_key(G13_KEY_L1, buf + 3);
    parse_key(G13_KEY_L2, buf + 3);
    parse_key(G13_KEY_L3, buf + 3);
    parse_key(G13_KEY_L4, buf + 3);
    parse_key(G13_KEY_M1, buf + 3);
    parse_key(G13_KEY_M2, buf + 3);
    parse_key(G13_KEY_M3, buf + 3);
    parse_key(G13_KEY_MR, buf + 3);
    parse_key(G13_KEY_LEFT, buf + 3);
    parse_key(G13_KEY_DOWN, buf + 3);
    parse_key(G13_KEY_TOP, buf + 3);
    parse_key(G13_KEY_LIGHT, buf + 3);
}

void G13::clear_lcd_buffer() {
    memset(this->lcd_buffer, 0, G13_LCD_BUFFER_SIZE);
}

void G13::set_pixel(int x, int y, bool on) {
    if (x < 0 || x >= 160 || y < 0 || y >= 48) return;
    int index = x + (y / 8) * 160;
    int bit = y % 8;
    if (on) this->lcd_buffer[index] |= (1 << bit);
    else this->lcd_buffer[index] &= ~(1 << bit);
}

void G13::write_lcd() {
    // (Existing implementation)
    if (!this->loaded) return;

    unsigned char transfer_buffer[992];
    memset(transfer_buffer, 0, sizeof(transfer_buffer));
    transfer_buffer[0] = 0x03; 

    memcpy(transfer_buffer + 32, this->lcd_buffer, G13_LCD_BUFFER_SIZE);

    int actual_length;
    int error = libusb_interrupt_transfer(
        this->handle, 
        G13_LCD_ENDPOINT | LIBUSB_ENDPOINT_OUT, 
        transfer_buffer, 
        sizeof(transfer_buffer), 
        &actual_length, 
        1000 
    );

    if (error || actual_length != sizeof(transfer_buffer)) {
        syslog(LOG_ERR, "LCD Write Error: %s", error ? libusb_error_name(error) : "short write");
        return;
    }

    // Share the exact USB bitmap. Encode once per frame, not on every input event.
    constexpr char hex[] = "0123456789abcdef";
    lcd_frame.clear();
    for (unsigned char byte : lcd_buffer) {
        lcd_frame += hex[byte >> 4];
        lcd_frame += hex[byte & 15];
    }
    lcd_dirty = true;
}

void G13::write_char(int x, int y, char c) {
    // (Existing implementation)
    if (c < 32 || c > 127) c = 32; 
    int font_index = (c - 32) * 5;
    for (int col = 0; col < 5; col++) {
        uint8_t line = font_5x7[font_index + col];
        for (int row = 0; row < 7; row++) {
            if (line & (1 << row)) {
                set_pixel(x + col, y + row, true);
            }
        }
    }
}

void G13::write_text(int x, int y, const std::string& text) {
    int cursor_x = x;
    for (char c : text) {
        write_char(cursor_x, y, c);
        cursor_x += 6; 
    }
}

void G13::init_fifo() {
    // NEW: Use ConfigPath helper
    fifo_path = ConfigPath::getFifoPath();
    fifo_fd = -1;

    unlink(fifo_path.c_str());

    if (mkfifo(fifo_path.c_str(), 0666) != 0) {
        syslog(LOG_ERR, "Failed to create FIFO at %s: %s", fifo_path.c_str(), strerror(errno));
        return;
    }
    
    chmod(fifo_path.c_str(), 0666);

    fifo_fd = ::open(fifo_path.c_str(), O_RDWR | O_NONBLOCK);
    
    if (fifo_fd < 0) {
        syslog(LOG_ERR, "Failed to open FIFO: %s", strerror(errno));
    } else {
        syslog(LOG_INFO, "LCD Pipe created at %s", fifo_path.c_str());
    }
}

void G13::cleanup_fifo() {
    if (fifo_fd >= 0) {
        ::close(fifo_fd);
        fifo_fd = -1;
    }
    unlink(fifo_path.c_str());
}

void G13::write_lcd_line(int y, const std::string& name, bool large) {
    // Each 8-pixel cell fits a 7 x 9 macro glyph or a 7 x 14 idle glyph.
    constexpr int columns[] = {0, 0, 1, 2, 3, 4, 4};
    constexpr int rows[] = {0, 1, 2, 2, 3, 4, 4, 5, 6};
    const std::string line = name.size() <= 20 ? name : name.substr(0, 17) + "...";
    int x = large ? (160 - static_cast<int>(line.size()) * 8) / 2 : 0;
    for (char c : line) {
        int glyph = (c - 32) * 5;
        for (int col = 0; col < 7; ++col) {
            uint8_t bits = font_5x7[glyph + columns[col]];
            for (int row = 0; row < (large ? 14 : 9); ++row) {
                int source = large ? row / 2 : rows[row];
                if (bits & (1 << source)) set_pixel(x + col, y + row, true);
            }
        }
        x += 8;
    }
}

void G13::update_macro_lcd(std::vector<std::string> names, std::chrono::steady_clock::time_point now) {
    constexpr size_t rows = 4; // 4 x 9 pixels plus three 2-pixel gaps = 42 visible lines.
    if (names != lcd_names) {
        lcd_names = std::move(names);
        lcd_page = 0;
        if (lcd_names.empty()) {
            draw_idle_lcd();
            return;
        }
        idle_clock.clear(); // Restore the idle frame even when playback ends in the same minute.
    } else {
        if (lcd_names.size() <= rows || now < next_lcd_page) return;
        lcd_page += rows;
        if (lcd_page >= lcd_names.size()) lcd_page = 0;
    }
    next_lcd_page = now + std::chrono::seconds(2);

    clear_lcd_buffer();
    const size_t end = std::min(lcd_page + rows, lcd_names.size());
    for (size_t i = lcd_page; i < end; ++i)
        write_lcd_line(static_cast<int>(i - lcd_page) * 11, lcd_names[i], false);
    write_lcd();
}

void G13::check_fifo() {
    if (fifo_fd < 0) return;

    char buffer[4096];
    ssize_t bytesRead = ::read(fifo_fd, buffer, sizeof(buffer) - 1);

    if (bytesRead > 0) {
        buffer[bytesRead] = '\0'; 
        std::string input(buffer);
        if (!input.empty() && input.back() == '\n') {
            input.pop_back();
        }

        if (input.empty()) fifo_text.reset();
        else fifo_text = std::move(input);
        if (lcd_names.empty()) draw_idle_lcd();
    }
}

std::string G13::clock_line(const tm& local, const std::string& date_format, const std::string& time_format) {
    const auto day = std::min(date_format.find("%d"), date_format.find("%e"));
    bool day_first = day < date_format.find("%m");
    const bool twelve_hour = time_format.find("%r") != std::string::npos
            || time_format.find("%I") != std::string::npos || time_format.find("%l") != std::string::npos
            || time_format.find("%OI") != std::string::npos;
    // Three ASCII weekday letters keep the whole line within 20 cells.
    std::ostringstream line;
    line.imbue(std::locale::classic());
    line << std::put_time(&local, twelve_hour ? "%I:%M" : "%H:%M")
         << std::put_time(&local, day_first ? " %a %d/%m %Y" : " %a %m/%d %Y");
    return line.str();
}

void G13::draw_idle_lcd(time_t now) {
    if (!fifo_text) {
        tm local{};
        if (!localtime_r(&now, &local)) return;
        auto clock = clock_line(local, nl_langinfo(D_FMT), nl_langinfo(T_FMT));
        auto profile = lcd_text(ConfigPath::getProfileName(profile_directory)).substr(0, 20);
        if (clock == idle_clock && profile == idle_profile) return;
        idle_clock = clock;
        idle_profile = profile;
        clear_lcd_buffer();
        write_lcd_line(3, profile, true);
        write_lcd_line(25, clock, true);
        write_lcd();
        return;
    }
    idle_clock.clear();
    clear_lcd_buffer();
    std::istringstream lines(*fifo_text);
    std::string line;
    for (int y = 0; y + 7 <= 48 && std::getline(lines, line); y += 8)
        write_text(2, y, line);
    write_lcd();
}
