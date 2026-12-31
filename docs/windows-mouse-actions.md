# Windows mouse-action import

G13 assignments use a bounded LGS mouse-function allowlist. The shared task
vocabulary is present in the public [all-functions export](https://github.com/Metallicow/Logitech-Gaming-Keyboard-Profiles/blob/056aec5620b84057d5efcf12e45ceba82f8d006e/G11/AllKeyboardKeys_Functions.xml).
Active G13 assignments in public [Visio](https://github.com/MarkJerde/Logitech-G13-Profiles/blob/903e0300827bf8e6806dcf5fd5c146737b32ac11/WindowsProfiles/visio.xml)
and [Star Citizen](https://github.com/gortiz/G13/blob/9718e676dcac47bb7298afd826f26aa1c2e432ae/Star%20Citizen/ac-0.9-v0.1.xml)
exports use all four wheel directions. These exports supply schema evidence;
repository tests contain synthetic fixtures rather than personal exports.

## Supported tasks

| `mousefunction` task | Linux output | Lifetime |
| --- | --- | --- |
| `leftclick` | BTN_LEFT (272) | Held until the G13 control is released |
| `rightclick` | BTN_RIGHT (273) | Held until release |
| `middleclick` | BTN_MIDDLE (274) | Held until release |
| `back` | BTN_SIDE (275) | Held until release |
| `forward` | BTN_EXTRA (276) | Held until release |
| `scrollup` | REL_WHEEL +1 | One vertical detent per playback |
| `scrolldown` | REL_WHEEL -1 | One vertical detent per playback |
| `scrollright` | REL_HWHEEL +1 | One horizontal detent per playback |
| `scrollleft` | REL_HWHEEL -1 | One horizontal detent per playback |
| `doubleclick` | Two left-button down/up pairs, 50 ms apart | Complete sequence per playback |

Wheel and double-click commands are stored as editable macros. Once, while-held,
and toggle playback retain the exported repeat mode and repeat delay. Repeats
with zero delay use the native minimum pause of 1 ms between complete sequences.
The editor also supports fixed repeat counts. Desktop scroll preferences and
click thresholds affect application behavior; no Windows desktop setting is
assumed or imported. Double-click means the explicitly defined 50 ms sequence,
not a query of the Windows double-click interval.

DPI increase/decrease, default DPI, DPI cycling/shift, and device mode-switch
functions (`dpiup`, `dpidown`, `defaultdpi`, `dpicycling`, `dpishift`, `modeswitch`)
remain unsupported. These settings belong to another Logitech device and are
not translated into arbitrary keyboard shortcuts. Unknown tasks retain precise
warnings and source XML and stay unassigned. Mouse movement events and unverified
wheel encodings inside Windows multikey streams are outside this task allowlist.

## Shared GUI/native contract

Existing held mouse-button bindings still use `p,k.CODE`. Wheel sequences add
`wv.1`/`wv.-1` (up/down) and `wh.1`/`wh.-1` (right/left) to the existing `kd`, `ku`,
and `d` macro steps. Values other than +1 or -1 are rejected by the editor.
Double-click uses `kd.272,ku.272,d.50,kd.272,ku.272`. No new dependency or profile
migration is required; existing bindings and macros keep their encodings.
Use the matching GUI and driver build: older drivers do not implement wheel
steps and older GUIs cannot validate them. Unsupported native opcodes now disable
the whole macro rather than executing a partial sequence.

The G13 Pointer advertises both wheel axes, and all EV_REL events route to it.
Keyboard and joystick routing remain separate. Event dispatch visits only the
populated descriptor slots; it must never inspect uninitialized slots when an
event targets a single device. Synchronization frames go to the keyboard and pointer, plus the virtual joystick while it is connected.

Reloading bindings stops macros and releases held generated/passthrough buttons.
Wheel detents already emitted cannot be undone; cancellation prevents later
steps and repeats. A double-click cancelled during the inter-click delay does
not emit its second click.

## Verification

`make test` checks all five new task mappings, storage and command-editor round
trips, repeat modes/delays, unsupported tasks, wheel validation, four native wheel
values with fixed counts, double-click timing, and cancellation with held mouse
buttons during a long delay. A separate native test wraps every uinput device
operation and checks capabilities, routing, and setup-failure cleanup entirely
in memory. It never opens the real uinput device.

These are automated tests with isolated configuration and mocked USB/uinput.
Physical middle-click/wheel/double-click behavior is not verified; issue #9 stays
open for its physical-device acceptance criterion.
