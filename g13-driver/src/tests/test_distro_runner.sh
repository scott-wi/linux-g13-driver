#!/bin/bash
# Exercise host orchestration without pulling images or touching Podman state.
set -euo pipefail
root=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd)
base=$(mktemp -d)
trap 'rm -rf -- "$base"' EXIT
mkdir "$base/bin"
cat > "$base/bin/podman" <<'FAKE'
#!/bin/bash
set -euo pipefail
case "$1" in
    info)
        [[ ${FAIL_ENGINE:-0} != 1 ]] || exit 7
        if [[ -n ${MUTATE_RUNNER:-} ]]; then printf 'broken shell syntax )\n' > "$MUTATE_RUNNER"; fi
        echo true ;;
    rm) exit 0 ;;
    run)
        printf '%s\n' "$@" >> "$CALLS"
        output= name=
        while (($#)); do
            case "$1" in
                --name) name=$2; shift 2 ;;
                -v) [[ $2 != *:/output:Z ]] || output=${2%:/output:Z}; shift 2 ;;
                *) shift ;;
            esac
        done
        [[ -n $output && -n $name ]]
        if [[ $name == *-build ]]; then
            : > "$output/release.tar.gz"
            [[ ${FAIL_BUILD:-0} != 1 ]] || exit 23
            [[ ${TIMEOUT_BUILD:-0} != 1 ]] || exit 124
        else
            [[ ${FAIL_RUNTIME:-0} != 1 ]] || exit 24
        fi ;;
    *) exit 99 ;;
esac
FAKE
chmod +x "$base/bin/podman"
export PATH="$base/bin:$PATH" CALLS="$base/calls"
runner=$root/tools/distro-tests/run.sh
bash "$runner" --output "$base/pass" fedora-45 debian-12
[[ $(awk -F '\t' '$3 == "passed" {n++} END {print n}' "$base/pass/summary.tsv") == 5 ]]
[[ -s $base/pass/source.tar && -s $base/pass/run.meta ]]
bash "$runner" --output "$base/extra-distros" debian-13 opensuse-leap-16.0 opensuse-leap-16.1 opensuse-tumbleweed
[[ $(awk -F '\t' '$2 == "build" && $3 == "passed" {n++} END {print n}' "$base/extra-distros/summary.tsv") == 4 ]]
grep -q 'registry.opensuse.org/opensuse/leap:16.1' "$CALLS"
# No host devices, home, privileged containers, service sockets, or display mounts.
! grep -Eq -- '--privileged|--device|docker.sock|/dev/|/home/' "$CALLS"
if FAIL_BUILD=1 bash "$runner" --output "$base/build-failure" fedora-45; then exit 1; fi
awk -F '\t' '$2 == "build" && $3 == "failed" && $4 == 23 {found=1} END {exit !found}' "$base/build-failure/summary.tsv"
awk -F '\t' '$2 == "runtime" && $3 == "skipped" {found=1} END {exit !found}' "$base/build-failure/summary.tsv"
if TIMEOUT_BUILD=1 bash "$runner" --output "$base/timed-out" fedora-45; then exit 1; fi
awk -F '\t' '$2 == "build" && $3 == "failed" && $4 == 124 {found=1} END {exit !found}' "$base/timed-out/summary.tsv"
if FAIL_RUNTIME=1 bash "$runner" --output "$base/runtime-failure" fedora-45; then exit 1; fi
awk -F '\t' '$2 == "runtime" && $3 == "failed" && $4 == 24 {found=1} END {exit !found}' "$base/runtime-failure/summary.tsv"
if FAIL_ENGINE=1 bash "$runner" --output "$base/engine-failure" fedora-45; then exit 1; fi
awk -F '\t' '$2 == "engine" && $3 == "failed" {found=1} END {exit !found}' "$base/engine-failure/summary.tsv"
[[ ! -e $base/engine-failure/source.tar ]]
# Reusing a result directory would mix runs, so it must fail before engine calls.
if bash "$runner" --output "$base/pass" fedora-45; then exit 1; fi
if bash "$runner" --output "$base/invalid" invalid-target; then exit 1; fi
if bash "$runner" --output "$base/duplicate" fedora-45 fedora-45; then exit 1; fi
[[ ! -e $base/invalid && ! -e $base/duplicate ]]
# Missing real environments must remain visible and make the matrix fail.
if bash "$runner" --output "$base/blocked" popos-26.04 popos-24.04 arch-previous cachyos-previous; then exit 1; fi
[[ $(awk -F '\t' '$3 == "blocked" {n++} END {print n}' "$base/blocked/summary.tsv") == 4 ]]
[[ ! -e $base/blocked/popos-26.04/build.log ]]
# The named matrix includes every requested generation and never hides blockers.
if bash "$runner" --output "$base/matrix" --matrix; then exit 1; fi
[[ $(awk -F '\t' '$3 == "blocked" {n++} END {print n}' "$base/matrix/summary.tsv") == 4 ]]
[[ $(awk -F '\t' '$2 == "build" && $3 == "passed" {n++} END {print n}' "$base/matrix/summary.tsv") == 7 ]]
for version in 26.10 26.04 24.04; do [[ -f $base/matrix/ubuntu-$version/build.log ]]; done
! grep -q '^rhel-' "$base/matrix/summary.tsv"
# Agents may edit the runner while it runs. Its host commands must already be
# parsed, so a truncated/replaced source file cannot alter the active invocation.
fixture=$base/fixture
mkdir -p "$fixture/tools/distro-tests"
cp "$runner" "$fixture/tools/distro-tests/run.sh"
cp "$root/tools/distro-tests/matrix.tsv" "$fixture/tools/distro-tests/matrix.tsv"
git -C "$fixture" init -q
git -C "$fixture" add .
git -C "$fixture" -c user.name=Test -c user.email=test@localhost commit -qm fixture
MUTATE_RUNNER="$fixture/tools/distro-tests/run.sh" bash "$fixture/tools/distro-tests/run.sh" --output "$base/mutated" fedora-45
awk -F '\t' '$2 == "runtime" && $3 == "passed" {found=1} END {exit !found}' "$base/mutated/summary.tsv"
printf 'Distro runner orchestration tests passed\n'
