# Local distribution testing

`tools/distro-tests/run.sh` runs isolated build/test and clean-runtime checks in
rootless Podman containers. It is intended for a human or coding agent to run,
read failures, edit source, and repeat. It does not modify the host installation,
restart the host driver, or give containers the G13, uinput, desktop session,
service sockets, or home directory. Podman must already be installed and working;
the runner never installs host prerequisites or uses sudo.

From an isolated development worktree:

```bash
bash tools/distro-tests/run.sh --list
bash tools/distro-tests/run.sh fedora-45
bash tools/distro-tests/run.sh --output /tmp/g13-check-001 --timeout 30 --matrix
```

## Requested matrix

The checked-in [matrix](../tools/distro-tests/matrix.tsv) records the requested
coverage as of December 3, 2026. `--matrix` selects all entries, including missing
environments, so an incomplete matrix cannot return success. RHEL is excluded at
the user's request.

| Distribution | Current | Previous | Execution |
| --- | --- | --- | --- |
| Ubuntu | 26.10; 26.04 LTS | 26.04; 24.04 LTS | Separate matching containers |
| Fedora | 45 | 44 | Separate matching containers |
| Arch | Current rolling packages | Preserved previous environment | Current container; previous snapshot pending |
| Pop!_OS | 26.04 LTS | 24.04 LTS | Actual guests required; not substituted with Ubuntu |
| CachyOS | Current rolling packages | Preserved previous environment | Official generic x86-64 container; previous snapshot pending |

Additional explicit targets are `debian-12`, `debian-13`,
`opensuse-leap-16.0`, `opensuse-leap-16.1` and `opensuse-tumbleweed`.
They extend the requested matrix without pretending to supply the missing
Pop!_OS guests or preserved rolling snapshots. Leap checks verify the actual
image release before installing packages. Debian 13 uses its default JDK/JRE
(Java 21 in the recorded run), still compiling the GUI for Java 17.

Ubuntu includes both the latest two releases and the latest two LTS releases;
26.04 belongs to both groups, giving three distinct targets. Arch and CachyOS do
not have numbered major releases. Their previous target means a separately
preserved, package-complete environment, not an older ISO updated to today's
repositories. No previous snapshots are configured yet. A dated Arch repository
snapshot can provide one, but CachyOS also needs its own repository/package state.

The current CachyOS container exercises CachyOS repositories and userspace. It
shares the host kernel and does not validate CachyOS kernel optimizations, desktop
integration, or architecture-specific v3/v4 packages. Its upstream generic image
starts from Arch base-devel. The runtime worker removes its base-devel/GCC
toolchain after marking required runtime packages and concrete providers explicitly
installed, then enforces the same no-compiler
check as other runtime images. This image's package manager also refuses
post-install hooks when Podman denies nested network namespaces. Its disposable
`pacman.conf` enables `DisableSandboxNetwork` for package setup, without granting
extra Podman capabilities; the exact config is saved with the run. Hook errors
are fatal even if pacman exits zero. This container-specific setup is not a host
configuration change or a claim about normal desktop installs.

The CachyOS image also strips documentation while retaining package manifests.
Before recursive toolchain removal, the worker identifies packages in that
removal set with missing Info files and reinstalls those same packages as
dependencies. This restores files required by the vendor's Info removal hook;
it neither disables the hook nor suppresses its failure. Package transactions
run from `/` so root-relative hook targets do not depend on the source directory.
All hook errors remain fatal. Arch's minimal image gets an initialized/populated
container-local keyring before package setup, with signature verification intact.

`provision / blocked / 77` in `summary.tsv` means a required guest or historical
environment is missing. Its `provision.log` explains which. Blocked entries cause
exit status 1 and must remain pending until the actual environment is tested.
There are currently no configured local VMs; this harness does not provision them.

Release references: [Ubuntu releases](https://wiki.ubuntu.com/Releases),
[Fedora 45 announcement](https://fedoramagazine.org/announcing-fedora-linux-45/),
[Pop!_OS downloads and release notes](https://system76.com/download-pop/),
[Arch installation image cadence](https://archlinux.org/releng/releases/),
[CachyOS rolling model](https://wiki.cachyos.org/cachyos_basic/why_cachyos/), and
[official CachyOS images](https://github.com/CachyOS/docker).

An explicit output directory must be new and outside the source checkout. Each
invocation snapshots tracked files (including edits) and nonignored untracked
files. Ignored build outputs are excluded; ignored source files are excluded too.
Do not keep personal exports or secrets among nonignored files in the worktree.
The source snapshot is shared by every target in that invocation, so edits made
while a run is in progress take effect only on the next run. Containers initialize
a synthetic Git commit because release assembly requires Git metadata. `run.meta`
records the real source HEAD and snapshot checksum; the release's revision refers
to the synthetic commit, not a publishable upstream revision.

Targets outside Fedora are experimental package mappings, based on the existing
build dependency installer. Their presence is not a claim of support. Missing or
renamed packages should produce a failed test; this is useful evidence to update
the mappings and build configuration. The public preview downloader remains
Fedora-only. Container packages are installed solely in disposable images.

## Results an agent can consume

The command prints the results directory immediately and a TSV row after each
stage. Exit status is 0 for success, 1 for failed checks, and 2 for argument or
host-command errors. Timeouts are recorded as failed checks (normally code 124).
The timeout applies separately to each container stage, including image pulls and
package installation. Targets run sequentially and later targets continue after a
failure. A failed build skips its runtime check. Each new run uses new containers;
Podman's image cache is retained. Interrupted runs return 130/143, try to remove
the active container, and can leave a partial summary. Treat missing stage rows as
incomplete, never as passing.

Files include:

- `summary.tsv`: columns `target`, `stage`, `status`, `exit_code`, `log`.
  Log paths are relative to the results directory; `-` means no stage log.
- `engine.log`: rootless Podman prerequisite result.
- `matrix.tsv`: requested distro/version coverage at the start of the run.
- `snapshot.log`, `source.tar`, `run.meta`: source provenance and coverage limits.
- `<target>/image.txt`: selected image tag. Tags, especially rolling distro tags,
  and package repositories can change; results describe this run's environment.
- `<target>/build.log` and `runtime.log`: full stdout/stderr from each stage.
- `<target>/*-os-release.txt`: actual container platform before/after package setup.
- `<target>/*-packages.txt`: installed package versions after dependency setup.
- `<target>/*-transactions.log` and `*-pacman.conf`: rolling-distro package setup
  and the CachyOS container-specific package sandbox setting.
- `<target>/release.tar.gz` and checksum: real release bytes from that target.
- `<target>/staged-user/` and `staged-system/`: inspectable installed file trees.

Example agent loop:

```bash
bash tools/distro-tests/run.sh --output /tmp/g13-attempt-001 debian-12
# Read summary even if the runner returned nonzero:
cat /tmp/g13-attempt-001/summary.tsv
tail -n 100 /tmp/g13-attempt-001/debian-12/build.log
# Make a source fix in the isolated worktree, then use a NEW results directory.
bash tools/distro-tests/run.sh --output /tmp/g13-attempt-002 debian-12
```

An agent should fix the earliest failing prerequisite or check, rerun that target,
then run the complete chosen matrix before reporting success. Preserve failures
and logs; do not remove assertions, override platform checks, or substitute mock
results to obtain green output. Separate infrastructure failures (image pulls,
network outages, package repositories) from product defects. Follow AGENTS.md:
new dependencies require explicit approval, and changes stay in the isolated
worktree. The scripts expose results; they do not themselves invoke an agent or
run an unlimited repair loop.

## What a passing run establishes

The [2026-12-07 record](validation/2026-12-07-containers.md) documents twelve
passing build/test and clean-runtime target pairs, exact versions and source
snapshot provenance. It also states the checks that were not performed.

The build stage installs build prerequisites, runs `make all` and `make test`, and
exports a real release archive. The existing tests cover synthetic deployment
upgrades/rollback and conflicts, downloader behavior, Java storage/import/headless
Swing, and native actions with mocked USB/uinput. The additional runner test uses
a fake Podman to verify orchestration failure handling, not distro compatibility.

The runtime stage starts from a separate base container, installs only runtime
prerequisites, rejects compiler/Maven tools, verifies archive and payload checksums,
checks Java 17+ desktop/AWT linkage and the driver's native libraries, then installs
the real release twice into both user and system DESTDIR trees and checks status.
DESTDIR suppresses service/device actions. This tests real payload deployment;
upgrade/rollback coverage still uses the existing synthetic deployment fixtures.

This is **container validation**, not complete end-to-end support certification.
Desktop GUI rendering, tray integration, actual systemd user startup, reboot,
udev permission enforcement, distro kernels, and physical input/LCD/backlighting
need disposable desktop VMs and, for hardware, explicitly authorized USB
passthrough. VM provisioning and desktop/hardware probes are not implemented by
this runner. `run.meta` explicitly records VM and hardware checks as `not-run`.
Never treat these as passed because the container checks passed.

## Portability fixes discovered by this matrix

Ubuntu 26.10 and 26.04's default uutils `mv` refused replacement of a valid
release-directory symlink by a temporarily dangling relative link. The shared
installer helper uses Ubuntu's already-installed `gnumv` alternative when
available, retaining atomic rename instead of removing the active link first.
Other systems continue to use their normal `mv`. No utility is installed or
system-wide alternative changed by this selection.

The headless Java test compiler now explicitly uses UTF-8 so Java 17 builds work
in minimal containers with a C/ASCII locale. GUI builds select the JDK behind
`javac` when JAVA_HOME is unset, rather than allowing Maven to run on an unrelated
newer JRE that may not include the symbol files for `--release 17`. Explicit
JAVA_HOME selections are respected and must name a complete JDK. The deployment
and JDK-selection regression tests cover these paths, and deployment failures now
print their captured installer output from inside test functions.

Debian's AppIndicator development package may provide Ayatana rather than the
legacy pkg-config name/header. CMake now prefers `appindicator3-0.1`, then accepts
`ayatana-appindicator3-0.1` with its matching header. This uses the existing
AppIndicator dependency/provider rather than introducing another desktop stack.

The openSUSE container setup includes the explicitly approved `dejavu-fonts`
package: fontconfig alone did not provide a usable font for the headless Swing
checks in minimal Leap images. Tumbleweed first performs a normal distribution
upgrade in the disposable image so its rolling repository and base package set
agree, rather than forcing incompatible package versions.

The worker's package setup is separate from the public `make dependencies`
helper. Passing these builds does not verify that helper. Its APT branch still
requests OpenJDK 17 explicitly and is not yet suitable for Debian 13 repositories
that provide Java 21 instead. A proposed Java-17-or-newer provider fallback and
real helper invocation inside containers require the pending explicit dependency
approval. No public helper change or host package installation is included here.
