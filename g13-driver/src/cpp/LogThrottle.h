#pragma once

#include <chrono>
#include <optional>
#include <utility>

// Keep the first report and summarize subsequent failures while a device is busy.
class LogThrottle {
public:
    std::optional<unsigned int> record_failure() {
        const auto now = std::chrono::steady_clock::now();
        if (now < next_report) {
            ++suppressed;
            return std::nullopt;
        }
        next_report = now + std::chrono::seconds(5);
        return std::exchange(suppressed, 0);
    }

private:
    std::chrono::steady_clock::time_point next_report = std::chrono::steady_clock::time_point::min();
    unsigned int suppressed = 0;
};
