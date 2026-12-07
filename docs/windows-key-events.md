# Windows key and macro-event conversion

The importer converts verified LGS tokens to Linux input codes. It does not infer
unknown key names, repair unbalanced streams, or discard an unsupported event
from an otherwise accepted macro. The whole affected command stays unassigned,
with an actionable warning and retained original XML.

## Inventory and mappings

The public [all-key/functions export](https://github.com/Metallicow/Logitech-Gaming-Keyboard-Profiles/blob/056aec5620b84057d5efcf12e45ceba82f8d006e/G11/AllKeyboardKeys_Functions.xml)
contains keypad, menu, and media tokens missing from the earlier importer. A
public [G15 export](https://github.com/TaranVH/2nd-keyboard/blob/12ab6c7daf4f0b6a954245c9f82c2a6846b7f6a4/Settings_and_shortcuts/OLD_settings/Taran%20KB%20Logitech%20G15%20Premiere%20profile%20-%20June%202017.xml)
verifies F13–F24 spellings and balanced key/delay streams. These are shared LGS
formats; they do not establish physical G13 output correctness. Tests contain
synthetic commands, not copies of personal exports.

| Exported token | Linux result | Code |
| --- | --- | --- |
| `F13`–`F24` | KEY_F13 through KEY_F24 | 183–194 |
| `APPKEY` | KEY_COMPOSE (application/menu position) | 127 |
| `NUMSLASH` | KEY_KPSLASH | 98 |
| `NUMSTAR` | KEY_KPASTERISK | 55 |
| `VOLUME_MUTE` | KEY_MUTE | 113 |
| `MEDIA_NEXT_TRACK` | KEY_NEXTSONG | 163 |
| `MEDIA_PLAY_PAUSE` | KEY_PLAYPAUSE | 164 |
| `MEDIA_PREV_TRACK` | KEY_PREVIOUSSONG | 165 |
| `MEDIA_STOP` | KEY_STOPCD | 166 |

Existing aliases `APPLICATION`, `NUMDIVIDE`, and `NUMMULTIPLY` are retained.
Standard letters, digits, punctuation, F1–F12, navigation keys and numeric keypad
keys remain supported. Tokens are case-sensitive. Left/right modifiers remain
distinct, as do main Enter versus keypad Enter and Slash versus keypad Slash.
A keystroke can contain one key and distinct modifier tokens; source order is
preserved. Repeating keystrokes press in that order and release in reverse order,
retaining the exported repeat mode and 0–60000 ms repeat delay.

## Macro events and fidelity

Verified `multikey` events are:

- `key value="TOKEN" direction="down|up"`: keyboard/media key state changes.
- `delay milliseconds="N"`: integer delay from 0 through 60000 ms.
- `mousebutton button="left|right" direction="down|up"`: pointer-button state
  changes, using Linux BTN_LEFT (272) and BTN_RIGHT (273).

Public [left-button events](https://github.com/JiaqinKang/apexNoRecoilMacro/blob/3fa6d71d707a49125062ee0b2c36f8f8f13da4fb/MarcoScripts/LogitechGameSoftware1080p.xml)
and [left/right-button streams](https://github.com/MrFums/LogitechProfiles/blob/36e9472a9b3b4279801d8c073ab61e05d6c484d4/Valorant/LOW%20VALORANT.xml)
verify the XML shape and button spellings. A further [public export](https://github.com/BlueSkyXN/KLBQ-Macro/blob/c5b66b14184e6009622ffdc0b891aedf8a3d02f3/KLBQ-Macro.xml)
contains relative `mousemove` events. Movement remains unsupported: the importer
does not guess timing, absolute coordinates, acceleration, or a replacement
keystroke. Other mouse-button spellings and wheel events also remain unsupported
inside multikey streams until their formats and faithful output are implemented.
Separate `mousefunction` actions still support their documented five buttons.

Keyboard and supported pointer-button events can be interleaved; their exact
order and delays are retained. Every down must have a matching up, with no
duplicate down or unmatched up. Intentionally held/unbalanced exports are rejected
as a whole rather than being released at an invented point or held indefinitely.
Native cancellation releases generated held keys and pointer buttons, including
when a delay is in progress.

Unknown child elements, nested leaf content, unexpected key/event attributes,
invalid modifiers, duplicate keys/modifiers, and non-whitespace text inside a
keystroke or multikey action are rejected. XML namespace declarations and normal
formatting whitespace are accepted. This prevents incomplete conversion from
silently changing an action's meaning.

## Verification and limits

`make test` checks each new token in both single-key and macro forms, preserves
left/right and keypad locations, checks repeated extended chords and timing limits,
and rejects mixed valid/unsupported streams without publishing partial macros.
Native mocked tests cover cancellation with simultaneously held keyboard and
pointer buttons. Existing bank/profile reload and macro-cancellation tests remain
in place. Physical keyboard layout, desktop handling of menu/media keys, and
actual device output are outside these automated checks.
