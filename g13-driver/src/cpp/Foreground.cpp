#include "Foreground.h"
#include <gio/gio.h>
#include <algorithm>
#include <climits>
#include <syslog.h>

std::string ForegroundState::Snapshot::status() const {
    return !available ? "unavailable" : locked ? "locked" : pid.empty() ? "no-window" : "available";
}

void ForegroundState::ownerChanged(const std::string& value) {
    std::lock_guard<std::mutex> guard(lock);
    owner = value; pid.clear(); received = false; locked = true;
}

bool ForegroundState::report(const std::string& sender, const std::string& value, bool isLocked, Clock::time_point now) {
    std::lock_guard<std::mutex> guard(lock);
    if (owner.empty() || sender != owner) return false;
    received = false;
    if (value.empty() || value.size() > 10 || !std::all_of(value.begin(), value.end(), [](unsigned char c) { return c >= '0' && c <= '9'; })) return false;
    try { if (std::stoull(value) > INT_MAX) return false; } catch (...) { return false; }
    pid = value == "0" || isLocked ? "" : value;
    locked = isLocked; updated = now; received = true;
    return true;
}

ForegroundState::Snapshot ForegroundState::snapshot(Clock::time_point now) {
    std::lock_guard<std::mutex> guard(lock);
    bool fresh = received && !owner.empty() && now >= updated && now - updated <= std::chrono::seconds(3);
    return {fresh, fresh && locked, fresh && !locked ? pid : ""};
}

namespace {
GDBusConnection* connection = nullptr;
GDBusNodeInfo* introspection = nullptr;
guint bus_owner = 0, compositor_watch = 0, registration = 0;
const char* interface_xml =
    "<node><interface name='org.g13.Foreground'>"
    "<method name='Report'><arg type='s' direction='in'/><arg type='b' direction='in'/></method>"
    "</interface></node>";

void report_call(GDBusConnection*, const gchar* sender, const gchar*, const gchar*, const gchar*,
                 GVariant* parameters, GDBusMethodInvocation* invocation, gpointer) {
    const gchar* pid; gboolean locked;
    g_variant_get(parameters, "(&sb)", &pid, &locked);
    if (!Foreground::state().report(sender ? sender : "", pid, locked)) {
        g_dbus_method_invocation_return_dbus_error(invocation, "org.g13.Foreground.Rejected",
                "Only the current KWin bus owner may report a valid process ID.");
    } else g_dbus_method_invocation_return_value(invocation, nullptr);
}
const GDBusInterfaceVTable vtable = {report_call, nullptr, nullptr, {nullptr}};
void bus_acquired(GDBusConnection* bus, const gchar*, gpointer) {
    if (compositor_watch) g_bus_unwatch_name(compositor_watch);
    if (registration && connection) g_dbus_connection_unregister_object(connection, registration);
    if (connection) g_object_unref(connection);
    compositor_watch = registration = 0;
    Foreground::state().ownerChanged("");
    connection = G_DBUS_CONNECTION(g_object_ref(bus));
    GError* error = nullptr;
    registration = g_dbus_connection_register_object(bus, "/org/g13/Foreground", introspection->interfaces[0], &vtable, nullptr, nullptr, &error);
    if (error) { syslog(LOG_WARNING, "Foreground bus registration failed: %s", error->message); g_error_free(error); }
    compositor_watch = g_bus_watch_name_on_connection(bus, "org.kde.KWin", G_BUS_NAME_WATCHER_FLAGS_NONE,
        [](GDBusConnection* bus, const gchar*, const gchar* owner, gpointer) { if (bus == connection) Foreground::state().ownerChanged(owner); },
        [](GDBusConnection* bus, const gchar*, gpointer) { if (bus == connection) Foreground::state().ownerChanged(""); }, nullptr, nullptr);
}
}

ForegroundState& Foreground::state() { static ForegroundState value; return value; }
void Foreground::start() {
    if (bus_owner) return;
    introspection = g_dbus_node_info_new_for_xml(interface_xml, nullptr);
    bus_owner = g_bus_own_name(G_BUS_TYPE_SESSION, "org.g13.Foreground", G_BUS_NAME_OWNER_FLAGS_NONE,
        bus_acquired, nullptr,
        [](GDBusConnection*, const gchar*, gpointer) { Foreground::state().ownerChanged(""); }, nullptr, nullptr);
}
void Foreground::stop() {
    state().ownerChanged("");
    if (compositor_watch) g_bus_unwatch_name(compositor_watch);
    if (registration && connection) g_dbus_connection_unregister_object(connection, registration);
    if (bus_owner) g_bus_unown_name(bus_owner);
    if (connection) g_object_unref(connection);
    if (introspection) g_dbus_node_info_unref(introspection);
    bus_owner = compositor_watch = registration = 0; connection = nullptr; introspection = nullptr;
}
