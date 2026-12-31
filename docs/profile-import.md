# Importing Windows G13 profiles

Build and deploy both the driver and GUI from this version. Format 3 is a breaking configuration change: older drivers and GUIs do not understand command references. See migration/rollback below. Building with `make all` does not change the installed driver.

1. Open the new GUI and choose **Import…** below the profile list.
2. Select one Logitech Gaming Software `.xml` export.
3. Review the assignment count and warnings. Cancel makes no configuration changes.
4. Import saves a separate named profile and opens it for editing. Duplicate names receive a suffix; previous profiles are preserved.
5. Open **Profile details…** below the profile list to edit the name, executable and icon. To enable automatic selection, start the program, click **Choose running application…**, search by name or path, and select **Use executable**. Windows `.exe` programs running under Wine/Proton appear first; **Refresh** updates the list. You can also enter a Linux executable name or paste a Windows/Unix executable path, including a double-quoted path with spaces. The driver matches the executable basename. The editor keeps an absolute Linux path for icon lookup.
6. **Automatic profile selection** above the list enables running-application matching. Turn it off to use the default profile without matching running processes. This setting is global and survives GUI/driver restarts.
7. Open a profile's three-dot menu and choose **Set Default** for the fallback when no configured application is running. Enable or disable **Persistent profile** in the selected profile's details, or toggle **Set Persistent** in its three-dot menu, to keep that profile selected regardless of running applications. The menu can also delete named profiles; the existing-bindings profile is protected.

To duplicate a profile, open its three-dot menu and choose **Copy…**. Enter the new name in the dialog; Cancel leaves the profiles unchanged. The copy opens for editing with independent layouts, macros, icon, and application settings. Duplicate names receive a suffix. Copying also works for the existing-bindings profile and leaves default/persistent selections unchanged.

Imported M1–M3 layouts receive explicit switch assignments on the physical M keys. Choose a layout above the keypad to edit it. Any control can switch to M1, M2, or M3, and the M keys can be reassigned like other controls. **Choose…** under Pass through includes keyboard keys, mouse buttons, media controls, and common system keys.

The Device status names the driver-reported active profile. A persistent request remains Pending until fresh driver feedback reports that profile loaded. No heartbeat for five seconds shows unavailable/stale and clears held-button feedback. Use the matching driver version: older versions without heartbeat fields cannot confirm activation. A load acknowledgement does not validate physical key output.

The driver-confirmed active profile has an **IN USE** badge, accent stripe, and tinted row in the profile list in both themes. The editing selection is labeled **Editing** independently, so editing another profile does not hide which profile is in use. Failed loading or stale/unavailable driver feedback clears the active highlight. This applies equally to Persistent, automatic matching, and Default fallback.

Selecting a profile in the left list changes which profile is being edited; it does not change the driver's selection rule. Stop macro recording before changing the editing profile. The driver re-evaluates rules once per second and retains the current M1–M3 layout when the active profile changes. Use **Save details** after editing the name or executable.

## Profile icons

Double-click any profile or choose **Profile details…** from its menu. The preview shows the current icon. **Choose icon…** loads an image file. **Clear icon** removes it and restores the initial in the profile list. You can search with an existing icon or after clearing it. Select a result to preview it. **Save details** commits the changes, and **Cancel** discards the draft.

- **Find installed icons** checks the application executable, nearby game executables and icon images, Linux application launchers, Steam library manifests, Steam shortcuts and installed icon files. Browse to the executable or paste its full Linux path for the best results. For a saved basename, the editor also checks running processes for a path. When only a Windows drive path is available, use **Browse…** to locate the file in the Wine prefix or Steam library.
- **Search online** sends the editable search text to Wikimedia Commons and downloads up to eight previews. Try the game title followed by “logo” or “icon”. The search box starts with the profile name. You can change the query independently of the executable and profile name.
- **Find missing icons on update (all profiles)** is enabled by default. The editor checks local sources for existing profiles with an executable and no icon when the list loads and when you save profile details. It saves a single match automatically. For multiple matches, choose **Find installed icons** in **Profile details…** to review the options. This also works for profiles with only a name. Clearing an icon keeps it cleared until you change the executable or pick an icon. Uncheck the setting and save details to disable automatic lookup globally.

## Conversion

The importer reads active G13 assignments only, ignoring backup assignments and mappings belonging to mice, keyboards, or headsets. Windows M1–M3 become layouts 0–2; the fourth binding file is retained for storage compatibility and has metadata/default layout-switch entries, but no imported Windows assignments. Imported profiles explicitly map physical M1–M3 to the corresponding layouts, while all M buttons and MR remain available for reassignment. Other unspecified assignments remain unassigned rather than guessing Logitech's implicit defaults.

Supported actions:

- Standard keyboard keys, including modifiers, arrows, function keys F1–F12, and numeric keypad keys.
- Key combinations such as Shift+W, held until the physical G13 button is released, with an editable combination selector in the command dialog.
- Balanced key-down/key-up macros with delays up to 60 seconds per step. Single playback, repeat while held, and toggle on/off are imported, with a separate repeat delay. Repeating single-keystroke commands are converted to sequences. The command dialog also supports fixed repeat counts.
- Text blocks with absent/`normal` playback, using printable US-keyboard characters, tab, and newline. They remain editable as Text commands, including playback/repeat settings; newline sends Enter. `hasdelay="true"` enables the exported character delay (0–60000 ms), otherwise it is zero. Text is limited to 4096 characters and is emitted as US key positions, so the active desktop keyboard layout affects the resulting characters. Use **Edit command…** to change name, content, delay, and playback, then **Save command** to save. Command-only edits notify the driver through bank timestamps.
- M1, M2, and M3 functions, imported as editable layout-switch bindings. Email, web, media player, calculator, and My Computer functions emit Linux application-launch keys; desktop bindings determine which application opens.
- Joystick actions on G25–G29, imported as per-layout analog joystick mode with the stick press exposed as a gamepad button. The GUI's Joystick mode selector can switch a layout between analog axes and mapped direction keys.
  The stick press is independent of the direction mode. An imported gamepad button on G25 keeps the virtual joystick connected even in **Mapped keys** mode. Reassign or clear that button and any other gamepad actions to disconnect the virtual joystick in that layout.
  Analog output uses raw 0–255 X/Y values, centered at 128, without configurable calibration or deadzone. Binding reloads release old directional keys/buttons, cancel macros, and center both axes when the joystick is connected; this applies to bank/profile/mode changes and same-mode edits. Analog device teardown also centers axes. The next USB report resumes the physical position in analog mode. These transition checks use mocked hardware; physical output remains unverified. Unknown calibration/deadzone/mode attributes, child settings, or other joystick content are rejected with a warning and original XML rather than silently discarded.
  Public [Visio](https://github.com/MarkJerde/Logitech-G13-Profiles/blob/903e0300827bf8e6806dcf5fd5c146737b32ac11/WindowsProfiles/visio.xml) and [Wolfenstein](https://github.com/CompewterTutor/odin-dotfiles/blob/4b371180f303d7522bf79f68df52625cd1892623/logitech/wolfenstein.xml) exports use an empty `joystick` element. Only this verified form is converted; unknown setting attributes, child elements, and non-whitespace content remain unsupported with source XML retained. Import does not infer calibration or a deadzone.
- Per-bank backlight colors.

Printed G1–G22 map to internal indices 0–21. Logitech G23–G25 map to thumb buttons/joystick press (33–35). G26–G29 map clockwise from up to the driver's directional keys (36, 38, 39, 37). Validate these controls on your device as part of testing.

- Left/right/middle/back/forward mouse buttons, four wheel directions, double-click, common media tasks (track navigation, play/pause, stop, mute, volume), and editing/zoom/close-window hotkeys. See the [explicit task mapping and limits](windows-command-mapping.md) for every supported task and its Linux output, and [mouse-action semantics](windows-mouse-actions.md) for wheel/click playback and driver compatibility.

The entire Windows command list is retained, including unassigned and hidden commands. Each command keeps its source GUID, attributes (including color, hidden/original/backup flags), and source command XML. Active assignments refer to stable command IDs rather than copying action data; equal action sequences with different Windows GUIDs remain distinct commands. Source XML is reference metadata, not a Windows XML export facility, and editing a local command does not rewrite that reference XML.

Unsupported assigned actions remain unassigned and are listed in the import preview. Their command definitions are retained and marked unsupported in the command list, where they can be renamed or replaced with a supported action. Mouse-specific DPI/G-shift/mode-switch tasks, implicit `natural` commands, unknown keys, non-US text, unsupported macro events, desktop-specific maximize/minimize/show-desktop hotkeys, brightness functions, and unknown function tasks are not executed. Active-assignment warnings include the original command XML in the preview. Lua scripts are not executed. Imported Windows executable paths remain reference metadata and do not create matching rules automatically; choose the running program or paste its executable path in the profile details. The 44 readable G13 exports in the local review corpus imported without unsupported active assignments; five malformed XML files and two exports without G13 assignments were rejected. Personal exports are not included in the repository.

Only one profile per XML is accepted. Malformed XML, non-Logitech documents, ambiguous duplicate assignments, and exports without G13 assignments are rejected. XML DTDs/external entities are disabled; the source size limit is 4 MiB. Preview warning text is independently limited to 32,768 characters; each warning is limited to 2,048 characters and its XML excerpt to 1,024. Truncation is marked, omitted warnings are counted, and full original XML remains in the retained command catalog. Import leaves the source export unchanged.

## Commands and editing

Select a button on the preview, select a command in the right sidebar, and choose **Assign to button**. **Unassign button** clears only that assignment. **New command…** creates an independent command; **Edit command…** or a double-click opens the modal editor. Names appear on the preview, and editing one command updates every reference to it. Screen color and joystick mode remain per-layout controls. Switch joystick mode to **Mapped keys** to use directional key mappings.

The command dialog supports keyboard/mouse/media inputs, key combinations (Ctrl-click to select several keys), recorded key events, multiline text, layout switches, and joystick commands. Macro playback can run once, while held, toggle on/off, or a fixed number of times. **Save command** saves the staged command; Cancel leaves it unchanged. Recording must stop before saving. Unassign a command from M1–M3 before deleting it; any unused compatibility-bank references are cleared on deletion.

## Configuration migration and rollback

On first GUI launch, existing root-level and named profiles migrate automatically to `format=3`. There is no device/service restart or installation as part of migration. Existing format-2 assignments, layouts, colors, joystick mode, sequences, text, and names are preserved. Earlier implicit physical M-key defaults are materialized as before. Shared legacy bindings become shared commands, while assignments of the same macro with different repeat modes receive separate commands. Unassigned legacy macros remain available. Definitions are published before references; an interrupted migration resumes without duplicating commands.

Each original bank is backed up once as `bindings-N.properties.pre-commands` in its profile directory. Original `macro-N.properties` files remain in place. New profiles and XML imports use command files rather than legacy macro slots. Configuration changes made after migration exist only in the new command model.

For rollback, close the new GUI, stop the driver, restore the desired older release, and restore each affected bank from its `.pre-commands` backup. Keep command files if you intend to upgrade again; they can be archived with the profile directory. Restoring an old bank discards its later assignment edits, and old releases cannot use later command edits. Backups are local configuration data, not release artifacts. Deployment itself does not migrate configuration; migration runs when the GUI opens.

## Storage and testing

Profiles live in `$XDG_CONFIG_HOME/g13/profiles/<UUID>/` (normally `~/.config/g13/profiles/`). Each has four binding files, its own `commands/` collection, `profile.properties`, and an optional normalized 128-pixel `profile-icon.png`. The root-level legacy files remain intact. `default-profile` and `persistent-profile` contain stable IDs and are replaced atomically.

The driver resolves selection in this order: persistent profile; first alphabetically named profile whose configured executable is running; designated default; legacy Default. It examines `/proc/<pid>/exe` and command-line basenames, which covers native programs and Wine/Proton launches that expose the Windows executable as a separate command-line argument. Windows `.exe` basenames match without regard to letter case; native executable names remain exact and case-sensitive. Both Windows backslash paths and Unix paths are supported, including double-quoted paths with spaces. Match the actual application executable rather than a shared Wine/Proton loader or launcher. Programs with the same executable basename share a match regardless of their install directory or Wine prefix. The picker can only show processes readable by the GUI; processes hidden from the driver cannot trigger matching. This is running-process detection, not foreground-window detection. If several configured applications run together, alphabetical profile order is deterministic.

`make test` uses temporary configuration, a synthetic `/proc`, mocked USB/uinput, and headless Swing. It covers XML security, mapping, backups, warnings, duplicate imports, icon normalization, default/persistent rules, running-app selection, legacy preservation, held chords, macro cancellation, clearing stale bindings, and live profile changes. No new runtime dependency is introduced.

To additionally validate local exports without importing into your actual configuration:

```sh
bash g13-driver/src/tests/test_profiles.sh "$PWD/example-profiles"
```

The path above is a placeholder for your own exports; no personal export corpus is included in the repository. The command reports results for the files you supply and does not import them into your live configuration. These are parser/conversion checks, not hardware validation. Folder import and true foreground-window selection remain future work; the converter and storage APIs are independent of the file chooser for that purpose. See [the issue audit](issue-audit.md) for outstanding validation, including text playback and joystick transitions.

See [application selection](application-selection.md) for the foreground-detection scope and remaining desktop validation.
