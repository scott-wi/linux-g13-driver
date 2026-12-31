#ifndef __MACRO_ACTION_H__
#define __MACRO_ACTION_H__

#include <linux/uinput.h>
#include <vector>
#include <string>
#include <memory>       
#include <thread>
#include <atomic>
#include <chrono>

#include "G13Action.h"
#include "Output.h"

/**
 * @class MacroAction
 * @brief A G13Action that executes a sequence of key/button events, wheel detents, and delays.
 * * Modernized to use std::thread and std::atomic for thread safety.
 */
class MacroAction : public G13Action {
public:
    class Event {
    public:
        virtual ~Event() = default;
        virtual void execute() = 0;
        virtual int key() const { return -1; }
        virtual bool down() const { return false; }
        virtual int delay() const { return 0; }
    };

    class KeyDownEvent : public Event {
    private:
        int keycode;
    public:
        KeyDownEvent(int code) : keycode(code) {}
        int key() const override { return keycode; }
        bool down() const override { return true; }
        void execute() override {
            UInput::send_event(EV_KEY, keycode, 1); 
            UInput::send_event(EV_SYN, SYN_REPORT, 0);
        }
    };

    class KeyUpEvent : public Event {
    private:
        int keycode;
    public:
        KeyUpEvent(int code) : keycode(code) {}
        int key() const override { return keycode; }
        void execute() override {
            UInput::send_event(EV_KEY, keycode, 0); 
            UInput::send_event(EV_SYN, SYN_REPORT, 0);
        }
    };

    class WheelEvent : public Event {
        int axis;
        int amount;
    public:
        WheelEvent(int axis, int amount) : axis(axis), amount(amount) {}
        void execute() override {
            UInput::send_event(EV_REL, axis, amount);
            UInput::send_event(EV_SYN, SYN_REPORT, 0);
        }
    };

    class WaitEvent : public Event {
    private:
        int delay_ms;
    public:
        WaitEvent(int delay) : delay_ms(delay) {}
        int delay() const override { return delay_ms; }
        void execute() override {
            // Modern C++ sleep
            std::this_thread::sleep_for(std::chrono::milliseconds(delay_ms));
        }
    };

    // --- Public Methods ---
    MacroAction(const std::string& sequence, MacroDisplay display = {});
    virtual ~MacroAction();
    bool uses_joystick() const override;
    const MacroDisplay* running_macro() const override {
        return _is_macro_running && !_should_stop ? &_display : nullptr;
    }

    void setRepeats(int r);
    int getRepeats() const;
    void setRepeatDelay(int delay) { _repeat_delay = delay; }

protected:
    void key_down() override;
    void key_up() override;

private:
    // --- Private Methods ---
    void execute_macro_loop();
    std::unique_ptr<MacroAction::Event> tokenToEvent(const std::string& token);

    // --- Private Member Variables ---
    std::vector<std::unique_ptr<Event>> _events;
    
    int _repeats;
    int _repeat_delay = 0;
    const MacroDisplay _display;
    
    // Threading control
    std::atomic<bool> _is_macro_running;
    std::atomic<bool> _should_stop;
    std::thread _macro_thread;
};

#endif // __MACRO_ACTION_H__
