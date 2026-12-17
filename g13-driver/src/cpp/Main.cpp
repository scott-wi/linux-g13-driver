#include <atomic>
#include <map>
#include <csignal>
#include <cstdlib>
#include <exception>
#include <unistd.h>
#include <thread>
#include <libusb-1.0/libusb.h>
#include <sys/wait.h>
#include <syslog.h>

// Headers for the tray icon functionality
#include <gtk/gtk.h>
#include <glib-unix.h>
#include <libappindicator/app-indicator.h>

#include "G13.h"
#include "LogThrottle.h"
#include "Output.h"

// --- Global Variables ---
std::map<uint16_t, std::thread> g13_instances;
std::atomic<bool> daemon_keep_running{true};

AppIndicator *indicator = NULL;
libusb_context *ctx = nullptr;
std::thread device_thread;

// --- Forward Declarations ---
static void quit_driver(GtkMenuItem *item, gpointer user_data);

static void log_terminate() noexcept {
    if (auto exception = std::current_exception()) {
        try {
            std::rethrow_exception(exception);
        } catch (const std::exception& error) {
            syslog(LOG_CRIT, "G13 driver terminated with an uncaught exception: %s", error.what());
        } catch (...) {
            syslog(LOG_CRIT, "G13 driver terminated with an unknown uncaught exception");
        }
    } else {
        syslog(LOG_CRIT, "G13 driver called std::terminate");
    }
    std::abort();
}

// --- Helper Functions ---
uint16_t get_device_key(libusb_device *dev) {
    return (libusb_get_bus_number(dev) << 8) | libusb_get_device_address(dev);
}

// --- G13 Device Handling ---
void executeG13(libusb_device *dev) {
    uint16_t key = get_device_key(dev);
    
    // Create G13 instance on stack (RAII)
    {
        G13 g13(dev);
        g13.start(); 
    } // g13 destructor called here

    libusb_unref_device(dev);
    syslog(LOG_INFO, "G13 device handler ended (ID: %x)", key);
}

void find_and_manage_devices() {
    static LogThrottle enumeration_failures;
    libusb_device **devs;
    ssize_t count = libusb_get_device_list(ctx, &devs);
    if (count < 0) {
        if (auto suppressed = enumeration_failures.record_failure())
            syslog(LOG_WARNING, "Could not enumerate USB devices: %s (%u previous failures suppressed)",
                   libusb_error_name(count), *suppressed);
        return;
    }

    for (int i = 0; i < count; i++) {
        libusb_device_descriptor desc;
        if (libusb_get_device_descriptor(devs[i], &desc) < 0) continue;

        if (desc.idVendor == G13_VENDOR_ID && desc.idProduct == G13_PRODUCT_ID) {
            uint16_t key = get_device_key(devs[i]);
            
            if (g13_instances.find(key) == g13_instances.end()) {
                syslog(LOG_INFO, "New G13 device connected (ID: %x). Starting handler thread.", key);
                
                libusb_ref_device(devs[i]);
                // Move semantic for std::thread
                g13_instances[key] = std::thread(executeG13, devs[i]);
            }
        }
    }
    libusb_free_device_list(devs, 1);
}

void device_management_thread_loop() {
    while (daemon_keep_running) {
        find_and_manage_devices();
        std::this_thread::sleep_for(std::chrono::seconds(1));
    }
}

// --- Tray Icon and Main Application Logic ---
static void gui_exited(GPid pid, gint status, gpointer) {
    if (WIFSIGNALED(status)) {
        syslog(LOG_ERR, "G13 configuration GUI (PID %d) terminated by signal %d%s",
               pid, WTERMSIG(status), WCOREDUMP(status) ? " (core dumped)" : "");
    } else if (WIFEXITED(status)) {
        const int code = WEXITSTATUS(status);
        syslog(code == 0 ? LOG_INFO : LOG_ERR, "G13 configuration GUI (PID %d) exited with status %d",
               pid, code);
    }
    g_spawn_close_pid(pid);
}

static void show_gui(GtkMenuItem*, gpointer) {
    gchar executable[] = "g13-gui";
    gchar* argv[] = {executable, nullptr};
    GPid pid;
    GError* error = nullptr;
    const auto flags = static_cast<GSpawnFlags>(G_SPAWN_SEARCH_PATH | G_SPAWN_DO_NOT_REAP_CHILD);
    // Keep the driver's stdout/stderr so GUI diagnostics reach the service journal.
    if (!g_spawn_async(nullptr, argv, nullptr, flags, +[](gpointer) { setsid(); }, nullptr, &pid, &error)) {
        syslog(LOG_ERR, "Could not launch G13 configuration GUI: %s", error->message);
        g_error_free(error);
        return;
    }
    g_child_watch_add(pid, gui_exited, nullptr);
    syslog(LOG_INFO, "G13 configuration GUI started (PID %d)", pid);
}

static void create_tray_icon() {
    GtkWidget *menu = gtk_menu_new();
    GtkWidget *gui_item = gtk_menu_item_new_with_label("Configure G13");
    GtkWidget *quit_item = gtk_menu_item_new_with_label("Quit Driver");

    g_signal_connect(gui_item, "activate", G_CALLBACK(show_gui), NULL);
    g_signal_connect(quit_item, "activate", G_CALLBACK(quit_driver), NULL);

    gtk_menu_shell_append(GTK_MENU_SHELL(menu), gui_item);
    gtk_menu_shell_append(GTK_MENU_SHELL(menu), quit_item);
    gtk_widget_show_all(menu);

    indicator = app_indicator_new("g13-driver", "input-gaming", APP_INDICATOR_CATEGORY_APPLICATION_STATUS);
    app_indicator_set_status(indicator, APP_INDICATOR_STATUS_ACTIVE);
    app_indicator_set_menu(indicator, GTK_MENU(menu));
    app_indicator_set_icon(indicator, "input-gaming");
}

static void shutdown_driver(const char* reason) {
    if (!daemon_keep_running.exchange(false)) return;
    syslog(LOG_INFO, "Shutting down G13 driver (%s)", reason);

    // Join the device management thread
    if (device_thread.joinable()) {
        device_thread.join();
    }
    syslog(LOG_INFO, "Device management thread finished.");

    // Join all active G13 handler threads
    for (auto& [key, th] : g13_instances) {
        if (th.joinable()) {
            th.join();
        }
    }
    g13_instances.clear();
    syslog(LOG_INFO, "All G13 handler threads have finished.");

    // Clean up global resources
    if(indicator) {
        app_indicator_set_status(indicator, APP_INDICATOR_STATUS_PASSIVE);
    }
    UInput::close_uinput();
    libusb_exit(ctx);
    syslog(LOG_INFO, "Shutdown complete.");
    closelog(); 

    gtk_main_quit();
}

static void quit_driver(GtkMenuItem*, gpointer) {
    shutdown_driver("tray menu");
}

static gboolean quit_on_signal(gpointer signal) {
    shutdown_driver(GPOINTER_TO_INT(signal) == SIGTERM ? "SIGTERM" : "SIGINT");
    return G_SOURCE_REMOVE;
}

extern "C" int main(int argc, char *argv[]) {
    openlog("linux-g13-driver", LOG_PID | LOG_CONS, LOG_USER);
    std::set_terminate(log_terminate);

    const char* release = getenv("G13_RELEASE");
    syslog(LOG_INFO, "Starting G13 driver (release %s)", release ? release : "local build");
    if (!gtk_init_check(&argc, &argv)) {
        syslog(LOG_ERR, "Could not initialize GTK for the G13 tray icon. Check the desktop session display.");
        return 1;
    }

    // 3. Initialize driver components
    if (!UInput::create_uinput()) {
        syslog(LOG_ERR, "Failed to initialize uinput. Exiting.");
        return 1;
    }
    const int usb_result = libusb_init(&ctx);
    if (usb_result < 0) {
        syslog(LOG_ERR, "Failed to initialize libusb: %s", libusb_error_name(usb_result));
        UInput::close_uinput();
        return 1;
    }

    // Process signals on the GTK loop so shutdown may safely join worker threads.
    g_unix_signal_add(SIGINT, quit_on_signal, GINT_TO_POINTER(SIGINT));
    g_unix_signal_add(SIGTERM, quit_on_signal, GINT_TO_POINTER(SIGTERM));

    // 5. Create UI and start background threads
    create_tray_icon();
    syslog(LOG_INFO, "G13 driver started. Tray icon is active.");
    
    try {
        device_thread = std::thread(device_management_thread_loop);
    } catch (const std::system_error& e) {
        syslog(LOG_ERR, "Failed to create device management thread: %s", e.what());
        UInput::close_uinput();
        libusb_exit(ctx);
        return 1;
    }

    // 6. Start the GTK main loop
    gtk_main();

    return 0;
}
