# Building and deploying releases

The build produces a self-contained release directory and `.tar.gz` archive in
`dist/`. Each release contains the native driver, Java GUI, relocatable launchers,
service template, device rules, shell installer, plain-text metadata (`release.meta`),
and file checksums (`SHA256SUMS`). Metadata is parsed as data, never executed.
The directory name includes the app version, build distro/version, architecture,
and a content digest. `dist/latest` points to the most recently built release.

For downloadable Fedora previews and a copy/paste installer, see [Fedora preview installation](previews.md). The root `install.sh` downloads previews; the `install.sh` inside a release deploys that extracted payload.

## Build once

From the repository root (or `g13-driver/src`):

```sh
make dependencies    # Optional: explicitly install build dependencies with sudo
make all             # Build driver + GUI, assemble release, create archive
make test            # Deployment, downloader, GUI/import, and mocked native tests
```

Normal builds omit per-event input logging. For a diagnostic release, build with
`make all INPUT_DEBUG=1`, then install with
`sudo make install DEPLOY_FLAGS=--debug-input`. The shortcut
`./local-make.sh --debug-input` performs both steps. A release compiled without
input tracing rejects `--debug-input`.

Building never installs system packages or starts services. `make -j all` also
works: release assembly waits for both builds. Release assembly, installation, and
tests use Bash and standard GNU/Linux utilities (coreutils, find, grep, sed, tar/gzip).
Local build/deployment needs no Python or extra language runtime. The preview downloader and its tests also use curl/jq; see [Fedora previews](previews.md). Running the app still
needs Java 17+ and the native libraries linked by the driver (libusb, GTK3,
AppIndicator and C++ runtime). The existing optional Python LCD monitor example
is independent of the build and release workflow.
Use your distro's packages; native archives are specific to their build platform,
not universal Linux binaries. The installer checks distro/version and architecture
and, for live installs, checks Java and native shared libraries before deployment.
`--allow-platform-mismatch` is an explicit override, not a compatibility guarantee.

For repeatable local container checks across distribution families, see
[Local distribution testing](distro-testing.md). Desktop and hardware validation
remain separate.

## Install a release

After building, choose one scope:

```sh
make install-user                         # Deploy for the current desktop user
make install-user DEPLOY_FLAGS=--activate # Also enable/restart their service
sudo make install                         # Deploy for all users; no root user service
```

Install targets only consume `dist/latest`; they never rebuild or copy directly
from compiler output. Build first if it does not exist. To select another payload,
pass `RELEASE=/absolute/path/to/extracted-release`.

An end user can instead extract a matching release archive, enter its directory,
and run these commands **without the repository, make, CMake, or Maven**:

```sh
bash install.sh install --scope user --activate
# Or, for a system-wide installation:
sudo bash install.sh install --scope system
```

For system-wide installation, each desktop user activates the service separately:

```sh
systemctl --user daemon-reload
systemctl --user enable g13.service
systemctl --user restart g13.service
```

Add `~/.local/bin` to PATH for user commands if your desktop has not done so.
The service uses an absolute installed path, and the driver launcher puts its own
release's GUI on PATH, so tray launches use the matching GUI.

## Installed layout

| Item | System-wide | User-local |
| --- | --- | --- |
| Releases and current/previous links | `/usr/local/lib/linux-g13-driver/` | `$XDG_DATA_HOME/linux-g13-driver/` (default `~/.local/share/linux-g13-driver/`) |
| Command links | `/usr/local/bin/` | `~/.local/bin/` |
| Application menu | `/usr/local/share/applications/linux-g13-driver.desktop` | `$XDG_DATA_HOME/applications/linux-g13-driver.desktop` |
| User service | `/etc/systemd/user/g13.service` | `$XDG_CONFIG_HOME/systemd/user/g13.service` (default `~/.config/systemd/user/g13.service`) |
| Device rules | `/etc/udev/rules.d/99-g13.rules` | Same system rule, installed separately |
| Bindings/macros | Existing per-user configuration | Existing per-user configuration |

The installer uses the same local-administrator/XDG layout across distro
families (Fedora, Debian/Ubuntu, Arch, openSUSE); distro differences affect package
dependencies and binary compatibility, not arbitrary application folder names.
Debian/Ubuntu, Arch, and openSUSE fresh-install/upgrade validation remains open
in issues [#3](https://github.com/scott-wi/linux-g13-driver/issues/3),
[#4](https://github.com/scott-wi/linux-g13-driver/issues/4), and
[#5](https://github.com/scott-wi/linux-g13-driver/issues/5).
Both installation scopes add **G13 Configuration** to the KDE Plasma and GNOME
application menus, using a standard Desktop Entry in the Settings category and
the desktop theme's gaming-device icon. The entry opens the installed GUI through
`current`, so it follows upgrades and rollback without relying on the desktop's
PATH. User installs honor `XDG_DATA_HOME` (default `~/.local/share`). Staged
installs place the entry under DESTDIR without refreshing the live desktop.
Conflicting custom menu entries follow the same `--replace-legacy` backup rules
as command launchers and the service. An already open configuration window must
be closed and reopened to use an updated GUI.

These are standalone local releases, not distro-owned RPM/DEB packages. See the
[Filesystem Hierarchy Standard](https://www.debian.org/doc/packaging-manuals/fhs/fhs-3.0.html)
and [systemd unit search paths](https://github.com/systemd/systemd/blob/main/man/systemd.unit.xml).

## Crash diagnostics

Check the service status and journal around the time the tray or device stopped
responding. The journal records the release, USB device lifecycle, shutdown
reason, and any reported C++ exception. Repeated USB and virtual input failures
are summarized to keep other diagnostics visible.

```sh
systemctl --user status g13.service
journalctl --user -u g13.service --since "1 hour ago" --no-pager
```

The service journal also captures output, exit status, and terminating signals
from the GUI opened through the tray. For **G13 Configuration** opened through
the desktop menu, use `journalctl --user -t g13-gui --since "1 hour ago"` on
systems with a journal. A terminal launch writes diagnostics to that terminal.

If the journal reports a core dump and the system collects them, run
`coredumpctl list` and use the matching PID with `coredumpctl info`.
Review journal excerpts and crash data for private information before sharing.

## Device permissions and migration

A user installation does not invoke sudo. If device permissions are not already
configured, run this once from the extracted release:

```sh
sudo bash install.sh hardware
```

This installs the udev rule and reloads rules; reconnect the G13 if needed.
System installation writes the same rule; run `sudo udevadm control --reload-rules`
and reconnect the device when first setting it up. Existing permissions may
already be sufficient. No install command triggers or takes over the device itself.

For a legacy installation with conflicting command files or a custom `g13.service`,
the installer stops before switching releases. Review the conflict, then use
`--replace-legacy` (or `DEPLOY_FLAGS="--replace-legacy --activate"` for a user make
install). Conflicting files are retained with a `.g13-before-release` suffix.
Existing backups are never overwritten. A user-local service overrides a system
unit: when switching scopes, review/remove that old override and reload the user
service manager. Older files in `/usr/bin` or elsewhere are not automatically
removed. Bindings and macros are never copied, overwritten, or deleted by deployment.

## Updates and rollback

Install the next extracted release with the same command. Deployment verifies the
payload, copies it to a versioned directory, registers paths to `current`, and
atomically switches that link only after the payload is ready. The old release
remains under `releases/` and is recorded as `previous`. Reinstalling the same
release preserves rollback history. A directory lock rejects concurrent deployments
with a retry message. Normal exits remove the lock; after a forced kill, remove
`.deploy.lockdir` only after confirming no installer is still running.

```sh
g13-release status --scope user
g13-release rollback --scope user --activate
# System-wide equivalents:
sudo g13-release status --scope system
sudo g13-release rollback --scope system
```

Restart the user service after system-wide updates/rollback. Without `--activate`,
an existing driver process continues running its previous executable until it is
restarted. If activation fails, the newly selected release remains installed;
inspect `journalctl --user -u g13` or roll back. Registration and activation are not
a full filesystem transaction, and deployment does not perform hardware health checks.
Checksums detect accidental payload changes; they are not publisher signatures.
Old releases are retained; there is no automatic pruning or background update check.
The separate root-level [preview downloader](previews.md) downloads and deploys
published Fedora previews when invoked; the extracted release installer itself
works locally.

## Staging and cleanup

```sh
make install DESTDIR=/tmp/g13-system-image
make install-user DESTDIR=/tmp/g13-user-image DEPLOY_FLAGS=--activate
```

`DESTDIR` prepends a filesystem staging root. Installed links and service paths
still refer to their final locations, and all service/device commands are suppressed
(including `--activate`). It is useful for inspection and deployment tests, not a
claim that native package generation is implemented. An empty DESTDIR means a live
install; `/` is rejected as a staging root.

`make clean` removes compiler output but keeps release archives. `make stage` is a
compatibility alias for `make release`; the old `.stage` folder is no longer used.
