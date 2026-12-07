#include "Foreground.h"
#include <gio/gio.h>
#include <cassert>
#include <functional>
#include <iostream>

static void wait_for(const std::function<bool()>& ready) {
    auto end = ForegroundState::Clock::now() + std::chrono::seconds(3);
    while (!ready() && ForegroundState::Clock::now() < end) {
        while (g_main_context_iteration(nullptr, FALSE)) {}
        g_usleep(1000);
    }
    assert(ready());
}
static GDBusConnection* peer() {
    GError* error = nullptr;
    auto* value = g_dbus_connection_new_for_address_sync(g_getenv("DBUS_SESSION_BUS_ADDRESS"),
        GDBusConnectionFlags(G_DBUS_CONNECTION_FLAGS_AUTHENTICATION_CLIENT | G_DBUS_CONNECTION_FLAGS_MESSAGE_BUS_CONNECTION),
        nullptr, nullptr, &error);
    assert(value && !error); return value;
}
static void name_call(GDBusConnection* peer, const char* method, GVariant* arguments) {
    GError* error = nullptr;
    auto* reply = g_dbus_connection_call_sync(peer, "org.freedesktop.DBus", "/org/freedesktop/DBus",
        "org.freedesktop.DBus", method, arguments, G_VARIANT_TYPE("(u)"), G_DBUS_CALL_FLAGS_NONE, 1000, nullptr, &error);
    assert(reply && !error); g_variant_unref(reply);
}
static bool report(GDBusConnection* peer, const char* pid, bool locked) {
    struct Call { bool done = false; bool accepted = false; } call;
    g_dbus_connection_call(peer, "org.g13.Foreground", "/org/g13/Foreground", "org.g13.Foreground", "Report",
        g_variant_new("(sb)", pid, locked), G_VARIANT_TYPE("()"), G_DBUS_CALL_FLAGS_NONE, 1500, nullptr,
        [](GObject* source, GAsyncResult* result, gpointer data) {
            auto* call = static_cast<Call*>(data); GError* error = nullptr;
            auto* reply = g_dbus_connection_call_finish(G_DBUS_CONNECTION(source), result, &error);
            call->accepted = reply != nullptr;
            if (reply) g_variant_unref(reply);
            if (error) g_error_free(error);
            call->done = true;
        }, &call);
    wait_for([&] { return call.done; }); return call.accepted;
}
int main() {
    // GTestDBus always starts a private daemon and overrides this process's bus
    // address. No names or configuration on the user's desktop bus are touched.
    GTestDBus* bus = g_test_dbus_new(G_TEST_DBUS_NONE); g_test_dbus_up(bus);
    auto* service = g_bus_get_sync(G_BUS_TYPE_SESSION, nullptr, nullptr);
    auto* kwin = peer(); auto* intruder = peer();
    name_call(kwin, "RequestName", g_variant_new("(su)", "org.kde.KWin", 0u));
    Foreground::start();
    std::string sender = g_dbus_connection_get_unique_name(kwin);
    wait_for([&] { return Foreground::state().report(sender, "0", false); });
    wait_for([&] {
        auto* reply = g_dbus_connection_call_sync(kwin, "org.freedesktop.DBus", "/org/freedesktop/DBus",
            "org.freedesktop.DBus", "NameHasOwner", g_variant_new("(s)", "org.g13.Foreground"),
            G_VARIANT_TYPE("(b)"), G_DBUS_CALL_FLAGS_NONE, 1000, nullptr, nullptr);
        gboolean owned = FALSE;
        if (reply) { g_variant_get(reply, "(b)", &owned); g_variant_unref(reply); }
        return owned;
    });
    assert(!report(intruder, "456", false));
    assert(Foreground::state().snapshot().pid.empty());
    assert(report(kwin, "123", false) && Foreground::state().snapshot().pid == "123");
    assert(report(kwin, "123", true) && Foreground::state().snapshot().status() == "locked");
    assert(!report(intruder, "123", false) && Foreground::state().snapshot().status() == "locked");
    assert(!report(kwin, "../123", false) && Foreground::state().snapshot().status() == "unavailable");
    assert(report(kwin, "123", false));
    name_call(kwin, "ReleaseName", g_variant_new("(s)", "org.kde.KWin"));
    wait_for([] { return Foreground::state().snapshot().status() == "unavailable"; });
    assert(!report(kwin, "123", false));
    name_call(intruder, "RequestName", g_variant_new("(su)", "org.kde.KWin", 0u));
    std::string replacement = g_dbus_connection_get_unique_name(intruder);
    wait_for([&] { return Foreground::state().report(replacement, "0", false); });
    assert(!report(kwin, "123", false));
    assert(report(intruder, "456", false) && Foreground::state().snapshot().pid == "456");
    Foreground::stop();
    for (auto* connection : {kwin, intruder, service}) {
        g_dbus_connection_close_sync(connection, nullptr, nullptr); g_object_unref(connection);
    }
    g_test_dbus_down(bus); g_object_unref(bus);
    std::cout << "Private D-Bus foreground registration, sender authentication and owner-loss tests passed.\n";
}
