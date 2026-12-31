#ifndef __OUTPUT_H__
#define __OUTPUT_H__

#include <mutex>
#include <linux/input-event-codes.h>

/**
 * @class UInput
 * @brief A static utility class for managing a virtual input device via /dev/uinput.
 *
 * This class encapsulates the creation, destruction, and event sending for a
 * virtual keyboard, pointer and optional joystick. It is designed to be used statically.
 * All operations are thread-safe using std::mutex.
 */
class UInput {
private:
    /** Separate capability classes keep libinput from misclassifying the device as a tablet. */
    static int keyboard_file;
    static int pointer_file;
    static int joystick_file;
    /** A mutex to ensure thread-safe access to the file descriptor. */
    static std::mutex plock;

public:
    // Prevent instantiation of this static utility class.
    UInput() = delete;

    /**
     * @brief Sends an input event to the kernel.
     * @param type The event type (e.g., EV_KEY).
     * @param code The event code (e.g., KEY_A).
     * @param val The event value (e.g., 1 for press, 0 for release).
     */
    static void send_event(int type, int code, int val);

    /** Each handler holds one reference while its active layout needs gamepad output. */
    static bool acquire_joystick();
    static void release_joystick();

    static bool joystick_button(int code) {
        return (code >= BTN_MISC && code <= BTN_9)
            || (code >= BTN_JOYSTICK && code <= BTN_THUMBR)
            || (code >= BTN_DPAD_UP && code <= BTN_DPAD_RIGHT)
            || (code >= BTN_TRIGGER_HAPPY1 && code <= BTN_TRIGGER_HAPPY40);
    }

    /** @brief Flushes any buffered data to the device file. */
    static void flush();

    /**
     * @brief Creates the keyboard and pointer. The joystick is acquired on demand.
     * @return true on success, false on failure.
     */
    static bool create_uinput();

    /** @brief Destroys and closes the virtual input device. */
    static void close_uinput();
};

#endif
