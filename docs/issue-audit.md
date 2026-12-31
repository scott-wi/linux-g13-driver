# Issue audit, 2026-09-29

Reviewed all 15 open issues in `scott-wi/linux-g13-driver` against main at
[`818de12`](https://github.com/scott-wi/linux-g13-driver/commit/818de121bfc328f2791dc5b0fd9d20a3107d2905).
`make all` and `make test` passed on Fedora 44 x86_64. Tests cover 10 deployment
scenarios, 20 preview-installer scenarios, Java import/storage/headless Swing,
and native actions with mocked USB/uinput. No installation, live service restart,
or physical-device validation was performed.

No open issue is fully verified against all of its acceptance criteria. In
particular, Scott confirmed that #7 should remain open for hardware verification.
Implemented portions should not be mistaken for completed end-to-end validation.

Implementation update, 2026-12-03: reusable named commands, migration, a modal command editor, toggle/repeating commands, mouse-button/media/hotkey import, and a combination editor are implemented. The relevant rows below reflect these additions; physical-device validation remains outstanding.

| Issue | Current evidence | Remaining work / disposition |
| --- | --- | --- |
| [#2: legacy user-local upgrades](https://github.com/scott-wi/linux-g13-driver/issues/2) | `test_deploy.sh` covers isolated legacy conflict/backup behavior. | Real legacy user-local migration, scope switching, activation, and recovery matrix remain unverified. Keep open. |
| [#3: apt distributions](https://github.com/scott-wi/linux-g13-driver/issues/3) | Dependency helper includes apt package mappings. | Debian/Ubuntu clean-install and upgrade matrix has no recorded validation. Keep open. |
| [#4: pacman distributions](https://github.com/scott-wi/linux-g13-driver/issues/4) | Dependency helper includes pacman mappings. | Arch and derivative clean-install and upgrade matrix remains unverified. Keep open. |
| [#5: zypper distributions](https://github.com/scott-wi/linux-g13-driver/issues/5) | Dependency helper includes zypper mappings. | Leap/Tumbleweed clean-install and upgrade matrix remains unverified. Keep open. |
| [#6: folder import](https://github.com/scott-wi/linux-g13-driver/issues/6) | Converter/storage can be reused, but GUI accepts one XML and parser requires one profile. | Folder preview, per-file results, cancellation, and duplicate policy are not implemented. Keep open. |
| [#7: text blocks](https://github.com/scott-wi/linux-g13-driver/issues/7) | PR #23 added `convertText`, `TextMacroCodec`, editable text macros, timing, and warnings. Java/native tests cover conversion, GUI persistence, and macro cancellation. | Physical playback and switching/cancellation need verification; broaden edge-case coverage as needed. Keep open per Scott. |
| [#8: analog joystick](https://github.com/scott-wi/linux-g13-driver/issues/8) | PR #23 added import, per-layout selector, `stick=absolute`, and gamepad press. Updated 2026-12-07: only the verified empty joystick form imports; unknown settings warn and remain unassigned. Reloads and analog teardown center axes at 128; native tests cover bank/profile/mode transitions, same-mode edits, raw ranges, held-key/button release, and preserved thumb bindings. | Additional exported-setting/deadzone support and physical-axis verification remain. Keep open. |
| [#9: mouse import](https://github.com/scott-wi/linux-g13-driver/issues/9) | Updated 2026-12-07: five held buttons, four wheel directions, and double-click are supported through the [explicit mapping](windows-mouse-actions.md). GUI/native wheel encoding, repeat/storage round trips, held-button cancellation, and mocked capabilities/routing tests are implemented. | Mouse-specific DPI/device tasks are explicitly unsupported. Physical middle-click/wheel/double-click verification remains. Keep open. |
| [#10: bank/system commands](https://github.com/scott-wi/linux-g13-driver/issues/10) | Updated 2026-12-04: [explicit inventory/mapping](windows-command-mapping.md) covers bank, editing, media and application functions; unsupported active commands show original XML in the preview. Synthetic import/storage tests cover each mapping; native G-key/M-key bank tests cover held chords and active while-held/toggle macros. | Desktop launch bindings, application shortcuts, media handling and physical-device validation remain. Keep open. |
| [#11: toggle/repeating keystrokes](https://github.com/scott-wi/linux-g13-driver/issues/11) | Updated 2026-12-07: key/chord/sequence/text modes and 0/60000 ms repeat delays round-trip through import, storage, and the editor. Native tests cover every mode across bank/profile changes and handler teardown, rapid long-delay toggling, zero-delay throttling, and worker-start/stop races. | Software criteria are covered by the lifecycle cleanup PR; physical playback is not claimed. |
| [#12: conversion coverage](https://github.com/scott-wi/linux-g13-driver/issues/12) | Text, M1–M3, and joystick conversion were added. | Import key table is still bounded; unknown/unbalanced macro events remain unsupported. Broader inventory/fixtures are outstanding. Keep open. |
| [#13: chord editor](https://github.com/scott-wi/linux-g13-driver/issues/13) | A single Keypress capture handles individual keys and held chords. Direct keypad double-click starts capture immediately and assigns on full release, with automatic names for new mappings. Mouse and categorized Special Key selectors cover less common inputs, including F13–F24. Headless tests cover direct capture/application, cancellation, left/right modifiers, unchanged import order, numeric keys, invalid-key validation, editing and profile-local persistence. Mocked native tests cover releasing a held chord during command reload and profile switching. | Physical combination playback and interactive usability validation remain. Keep open. |
| [#14: application selection](https://github.com/scott-wi/linux-g13-driver/issues/14) | Executable association, `/proc` matching, deterministic priority, Default/Persistent controls, a global automatic-selection toggle, and fresh profile-load feedback are implemented with synthetic tests. | Optional KDE foreground mode now has active-PID matching, a bundled opt-in reporter, owner authentication, lock/freshness fallback and private-bus tests. Live desktop/session/hardware validation remains; see [application selection](application-selection.md). Keep open. |
| [#15: Lua](https://github.com/scott-wi/linux-g13-driver/issues/15) | Importer reports scripts without executing them. | Supported API/runtime model, execution limits, and fixtures remain unimplemented. Keep open. |
| [#16: implicit defaults](https://github.com/scott-wi/linux-g13-driver/issues/16) | Imports install explicit physical M1–M3 switches and keep a fourth compatibility file. | Logitech missing/backup/inherited-assignment semantics are unverified; other omitted bindings stay unassigned. Keep open. |

Primary evidence is in `LogitechProfileImporter.java`, `TextMacroCodec.java`,
`ProfileStore.java`, `ProfileSidebar.java`, `KeybindPanel.java`, `DriverState.java`,
and the Java tests under `g13-config-tool/src/`; native behavior is in
`ConfigPath.cpp`, `G13.cpp`, `Output.cpp`, and `g13-driver/src/tests/`.
The text/joystick/layout import implementation was merged in
[PR #23](https://github.com/scott-wi/linux-g13-driver/pull/23); persistent controls
were restored in [PR #26](https://github.com/scott-wi/linux-g13-driver/pull/26).
