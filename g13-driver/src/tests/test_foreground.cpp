#include "Foreground.h"
#include "ConfigPath.h"
#include <filesystem>
#include <fstream>
#include <cassert>
#include <iostream>

int main(int argc, char** argv) {
    assert(argc == 2);
    ForegroundState state;
    auto now = ForegroundState::Clock::now();
    assert(state.snapshot(now).status() == "unavailable");
    state.ownerChanged(":kwin");
    assert(!state.report(":other", "123", false, now));
    assert(!state.report(":kwin", "../123", false, now));
    assert(!state.report(":kwin", "4294967295", false, now));
    assert(state.report(":kwin", "123", false, now));
    assert(state.snapshot(now).pid == "123" && state.snapshot(now).status() == "available");
    assert(state.snapshot(now + std::chrono::seconds(3)).available);
    assert(!state.snapshot(now + std::chrono::milliseconds(3001)).available);
    assert(!state.snapshot(now - std::chrono::milliseconds(1)).available);
    assert(!state.report(":other", "456", true, now));
    assert(state.snapshot(now).pid == "123"); // untrusted senders cannot change the trusted report
    state.ownerChanged(":new-kwin"); assert(state.snapshot(now).status() == "unavailable");
    assert(state.report(":new-kwin", "123", true, now) && state.snapshot(now).status() == "locked" && state.snapshot(now).pid.empty());
    assert(state.report(":new-kwin", "0", false, now) && state.snapshot(now).status() == "no-window");
    assert(!state.report(":new-kwin", "invalid", false, now) && !state.snapshot(now).available);
    state.ownerChanged(""); assert(!state.report(":new-kwin", "123", false, now));

    std::string root = std::string(argv[1]) + "/g13", proc = std::string(argv[1]) + "/proc";
    std::filesystem::create_directories(root);
    std::filesystem::create_directories(proc + "/123");
    std::filesystem::create_directories(proc + "/456");
    setenv("XDG_CONFIG_HOME", argv[1], 1); setenv("G13_PROC_ROOT", proc.c_str(), 1);
    std::filesystem::create_symlink("/usr/bin/wine64-preloader", proc + "/123/exe");
    std::filesystem::create_symlink("/games/native-game", proc + "/456/exe");
    std::ofstream(proc + "/123/cmdline", std::ios::binary) << std::string("wine") + '\0' + "C:\\Games\\GAME.EXE" + '\0';
    std::ofstream(proc + "/456/cmdline", std::ios::binary) << std::string("/games/native-game") + '\0';
    const std::string alpha = "12345678-1234-1234-1234-123456789abc", native = "22345678-1234-1234-1234-123456789abc";
    const std::string duplicate = "32345678-1234-1234-1234-123456789abc";
    auto profile = [&](const std::string& id, const std::string& name, const std::string& app) {
        std::string directory = root + "/profiles/" + id; std::filesystem::create_directories(directory);
        std::ofstream(directory + "/profile.properties") << "name=" << name << "\napplication.0=" << app << "\nwindows.target.0=C:\\Games\\unrelated.exe\n";
        for (int bank = 0; bank < 4; ++bank) std::ofstream(directory + "/bindings-" + std::to_string(bank) + ".properties") << "format=3\n";
    };
    profile(alpha, "Alpha", "game.exe"); profile(native, "Native", "native-game"); profile(duplicate, "Aardvark", "GAME.EXE");
    std::ofstream(root + "/default-profile") << native << '\n';
    assert(ConfigPath::getSelectedProfileId() == duplicate); // unchanged running-process default and ambiguity ordering
    std::ofstream(root + "/selection-mode") << "foreground\n";
    assert(ConfigPath::getSelectedProfileId() == native); // unavailable does not fall back to running games
    auto& active = Foreground::state(); active.ownerChanged(":kwin");
    assert(active.report(":kwin", "123", false)); assert(ConfigPath::getSelectedProfileId() == duplicate);
    assert(active.report(":kwin", "456", false)); assert(ConfigPath::getSelectedProfileId() == native);
    assert(active.report(":kwin", "123", true)); assert(ConfigPath::getSelectedProfileId() == native);
    std::ofstream(root + "/persistent-profile") << alpha << '\n';
    assert(ConfigPath::getSelectedProfileId() == alpha); // persistent overrides locked/unavailable detection
    std::filesystem::remove(root + "/persistent-profile");
    active.report(":kwin", "123", false);
    std::ofstream(root + "/automatic-selection") << "disabled\n";
    assert(ConfigPath::getSelectedProfileId() == native);
    std::ofstream(root + "/automatic-selection") << "enabled\n";
    assert(ConfigPath::getSelectedProfileId() == duplicate);
    std::filesystem::remove_all(proc + "/123"); assert(ConfigPath::getSelectedProfileId() == native); // application exit
    active.ownerChanged(""); assert(ConfigPath::getSelectedProfileId() == native);
    std::ofstream(root + "/selection-mode") << "unknown\n";
    assert(!ConfigPath::foregroundSelection() && ConfigPath::getSelectedProfileId() == native);
    std::cout << "Foreground ownership, freshness, lock state, process matching and fallback tests passed.\n";
}
