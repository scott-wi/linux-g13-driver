# Development notes

## Workspace and scope

- Develop in an isolated worktree based on the current `origin/main`; reuse an available worktree when its changes and ownership are accounted for. The main checkout at `/home/scott/src/linux-g13-driver` supports the user's installed driver; preserve it and its pending changes.
- Fetch and push only the `scott-wi/linux-g13-driver` origin repository; do not use upstream. The repository is public; do not commit personal profile exports.
- The user owns a G13. Building is authorized; installing, restarting the live service, or taking control of the device requires an explicit request for that action.
- Named profiles, icons, running-application matching, default/persistent selection, and single Logitech XML import are implemented. Folder import and further graphical UI changes remain planned. See [docs/profile-import.md](docs/profile-import.md).
- Read [docs/architecture.md](docs/architecture.md) for the current behavior and extension points.

## Build and verification

Run from the worktree root:

```sh
make all
make test
```

This builds the C++ driver and Java GUI and assembles a versioned release plus archive in `dist/`. Building does not install packages; `make dependencies` is explicit. Root targets delegate to `g13-driver/src/Makefile`. See [docs/releases.md](docs/releases.md) for deployment, migration, rollback, and DESTDIR staging.

C++ uses C++17, CMake, libusb, GTK3, and AppIndicator. The Swing GUI targets Java 17 and builds with Maven. Release tooling and deployment tests use Bash and standard GNU/Linux utilities; no additional language runtime is required. The all target skips Java tests. `make test` runs deployment and preview-download integration tests (the latter require curl/jq), Java importer/storage/headless Swing checks, and C++ profile/action tests with mocked USB and uinput in temporary directories; distinguish those checks from actual hardware validation.

Do not commit generated `build/`, `target/`, `.stage/`, or `dist/` artifacts. Release launchers resolve their own location. Launching the GUI still writes real user configuration unless `XDG_CONFIG_HOME` is isolated. Use DESTDIR for deployment checks; even `--activate` is suppressed in staged installs.

## Code conventions and contracts

- Add dependencies only when necessary AND explicitly approved by the user beforehand. Curl and jq are approved for preview installation/API handling; Fedora preview runtime packages are resolved through DNF, using `java >= 17` and `java-devel >= 17` capabilities instead of assuming `java-latest` or a fixed JDK name. Reuse existing dependencies and standard Linux utilities; convenience alone is not justification.

- Keep USB/input handling in `g13-driver/src/cpp`; keep Swing editing and persistence in `g13-config-tool/src/main/java/com/booker/g13`.
- Configuration is a shared C++/Java contract. Update both readers/writers when changing it and preserve existing users' bindings and macros.
- Internal G-key indices are zero-based, unlike the printed G1–G22 labels. Check `Constants.h` and `Key.java` before changing mappings.
- Profile transitions need explicit handling of held keys and running macros. Do not assume the current reload code safely resets them.
- Keep documentation clear about implemented behavior versus proposals. Running-process matching uses `/proc`; optional KDE foreground matching restricts it to the manually enabled reporter's active PID. Live compositor/session/hardware validation remains outstanding.
