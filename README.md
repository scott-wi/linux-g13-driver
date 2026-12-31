# G13 Linux Driver & GUI (Modernized Fork)

A Linux driver and configuration GUI for the Logitech G13. Validated distributions
include **Ubuntu, Fedora, Arch Linux, and CachyOS**; see
[distribution support](#distribution-support) for versions and test coverage.

## Install directly from GitHub

Prebuilt previews are available for DNF-managed Fedora 44 and 45 on x86_64.
For Ubuntu, Arch Linux, and CachyOS, use the [source-build instructions](#build--installation).

Close the G13 configuration window, then run this as your normal desktop user:

```bash
curl -fsSL https://raw.githubusercontent.com/scott-wi/linux-g13-driver/main/install.sh | bash
```

The installer requests sudo when needed, installs or upgrades the latest preview,
and preserves your configuration. See [options and recovery](docs/previews.md).

## Distribution support

The following x86_64 environments have passed automated source builds, tests,
clean-runtime dependency checks, and staged user/system installation checks:

| Distribution | Validated versions | Installation method |
| --- | --- | --- |
| Fedora | 45 and 44 | GitHub preview installer above, or source build |
| Ubuntu | 26.10, 26.04 LTS, and 24.04 LTS | [Build from source](#build--installation) |
| Arch Linux | Current rolling packages | [Build from source](#build--installation) |
| CachyOS | Current rolling packages, generic x86_64 image | [Build from source](#build--installation) |

These are container validation results, not complete desktop or physical-device
certification. GUI/tray integration, live systemd startup, udev permissions,
reboot persistence, and G13 hardware behavior still need separate validation.
Pop!_OS 26.04/24.04 and previous Arch/CachyOS snapshots remain unvalidated.
See [the test matrix and its coverage](docs/distro-testing.md).

## About this fork

Forked from [Lordbooker/linux-g13-driver](https://github.com/Lordbooker/linux-g13-driver). Thanks to the original maintainer for building the foundation.

The original project is over 10 years old. This fork has been refactored to use modern C++ standards for the driver and modern Java standards (Java 17 with Maven) for the configuration GUI.

For a short code and behavior overview, see [How the G13 app works](docs/architecture.md). Development instructions are in [AGENTS.md](AGENTS.md).

## Features

* **C++17 driver:** Keyboard, mouse-button, media/system-key, and analog joystick output, with RGB backlighting and a scriptable LCD.
* **Java 17 GUI:** Named profiles, three editable layouts, recorded and text macros, light/dark appearance, and a resizable keypad preview with live physical-input highlighting.
* **Profile selection:** Match running Linux applications, choose a default fallback, or pin a persistent profile. Import individual Logitech Gaming Software XML profiles.

## Requirements

### Base Requirements

You need to install the following packages via your package manager:

* A C++17 compiler, `make`, `cmake`, and `pkg-config`
* GTK3, libusb-1.0, and AppIndicator3 development packages (names vary by distribution)
* A Java 17+ JDK with desktop/AWT support and `maven`
* `curl` and `jq` for the preview installer and its tests
* Optional: `python-psutil` (only for the existing LCD monitor example)

### Automated Dependency Installation

Install build dependencies using the helper at `g13-driver/src/scripts/install_deps.sh`, invoked from the repository root:

```bash
make dependencies
```

## Build & Installation

Build a versioned release locally, then deploy that release:

```bash
make dependencies    # Optional: install build dependencies (uses sudo)
make all             # Build and package into dist/; no installation
make test            # Deployment, downloader, Java GUI/import, and native action tests
make install-user    # Install the built release for this user
# OR: sudo make install  # Install it system-wide
```

Run `./reinstall.sh` as your desktop user to rebuild, reinstall, and restart the
driver. The script uses your managed per-user service when present, including
when both scopes are installed. System-wide and first-time installs prompt for
sudo. The script checks that the restarted driver stays active for six seconds.

For quick testing of the current checkout on a system-wide managed installation,
run `./local-make.sh` as your desktop user. It builds the driver and Java GUI,
installs the local release through `sudo`, refreshes device access, and restarts
the user service. Close and reopen the configuration window afterward. Per-event
input logging is disabled by default; use `./local-make.sh --debug-input` when a
trace is needed.

To enable or restart the user service as part of user deployment, use
`make install-user DEPLOY_FLAGS=--activate`.

An extracted release works without the source checkout: run
`bash install.sh install --scope user --activate` from its directory.
The installer preserves the previous release for rollback and leaves user bindings
and macros intact. System-wide installation registers a user service; each desktop
user enables/restarts it separately.

See [Release deployment](docs/releases.md) for installed paths, platform requirements,
one-time device permissions, legacy migration, updates, rollback, and staged installs.

## How to use the Driver and GUI

### Controlling the Driver
The driver runs in the background via Systemd.

Check Status:

```bash
systemctl --user status g13
```

View Logs:

```bash
journalctl --user -u g13 -f
```

Restart Driver:

```bash
systemctl --user restart g13
```


### Use the Config Tool

Double-click the G13 tray icon to open the editor or bring its existing window to the front. Some desktops send the same action on a single click. If your desktop opens the tray menu, select **Configure G13**. The menu also includes **Quit Driver**.

Alternatively, run it from the terminal:

```bash
g13-gui
```

The GUI can also edit configuration while the driver is stopped.

![Configuration tool with a sample profile and reusable commands](docs/ConfigTool.png)

Select a profile to edit its layouts. Double-click the row or choose **Profile details…** to edit its name, application executable, persistence, and icon. **New…** and **Import…** are below the list. The row menu also offers **Set Default**, **Set Persistent**, copying and deletion. Selecting a row alone does not activate that profile on the device.

In **Profile details**, choose **Find installed icons** to preview icons from the game folder, applications menu and Steam launchers. **Search online** searches Wikimedia Commons for the text in the search box. **Find missing icons on update (all profiles)** checks local sources on startup and save by default for profiles with an executable and no icon. [Profile and icon setup](docs/profile-import.md#profile-icons)

Button layouts: Use **Editing layout** to edit M1–M3. Any control can switch layouts, including the physical M buttons, which can also be remapped as ordinary inputs. Physical layout changes update the preview even while another application has focus. Held controls briefly highlight yellow. **Device** reports the driver's last published layout and whether it belongs to the editing profile; it is not a service-health or activation acknowledgement.

Commands: Drag a command from the right sidebar onto a highlighted keypad button to assign it in the current layout. Dropping replaces that button’s assignment and saves immediately. Press Escape to cancel a drag. You can also click a keypad control, select a command, and choose **Assign to button**. Reuse commands across buttons and layouts. **New command…**, **Edit command…**, or a double-click opens the larger, resizable command dialog for keyboard/mouse/media inputs, key combinations, recorded macros, multiline text, layout switches, and joystick actions. Macros can run once, while held, toggle on/off, or a fixed number of times, with repeat delays. The sidebar retains screen-color and joystick-mode controls.

In a **Macro** command, choose **Add event…** to insert a key, key combination, media or special key, mouse click, double-click, or wheel movement. Select a step to insert after it, or leave the list unselected to append. For a custom hold, add **Press only**, **Add delay**, then **Release only** for the same key or button. **Save command** checks that every press has a matching release.

Drag a macro step to the insertion line to move it. Use **Shift** or **Ctrl** to select multiple steps, then drag any selected row to move them together in their original order. **Save command** applies the changes and **Cancel** discards them.

Click a delay value to edit it inline, or select the step and press **F2**. **Add delay** inserts a selected 100 ms value ready to type over. Enter a duration from 0 to 60000 ms and press **Enter** or click away to apply it. **Escape** cancels that edit. **Delete** removes selected steps. **Playback** shows the delay between repeats when the macro repeats. Choose **Fixed count** to set the number of plays.

To see which macros are running, open a **Macro** command, select **Choose color…** beside **LCD color while running**, then click **Apply color** and **Save command**. Every half second, the G13 backlight cycles through each distinct running macro color and the active layout color. With one macro color, each color lasts 250 ms. With two, each lasts about 167 ms. A toggle keeps its color in the cycle until you stop it. **Clear color** removes the indicator for that command when you save. Macros start with this setting off.

The command list shows a swatch beside each macro with a saved color. **Screen color…** shows the active editing layout’s swatch. In either picker, compare **Current** and **New** as you drag on the wheel, adjust brightness, or enter a hex or RGB value. Arrow keys change hue and saturation. **Reset** restores the starting color and **Esc** cancels.

Joystick detection in games: The driver connects **G13 Joystick** only when the active profile’s current layout uses analog axes or an assigned gamepad button. To disconnect it, choose **Mapped keys** and clear or remap any gamepad buttons in that layout. Check the stick press (G25), chords, and macros too. Other layouts and unused commands can keep their joystick settings.

Saving: Button assignments, layout color, and joystick changes save automatically. Click **Save command** to apply macro colors and other command edits. In **Edit command…**, **Button assignments** lists every button using the command across M1–M3 in the editing profile. Click **Remove** beside a button, then **Save command** to apply the changes. **Cancel** discards the draft, including pending removals. The command stays in the list even after its last assignment is removed. The keypad preview shows command names. Hold **Shift** to see the action chips instead. Labels shrink to 8 pt and clip inside the button. Hover for the full name. Space appears as **␣** and layout switches as **M1**, **M2**, or **M3**. Renaming a command updates every button that uses it. Configuration lives in `$XDG_CONFIG_HOME/g13` (normally `~/.config/g13`); named profiles have their own `profiles/<UUID>/` directories.

Reloading: Command saves also refresh binding files to notify the driver. On first GUI launch, existing profiles migrate automatically, with original bank backups and legacy macro files preserved. Install the matching GUI and driver together; older versions cannot read command references. See [migration and rollback](docs/profile-import.md#configuration-migration-and-rollback). See [the architecture guide](docs/architecture.md).

![Command dialog with text and playback settings](docs/CommandEditor.png)

The LCD in the keypad preview mirrors the physical screen in normal and theatre views. It follows the active profile, clock, macro pages, custom pipe text and half-second backlight cycle. If the driver stops reporting, the preview clears the text and uses the editing layout’s color.

Appearance: Use **Dark mode** in the profiles sidebar. Drag dividers to resize sidebars, use edge chevrons to hide/show them, or choose the expand icon for theatre view. Double-click the preview to reopen the editor.

![Dark-mode configuration tool with reusable commands](docs/ConfigTool-dark.png)

![Theatre view with both sidebars hidden](docs/ConfigTool-theatre.png)

These images use synthetic sample configuration. [Regenerate the screenshots](docs/screenshots/README.md) from current sources without accessing your device or settings.

### Profile, clock and active macros on the G13 LCD

When idle, the LCD shows the active profile name above the local time, weekday and date in two large rows. It follows the driver’s desktop locale for 12- or 24-hour time and omits AM/PM. For example, at 9:05 in the evening on a 12-hour system:

```text
       Default
09:05 Wed 12/30 2026
```

The weekday comes first in the date. A day-first system using a 24-hour clock shows `21:05 Wed 30/12 2026`. Profile names use the first 20 characters that fit on the LCD, without an ellipsis.

The physical LCD lists up to four running macro names at once in large text. The names stay visible through repeat delays and backlight changes, including for macros without a color. If more than four names are active, the display advances to the next page every two seconds. Names longer than 20 characters end with `...`.

When the last macro stops, the display returns to the profile and clock. A script can override that idle screen by sending text through the LCD pipe. Send a blank line to return to the clock.

### Using the Display (scripting)

You can write text to the display using a simple pipe command:

The driver creates a Named Pipe (FIFO) to receive text for the LCD.

Location: `$XDG_RUNTIME_DIR/g13-lcd` (normally `/run/user/$UID/g13-lcd`), or `/tmp/g13-lcd` when `XDG_RUNTIME_DIR` is unset.

```bash
# Run while the driver is connected and reading the pipe.
PIPE="${XDG_RUNTIME_DIR:-/tmp}/g13-lcd"

# Send simple text
printf 'Hello World!\n' > "$PIPE"

# Send multi-line text (CPU/RAM stats)
printf 'CPU: 50%%\nRAM: 4GB\n' > "$PIPE"
```

Pipe text uses the standard 5×7 font. The driver keeps reading the pipe while the macro list is visible. The optional monitor example is `g13-driver/src/scripts/g13_monitor.py` and requires Python with psutil. Writing to a FIFO waits until a reader is available.


### Release status and rollback

```bash
g13-release status --scope user
g13-release rollback --scope user --activate
```

See [Release deployment](docs/releases.md) for the system-wide equivalents.

## Notes

* Published previews target Fedora 44 and Fedora 45 x86_64. The [distribution support table](#distribution-support) lists additional environments validated with local container builds. Desktop/device validation and broader Debian/openSUSE coverage remain open; automated native tests use mocked hardware.

### Windows profile import

Import one Logitech Gaming Software XML export at a time into a separate named profile. Supported assignments include keys, held modifier chords, balanced key macros, US-keyboard text blocks, M1–M3 layout switches, and analog joystick actions. Existing root-level configuration remains available as **Default (existing bindings)**.

Mouse buttons, common media tasks, and Copy/Paste/Cut also import. The command list retains unassigned Windows commands and source metadata. Folder import, mouse-specific DPI/G-shift tasks, and Lua execution remain unimplemented. See [the import guide](docs/profile-import.md) for exact support and [the issue audit](docs/issue-audit.md) for remaining work.
