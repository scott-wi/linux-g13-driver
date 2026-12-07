# Windows function, editing and media import

The importer uses the following explicit allowlist for G13 assignments. Task names
are case-insensitive; action categories are distinct. These actions use the existing
native bank, held chord and passthrough key formats, with no new dependencies or
configuration format. They never execute a Windows path, shell command, script,
or arbitrary task string.

## Inventory and evidence

Logitech's [LGS guide](https://www.logitech.com/assets/51813/3/lgs-guide.pdf)
(PDF pages 66–71) lists three M banks, five application functions, seven media tasks,
and eleven editing/window/zoom hotkeys. The task spellings below were checked
against a public [all-functions XML export](https://github.com/Metallicow/Logitech-Gaming-Keyboard-Profiles/blob/056aec5620b84057d5efcf12e45ceba82f8d006e/G11/AllKeyboardKeys_Functions.xml).
That export is from a keyboard; it supplies the shared LGS command vocabulary,
not evidence that every command has been assigned on a G13. Public G13 exports
provide examples of assigned [bank switches and paste](https://github.com/MarkJerde/Logitech-G13-Profiles/blob/903e0300827bf8e6806dcf5fd5c146737b32ac11/WindowsProfiles/visualStudio.xml),
and [copy/paste/cut plus a brightness function](https://github.com/cheshire137/logitech-g13-profiles/blob/5afe1913d006cc31d54679ed915b36082306cbb0/Default%20Profile.xml).
The tables define support for these command categories when explicitly assigned
to a G13. This is a bounded inventory, not an exhaustive LGS schema.

## Supported mapping

`function` actions:

| Exported task | Linux result | Saved action |
| --- | --- | --- |
| `M1` | Switch to layout M1 | `b,0` |
| `M2` | Switch to layout M2 | `b,1` |
| `M3` | Switch to layout M3 | `b,2` |
| `email` | KEY_MAIL | `p,k.155` |
| `web` | KEY_WWW | `p,k.150` |
| `mediaplayer` | KEY_MEDIA | `p,k.226` |
| `calculator` | KEY_CALC | `p,k.140` |
| `mycomputer` | KEY_COMPUTER | `p,k.157` |

Application functions emit Linux launch keys. The desktop must bind those keys
to applications; importing does not configure desktop shortcuts or guarantee that
an application opens. Function actions with `pressed` or `toggle` repeat are
unsupported, including bank switches.

`hotkeys` actions:

| Exported task | Linux chord | Saved action |
| --- | --- | --- |
| `copy` | Left Ctrl+C | `c,29,46` |
| `paste` | Left Ctrl+V | `c,29,47` |
| `cut` | Left Ctrl+X | `c,29,45` |
| `undo` | Left Ctrl+Z | `c,29,44` |
| `redo` | Left Ctrl+Left Shift+Z | `c,29,42,44` |
| `closewindow` | Left Alt+F4 | `c,56,62` |
| `zoomin` | Left Ctrl+= | `c,29,13` |
| `zoomout` | Left Ctrl+- | `c,29,12` |
| `defaultzoom` | Left Ctrl+0 | `c,29,11` |

These are conventional Linux shortcuts, not application APIs. Redo deliberately
uses Ctrl+Shift+Z; applications expecting Ctrl+Y can be edited after import.
Zoom uses US keyboard positions, and application bindings and the active keyboard
layout affect the result. Chords remain held until the G13 control is released.

`media` actions:

| Exported task | Linux key | Saved action |
| --- | --- | --- |
| `playpause` | KEY_PLAYPAUSE | `p,k.164` |
| `stop` | KEY_STOPCD | `p,k.166` |
| `previoustrack` | KEY_PREVIOUSSONG | `p,k.165` |
| `nexttrack` | KEY_NEXTSONG | `p,k.163` |
| `volumeup` | KEY_VOLUMEUP | `p,k.115` |
| `volumedown` | KEY_VOLUMEDOWN | `p,k.114` |
| `mute` | KEY_MUTE | `p,k.113` |

Media and hotkey actions also support the existing `pressed` and `toggle` modes:
press keys in the listed order, release in reverse order, then wait the exported
repeat delay. The desktop/player determines how media keys are handled.

## Unsupported actions and preview

`hotkeys` tasks `maxwindow`, `minwindow`, and `showdesktop` remain unsupported:
Linux desktops do not share a reliable default shortcut for these operations.
`function` task `cycle_brightness` remains unsupported; the import does not assume
whether it refers to a monitor or device backlight. Unknown tasks, wrong-category
tasks, multiple tasks, and nested/extra command elements also remain unsupported.
Shortcuts containing Windows executable strings, scripts, and other unsupported
command categories remain unassigned. No fallback launches or shell interpretation
are attempted.

The preview warning includes the assignment, reason, and original command XML
(including its name and task). XML excerpts are limited to 1,024 characters,
each warning to 2,048 characters, and the combined warning text to 32,768
characters, including separators and the omitted-warning count. Truncated text
is marked `[truncated]`; warnings beyond the total budget are counted in a final
notice. Normal-sized warnings remain complete. The retained command catalog stores full XML in
`source.xml`, plus the unsupported reason, so the command can later be replaced
in the editor. Unassigned definitions are also retained; warnings describe active
G13 assignments only.

## Verification

`make test` checks every supported task's conversion, assignment across M1–M3,
command storage, repeat behavior, unsupported warnings, bounded previews with
accurate omission counts, and full original XML retention
with synthetic profiles. Native tests exercise the same format-3 bank command
on a G-key and a physical M key while a chord and while-held/toggled macro are
active. Switching cancels a long macro delay and releases held outputs before
loading the destination bank. No personal exports are committed.

These checks use isolated configuration and mocked USB/uinput. Desktop launch-key
bindings, application shortcuts, media handling, and physical G13 output still
need manual validation on the user's desktop.
