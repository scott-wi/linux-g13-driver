#include <iostream> 
#include <clocale>
#include <fstream>
#include <vector>
#include <map>
#include <set>
#include <string>
#include <csignal>
#include <cstdlib>
#include <thread>
#include <mutex>
#include <libusb-1.0/libusb.h>
#include <iomanip>
#include <syslog.h> 

// Headers for the tray icon functionality
#include <gtk/gtk.h>
#include <libappindicator/app-indicator.h>

#include "ConfigPath.h"
#include "G13.h"
#include "Output.h"

// --- Global Variables ---
std::mutex g13_map_mutex;
std::map<uint16_t, std::thread> g13_instances;
volatile sig_atomic_t daemon_keep_running = 1;

AppIndicator *indicator = NULL;
libusb_context *ctx = nullptr;
std::thread device_thread;

// --- Forward Declarations ---
static void quit_driver(GtkMenuItem *item, gpointer user_data);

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

    // Cleanup after device disconnects
    std::lock_guard<std::mutex> lock(g13_map_mutex);
    if (g13_instances.find(key) != g13_instances.end()) {
        // Thread is managed in the map
    }
    libusb_unref_device(dev);
}

void find_and_manage_devices() {
    libusb_device **devs;
    ssize_t count = libusb_get_device_list(ctx, &devs);
    if (count < 0) return;

    for (int i = 0; i < count; i++) {
        libusb_device_descriptor desc;
        if (libusb_get_device_descriptor(devs[i], &desc) < 0) continue;

        if (desc.idVendor == G13_VENDOR_ID && desc.idProduct == G13_PRODUCT_ID) {
            uint16_t key = get_device_key(devs[i]);
            
            std::lock_guard<std::mutex> lock(g13_map_mutex);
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
static std::set<GPid> tray_editors;

static void launch_gui(bool background) {
    char command[] = "g13-gui";
    char restore[] = "--restore";
    char standby[] = "--standby";
    char show[] = "--show";
    char *mode = background ? (ConfigPath::shouldRestoreGui() ? restore : standby) : show;
    char *args[] = {command, mode, nullptr};
    GError *error = nullptr;
    GPid pid;
    auto flags = static_cast<GSpawnFlags>(G_SPAWN_SEARCH_PATH | G_SPAWN_DO_NOT_REAP_CHILD);
    if (!g_spawn_async(nullptr, args, nullptr, flags, nullptr, nullptr, &pid, &error)) {
        syslog(LOG_ERR, "Cannot launch g13-gui: %s", error->message);
        g_error_free(error);
        return;
    }
    // A click during startup can race the first JVM. The editor lock picks the owner.
    tray_editors.insert(pid);
    g_child_watch_add(pid, [](GPid child, gint, gpointer) {
        tray_editors.erase(child);
        g_spawn_close_pid(child);
    }, nullptr);
}

static void show_gui(GtkMenuItem *, gpointer) {
    // Some hosts send Activate for each half of a double-click.
    static gint64 last_launch = 0;
    gint interval = 0;
    g_object_get(gtk_settings_get_default(), "gtk-double-click-time", &interval, nullptr);
    gint64 now = g_get_monotonic_time();
    if (last_launch && now - last_launch < interval * G_TIME_SPAN_MILLISECOND) return;
    last_launch = now;
    if (!ConfigPath::activateGui()) launch_gui(false);
}

// AppIndicator exports the menu and SecondaryActivate, but omits the primary
// StatusNotifierItem action. Handle it on the same session bus before dispatch.
static GDBusMessage *tray_activation(GDBusConnection *bus, GDBusMessage *message,
                                     gboolean incoming, gpointer) {
    if (!incoming || g_dbus_message_get_message_type(message) != G_DBUS_MESSAGE_TYPE_METHOD_CALL ||
        g_strcmp0(g_dbus_message_get_path(message), "/org/ayatana/NotificationItem/g13_driver") ||
        g_strcmp0(g_dbus_message_get_interface(message), "org.kde.StatusNotifierItem") ||
        g_strcmp0(g_dbus_message_get_member(message), "Activate") ||
        g_strcmp0(g_dbus_message_get_signature(message), "ii")) {
        return message;
    }

    // Filters run on the D-Bus worker thread.
    g_idle_add([](gpointer) -> gboolean {
        show_gui(nullptr, nullptr);
        return G_SOURCE_REMOVE;
    }, nullptr);
    if (!(g_dbus_message_get_flags(message) & G_DBUS_MESSAGE_FLAGS_NO_REPLY_EXPECTED)) {
        GDBusMessage *reply = g_dbus_message_new_method_reply(message);
        g_dbus_connection_send_message(bus, reply, G_DBUS_SEND_MESSAGE_FLAGS_NONE, nullptr, nullptr);
        g_object_unref(reply);
    }
    g_object_unref(message);
    return nullptr;
}

// On legacy XEmbed panels AppIndicator normally opens the menu on the first
// left press, which prevents a double-click from reaching the status icon.
struct TrayIndicator { AppIndicator parent; };
struct TrayIndicatorClass { AppIndicatorClass parent; };
G_DEFINE_TYPE(TrayIndicator, tray_indicator, APP_INDICATOR_TYPE)

static gboolean tray_button_press(GtkStatusIcon *, GdkEventButton *event, gpointer) {
    if (event->button != GDK_BUTTON_PRIMARY) return FALSE;
    if (event->type == GDK_2BUTTON_PRESS) show_gui(nullptr, nullptr);
    return TRUE;
}

static GtkStatusIcon *tray_fallback(AppIndicator *self) {
    auto *parent = APP_INDICATOR_CLASS(tray_indicator_parent_class);
    GtkStatusIcon *icon = parent->fallback(self);
    if (icon) g_signal_connect(icon, "button-press-event", G_CALLBACK(tray_button_press), nullptr);
    return icon;
}

static void tray_indicator_class_init(TrayIndicatorClass *klass) {
    APP_INDICATOR_CLASS(klass)->fallback = tray_fallback;
}

static void tray_indicator_init(TrayIndicator *) {}

static void create_tray_icon() {
    GtkWidget *menu = gtk_menu_new();
    GtkWidget *gui_item = gtk_menu_item_new_with_label("Configure G13");
    GtkWidget *quit_item = gtk_menu_item_new_with_label("Quit Driver");

    g_signal_connect(gui_item, "activate", G_CALLBACK(show_gui), NULL);
    g_signal_connect(quit_item, "activate", G_CALLBACK(quit_driver), NULL);

    gtk_menu_shell_append(GTK_MENU_SHELL(menu), gui_item);
    gtk_menu_shell_append(GTK_MENU_SHELL(menu), quit_item);
    gtk_widget_show_all(menu);

    indicator = APP_INDICATOR(g_object_new(tray_indicator_get_type(), "id", "g13-driver",
        "icon-name", "input-gaming", "category", "ApplicationStatus", nullptr));
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SESSION, nullptr, nullptr);
    if (bus) {
        g_dbus_connection_add_filter(bus, tray_activation, nullptr, nullptr);
        g_object_unref(bus);
    }
    app_indicator_set_status(indicator, APP_INDICATOR_STATUS_ACTIVE);
    app_indicator_set_menu(indicator, GTK_MENU(menu));
    app_indicator_set_secondary_activate_target(indicator, gui_item);
}

void signal_handler(int signum) {
    quit_driver(nullptr, nullptr);
}

static void quit_driver(GtkMenuItem *item, gpointer user_data) {
    if (!daemon_keep_running) return;

    syslog(LOG_INFO, "Shutting down driver...");
    daemon_keep_running = 0;
    for (GPid pid : tray_editors) kill(pid, SIGTERM);
    
    // Join the device management thread
    if (device_thread.joinable()) {
        device_thread.join();
    }
    syslog(LOG_INFO, "Device management thread finished.");

    // Join all active G13 handler threads
    std::lock_guard<std::mutex> lock(g13_map_mutex);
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

extern "C" int main(int argc, char *argv[]) {
    // 0. Initialize Syslog
    openlog("linux-g13-driver", LOG_PID | LOG_CONS, LOG_USER);

    // 1. Initialize GTK
    gtk_init(&argc, &argv);
    std::setlocale(LC_TIME, ""); // Use the desktop's date order before starting device threads.

    // 2. Determine paths (Not strictly needed for GUI anymore, but kept for logging/future use if needed)
    // removed the complex JAR path logic since we use the wrapper script now.

    // 3. Initialize driver components
    if (!UInput::create_uinput()) {
        syslog(LOG_ERR, "Failed to initialize uinput. Exiting.");
        return 1;
    }
    if (libusb_init(&ctx) < 0) {
        syslog(LOG_ERR, "Failed to initialize libusb. Exiting.");
        UInput::close_uinput();
        return 1;
    }

    // 4. Register signal handlers
    signal(SIGINT, signal_handler);
    signal(SIGTERM, signal_handler);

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
    launch_gui(true);
    gtk_main();

    return 0;
}
