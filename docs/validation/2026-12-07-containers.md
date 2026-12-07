# Container validation, 2026-12-07

All twelve targets passed build/test and separate clean-runtime staged-deployment
checks (24 successful target stages). This is container evidence, not desktop,
systemd, legacy live migration or physical G13 verification.

| Target | Recorded OS version | Architecture | Reported Java / javac | Build/tests | Runtime/staging |
| --- | --- | --- | --- | --- | --- |
| ubuntu-26.10 | 26.10 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| ubuntu-26.04 | 26.04 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| ubuntu-24.04 | 24.04 | x86_64 | 21.0.13.1 / 17.0.21.1 | passed | passed |
| fedora-45 | 45 | x86_64 | 25.0.5.1 / 25.0.5.1 | passed | passed |
| fedora-44 | 44 | x86_64 | 25.0.5.1 / 25.0.5.1 | passed | passed |
| debian-13 | 13 | x86_64 | 21.0.13.1 / 21.0.13.1 | passed | passed |
| debian-12 | 12 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| arch | 20261129.0.632636 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| cachyos | 20261129.0.632636 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| opensuse-leap-16.1 | 16.1 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| opensuse-leap-16.0 | 16.0 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |
| opensuse-tumbleweed | 20261205 | x86_64 | 17.0.21.1 / 17.0.21.1 | passed | passed |

## Reproduction and provenance

```sh
bash tools/distro-tests/run.sh --output /tmp/g13-final-distro-matrix \
  ubuntu-26.10 ubuntu-26.04 ubuntu-24.04 fedora-45 fedora-44 \
  debian-13 debian-12 arch cachyos opensuse-leap-16.1 \
  opensuse-leap-16.0 opensuse-tumbleweed
```

Use a new output directory for another run. Started UTC: `2026-12-07T07:16:29Z`.
The immutable source snapshot was captured from base `e2fccdb08b0c4d0d67a2b2d91b9fb7705ab3cb30`
with the portability/worker fixes in this PR. Its SHA-256 is
`0724d3c3061add01f93e62e89bcd108d1a2cddb831327810fcdd33840cbee6aa`.
The later merge of mouse PR #44 was not part of this container snapshot; the
updated PR branch separately passed `make all` and `make test` on Fedora 45.
The additional Tumbleweed identity predicate was checked against the real image,
and shell syntax/runner orchestration checks passed.

`/tmp/g13-final-distro-matrix` retains summary.tsv, run.meta, source.tar, full
build/runtime logs, exact package inventories, OS metadata, selected image tags,
release archives/checksums and repeated staged user/system installation trees.
The records describe this run's repositories and images; tags and rolling
repositories can change. Full logs/artifacts are local, not bundled in this repo.

## Coverage and remaining gaps

Each build ran `make all` and `make test` with explicit package setup. Native
checks mock USB/uinput; Swing checks are headless. Each runtime stage rejected
compiler/Maven tools, verified the actual release payload, checked Java/native
linkage, and installed it twice into both user and system DESTDIR trees while
preserving a configuration sentinel. Service/device actions were suppressed.

The public `make dependencies` helper was not invoked by these checks. Its APT
Java-provider fix and real container invocation await explicit approval. Debian
13's worker used its default Java 21 provider, not the unchanged helper's fixed
OpenJDK 17 package request. openSUSE fonts were explicitly approved for these
disposable containers only. The AppIndicator provider fallback uses the existing
dependency; signature checks and vendor package-hook errors stayed enabled.

Issues #2–#5 remain open for their complete helper/legacy/desktop/systemd/device
matrix. Pop!_OS guests and previous Arch/CachyOS package-complete snapshots are
also unavailable; current Ubuntu/rolling containers do not replace them. See
[distro testing](../distro-testing.md) for runner and portability details.
