# Application profile selection (issue #14)

## Implemented selection and feedback

The driver scans once per second. A valid Persistent profile wins first. With
**Automatic profile selection** enabled (the default), running executables select
a profile through `/proc`. Multiple matches use profile name, then UUID order.
When automatic selection is disabled, no application match is attempted. Both
modes fall back to the designated Default, then existing root bindings.
Persistent is a manual override until explicitly cleared, including after the
application exits. Selecting a profile in the GUI only selects it for editing.

`automatic-selection` in the configuration root contains `enabled` or `disabled`.
A missing or unrecognized value preserves the previous enabled behavior. The GUI
atomically replaces this setting. Existing default/persistent markers and profile
application metadata retain their formats. Imported `windows.target.*` values
remain reference metadata; no import creates launch or matching rules. Manually
associated Wine/Proton `.exe` basenames match case-insensitively; native executable
basenames match exactly. The driver never launches these paths.

After loading bindings, the device loop publishes `profile`, `layout`,
`bindings-loaded`, and an epoch-millisecond `updated-at` heartbeat in the existing
state file. The idle heartbeat refreshes once per second, in addition to input
transitions. Loading continues through the existing action-release and macro
cancellation path. A failure to open/create bindings reports
`bindings-loaded=false`. The acknowledgement reports completion of native binding
loading; it does not prove every stored command is supported or that hardware
output reached the intended application.

The GUI shows the reported profile name and any pending Persistent profile.
Fresh matching state with `bindings-loaded=true` clears Pending. Missing,
malformed, future-dated, or more than five-second-old heartbeats are unavailable;
held-button feedback is cleared too. This bounds crash/disconnect feedback delay.
Older drivers lack these fields and cannot confirm activation in the new GUI.
The heartbeat uses the local wall clock; a clock adjustment can temporarily make
feedback unavailable until a new heartbeat arrives. Pending specifically describes
Persistent requests; automatic selection and the default fallback have no GUI
request token. This is profile selection feedback, not acknowledgement of an
individual command edit or configuration revision.

The driver-confirmed active profile has an **IN USE** badge, accent stripe, and tinted row in the profile list in both themes. The editing selection is labeled **Editing** independently, so editing another profile does not hide which profile is in use. Failed loading or stale/unavailable driver feedback clears the active highlight. This applies equally to Persistent, automatic matching, and Default fallback.

## Optional KDE foreground selection

The mode selector offers **Running applications** (the existing default) and
**Foreground — KDE Plasma 6**. The latter requires the optional bundled KWin
reporter. The implementation targets KDE Plasma 6 Wayland, using APIs checked
against KWin 6.8.3; live compositor and device validation are still pending.
Other compositors have no foreground backend. XWayland windows use the same
KWin API, rather than a separate X11 active-window query.

Choose **KDE foreground setup…**, export `g13-foreground.kwinscript`, and install
it using **System Settings → Window Management → KWin Scripts → Install from
File**. Enable **G13 Foreground Reporter** there. Exporting the archive does not
install or activate it. Disable/remove it in KWin Scripts to stop reporting;
switching back to Running applications restores the previous matching behavior.
No new package dependency is needed: the driver uses GIO already provided by GTK.

`selection-mode` in the configuration root contains `running` or `foreground`.
Missing/unknown values retain running-process matching. In foreground mode the
driver reads executable/command-line basenames only for the reported active PID,
using the existing case rules and name/UUID priority. It does not scan other
running processes, walk parent processes, launch applications, or infer identity
from window titles. Inaccessible/exited processes and unmatched apps use Default,
then legacy bindings. Persistent remains the first override; disabling automatic
selection skips either application mode without forgetting the selected mode.

The reporter sends only a PID and screen-lock boolean to the session-bus service
`org.g13.Foreground`, object `/org/g13/Foreground`, interface of the same name,
method `Report(s pid, b locked)`. PID is a decimal string to avoid JavaScript
numeric-type ambiguity. The driver accepts reports only from the current unique
bus owner of `org.kde.KWin`; other session processes cannot submit identities.
There is no TCP listener, shell execution, window-title collection, or persistent
foreground history. This authenticates the compositor connection, not individual
scripts within KWin: enabled KWin scripts share its trust boundary.

KWin reports activation changes and a one-second heartbeat. It queries
`org.freedesktop.ScreenSaver.GetActive` before each report, ignores out-of-order
responses, and reports PID zero for locked sessions or non-application windows.
Failed lock queries stop fresh reports. The driver expires reports after three
seconds using a monotonic clock and clears them immediately on KWin owner loss
or replacement. Locked/no-window/stale/unavailable detection falls back to Default;
it never substitutes all-running-process matching. Lock queries, heartbeat,
selection polling and bus delivery introduce latency; this is not an immediate
lock-screen input barrier. A restarted reporter resumes selection after fresh data.

The sidebar reports **available**, **locked**, **no application window**, or
**unavailable** from the driver's `foreground` state field. This is separate from
the active profile and binding-load acknowledgement. An absent/stale driver
heartbeat clears the reporter status too. No reporter is automatically enabled
by building, installing the driver, selecting a mode, or opening the GUI.

## Validation still required

The automated tests use temporary configuration, synthetic processes, headless
Swing, and mocked USB/uinput. They check active-PID isolation, Wine/native names,
duplicate priority, automatic-selection disable/resume, Default/Persistent,
report expiry, lock/no-window/owner changes, mode persistence, reporter archive
contents, status feedback, and binding-load feedback. When `dbus-daemon` is
available, a private GTestDBus daemon also checks object registration, accepted
compositor calls, rejected callers and owner loss. It never connects to the live
desktop bus. Without that executable the integration check explicitly reports a
skip; the state/matching tests still run.

Foreground validation must cover KDE Plasma 6 Wayland with a native Wayland app,
an XWayland app, and a Wine/Proton game, including focus changes, application exit,
no match, ambiguous association, lock/unlock, and unavailable/restarted detection.
Additional desktop/session combinations need separate recorded results before
claiming support. Physical G13 validation must check held keys, toggled/repeating
macros, M-layout retention, and requested-versus-reported activation. Building
and automated tests do not install, restart the service, or acquire the device.
Issue #14 remains open for that live desktop/session/hardware validation.

API references: [KWin scripting API](https://develop.kde.org/docs/plasma/kwin/api/)
and [KWin 6.8.3 scripting implementation](https://github.com/KDE/kwin/blob/v6.8.3/src/scripting/scripting.cpp)
(including the exposed `QTimer` constructor).
