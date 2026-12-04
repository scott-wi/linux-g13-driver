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

## Foreground support requirements and next implementation

The development session on 2026-12-04 reports KDE Plasma 6 and Wayland. This is the
initial target for foreground design, pending confirmation of any additional
desktops. The current implementation still matches running processes; no
foreground backend is implemented or validated. An X11 active-window solution
alone would not cover native Wayland applications on this session.

Before implementing a backend:

- Establish a supported KWin/Plasma version range and an available mechanism for
  native Wayland and XWayland windows. Do not add a runtime/build dependency
  without Scott's explicit approval.
- Keep window identity separate from executable reference paths. Define how
  desktop application identity, executable PID, and Wine/Proton identity resolve
  to existing associations, including missing or inaccessible process metadata.
- For foreground mode, match only the active application. Preserve deterministic
  name/UUID priority for duplicate associations. No match, application exit,
  lock-screen, or unavailable detection should use Default, unless Persistent is
  set. Do not silently replace foreground semantics with running-process matching.
- Expose detection mode and availability explicitly, and retain the global
  enable switch and Persistent override. Any desktop integration must have a
  clear enable/disable and cleanup lifecycle.

## Validation still required

The automated tests use temporary configuration, synthetic processes, headless
Swing, and mocked USB/uinput. They check automatic-selection disable/resume,
default and Persistent priority, heartbeat expiry, pending/confirmed feedback,
failed binding loading, and the existing held-key/macro cleanup behavior.

Foreground validation must cover KDE Plasma 6 Wayland with a native Wayland app,
an XWayland app, and a Wine/Proton game, including focus changes, application exit,
no match, ambiguous association, lock/unlock, and unavailable/restarted detection.
Additional desktop/session combinations need separate recorded results before
claiming support. Physical G13 validation must check held keys, toggled/repeating
macros, M-layout retention, and requested-versus-reported activation. Building
and automated tests do not install, restart the service, or acquire the device.
Issue #14 remains open for the foreground backend and that validation.
