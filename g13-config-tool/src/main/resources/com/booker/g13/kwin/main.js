// KDE Plasma 6 KWin script. No titles, executable paths, commands, or input events.
var requestSerial = 0;
function reportForeground() {
    var serial = ++requestSerial;
    // Failed lock queries produce no report; the driver expires the source.
    callDBus("org.freedesktop.ScreenSaver", "/ScreenSaver", "org.freedesktop.ScreenSaver", "GetActive", function (locked) {
        if (serial !== requestSerial || typeof locked !== "boolean") return;
        var window = workspace.activeWindow;
        var pid = 0;
        if (!locked && window && !window.deleted && (window.normalWindow || window.dialog)) pid = window.pid;
        callDBus("org.g13.Foreground", "/org/g13/Foreground", "org.g13.Foreground", "Report", String(pid || 0), locked);
    });
}
workspace.windowActivated.connect(reportForeground);
var heartbeat = new QTimer();
heartbeat.interval = 1000;
heartbeat.timeout.connect(reportForeground);
heartbeat.start();
reportForeground();
