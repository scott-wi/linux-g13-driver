#ifndef G13_FOREGROUND_H
#define G13_FOREGROUND_H

#include <chrono>
#include <mutex>
#include <string>

/** Trusted compositor reports, independent of USB and profile selection. */
class ForegroundState {
public:
    using Clock = std::chrono::steady_clock;
    struct Snapshot {
        bool available;
        bool locked;
        std::string pid;
        std::string status() const;
    };
    void ownerChanged(const std::string& owner);
    bool report(const std::string& sender, const std::string& pid, bool locked, Clock::time_point now = Clock::now());
    Snapshot snapshot(Clock::time_point now = Clock::now());
private:
    std::mutex lock;
    std::string owner;
    std::string pid;
    bool locked = true;
    bool received = false;
    Clock::time_point updated;
};

namespace Foreground {
ForegroundState& state();
void start(); // Main GTK context only; does not load/enable any KWin script.
void stop();
}
#endif
