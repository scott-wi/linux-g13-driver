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

Validation update, 2026-12-07: the distro rows below now reference the [twelve-target container record](validation/2026-12-07-containers.md). These are staged/headless/mock checks, not the missing live matrix. Issues #10 and #13 have closed on their software criteria; the historical audit should not be read as reopening them. Other implementation PRs remain tracked on their issue pages.

| Issue | Current evidence | Remaining work / disposition |
| --- | --- | --- |
| [#2: legacy user-local upgrades](https://github.com/scott-wi/linux-g13-driver/issues/2) | Twelve isolated deployment scenarios include legacy conflicts/backups; real release bytes pass repeated staged user/system installs across the recorded containers. | Actual legacy service migration, scope switching, activation and recovery still need live guest/device evidence. Keep open. |
| [#3: apt distributions](https://github.com/scott-wi/linux-g13-driver/issues/3) | Updated 2026-12-07: Ubuntu 24.04/26.04/26.10 and Debian 12/13 build/test plus clean-runtime staged deployment passed; Ayatana provider builds are supported. | Public dependency-helper Java-provider approval/validation and the desktop/systemd/legacy/device matrix remain. Keep open. |
| [#4: pacman distributions](https://github.com/scott-wi/linux-g13-driver/issues/4) | Updated 2026-12-07: Arch and CachyOS build/test plus clean-runtime staged deployment passed with signature checks and fatal hook-error checks intact. | Public helper, preserved previous snapshots and desktop/systemd/legacy/device validation remain. Keep open. |
| [#5: zypper distributions](https://github.com/scott-wi/linux-g13-driver/issues/5) | Updated 2026-12-07: Leap 16.0/16.1 and Tumbleweed build/test plus clean-runtime staged deployment passed with the explicitly approved container font package. | Public helper and desktop/systemd/legacy/device validation remain. Keep open. |
| [#6: folder import](https://github.com/scott-wi/linux-g13-driver/issues/6) | Converter/storage can be reused, but GUI accepts one XML and parser requires one profile. | Folder preview, per-file results, cancellation, and duplicate policy are not implemented. Keep open. |
| [#7: text blocks](https://github.com/scott-wi/linux-g13-driver/issues/7) | PR #23 added `convertText`, `TextMacroCodec`, editable text macros, timing, and warnings. Java/native tests cover conversion, GUI persistence, and macro cancellation. | Physical playback and switching/cancellation need verification; broaden edge-case coverage as needed. Keep open per Scott. |
| [#8: analog joystick](https://github.com/scott-wi/linux-g13-driver/issues/8) | PR #23 added import, per-layout selector, `stick=absolute`, and gamepad press. Native tests check mode and button output. | Axis reset on mode/profile transitions, deadzone semantics, unsupported settings, and physical-axis verification remain. Keep open. |
| [#9: mouse import](https://github.com/scott-wi/linux-g13-driver/issues/9) | Updated 2026-12-07: five held buttons, four wheel directions, and double-click are supported through the [explicit mapping](windows-mouse-actions.md). GUI/native wheel encoding, repeat/storage round trips, held-button cancellation, and mocked capabilities/routing tests are implemented. | Mouse-specific DPI/device tasks are explicitly unsupported. Physical middle-click/wheel/double-click verification remains. Keep open. |
| [#10: bank/system commands](https://github.com/scott-wi/linux-g13-driver/issues/10) | Explicit mapping inventory, preserved source and bounded warnings are merged through PRs #38/#40 with software regression coverage. | Closed after its software acceptance criteria were verified; physical desktop/device behavior is not claimed. |
| [#11: toggle/repeating keystrokes](https://github.com/scott-wi/linux-g13-driver/issues/11) | Sequences, text, and repeating single keystrokes support one-shot/while-held/toggle repeat with separate delays; the editor also supports fixed counts. Tests cover repeat cancellation and balanced releases. | Physical playback validation remains. Keep open. |
| [#12: conversion coverage](https://github.com/scott-wi/linux-g13-driver/issues/12) | Text, M1–M3, and joystick conversion were added. | Import key table is still bounded; unknown/unbalanced macro events remain unsupported. Broader inventory/fixtures are outstanding. Keep open. |
| [#13: chord editor](https://github.com/scott-wi/linux-g13-driver/issues/13) | Unified held-chord capture/editor, left/right distinctions, validation, persistence and mocked release/profile-switch checks are implemented. | Closed 2026-12-04; physical playback is not claimed by the software tests. |
| [#14: application selection](https://github.com/scott-wi/linux-g13-driver/issues/14) | Executable association, `/proc` matching, deterministic priority, Default/Persistent controls, a global automatic-selection toggle, and fresh profile-load feedback are implemented with synthetic tests. | Foreground-window selection and desktop/session/hardware validation remain; see [application selection](application-selection.md). Keep open. |
| [#15: Lua](https://github.com/scott-wi/linux-g13-driver/issues/15) | Importer reports scripts without executing them. | Supported API/runtime model, execution limits, and fixtures remain unimplemented. Keep open. |
| [#16: implicit defaults](https://github.com/scott-wi/linux-g13-driver/issues/16) | Imports install explicit physical M1–M3 switches and keep a fourth compatibility file. | Logitech missing/backup/inherited-assignment semantics are unverified; other omitted bindings stay unassigned. Keep open. |

Primary evidence is in `LogitechProfileImporter.java`, `TextMacroCodec.java`,
`ProfileStore.java`, `ProfileSidebar.java`, `KeybindPanel.java`, `DriverState.java`,
and the Java tests under `g13-config-tool/src/`; native behavior is in
`ConfigPath.cpp`, `G13.cpp`, `Output.cpp`, and `g13-driver/src/tests/`.
The text/joystick/layout import implementation was merged in
[PR #23](https://github.com/scott-wi/linux-g13-driver/pull/23); persistent controls
were restored in [PR #26](https://github.com/scott-wi/linux-g13-driver/pull/26).
