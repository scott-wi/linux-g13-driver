#!/bin/bash
# Host entry point. Never installs packages or exposes host devices to containers.
set -euo pipefail
# Parse the complete runner before executing it so in-place agent edits during a
# run cannot change the remaining host commands. Source edits apply next run.
main() {
root=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
mapfile -t matrix_lines < "$root/tools/distro-tests/matrix.tsv"
usage() {
    cat <<'HELP'
Usage: bash tools/distro-tests/run.sh [--output NEW_DIRECTORY] [--timeout MINUTES] [TARGET ...]
       bash tools/distro-tests/run.sh --list
       bash tools/distro-tests/run.sh --matrix
--matrix selects every requested distro/generation from matrix.tsv.
--list prints the matrix, including entries needing VMs or preserved snapshots.
Additional experimental targets: debian-12 debian-13 opensuse-leap-16.0 opensuse-leap-16.1 opensuse-tumbleweed
Default: fedora-45. Requires an already installed, working rootless Podman.
Results: summary.tsv, run.meta, source.tar, and per-target logs/artifacts.
Exit: 0 all checks passed; 1 a check failed; 2 invalid arguments/prerequisites.
HELP
}
target_info() {
    local entry name family release generation backend image
    for entry in "${matrix_lines[@]}"; do
        IFS=$'\t' read -r name family release generation backend image <<< "$entry"
        if [[ $name == "$1" ]]; then printf '%s\t%s\n' "$backend" "$image"; return; fi
    done
    case "$1" in
        debian-12) printf 'container\tdocker.io/library/debian:12\n' ;;
        debian-13) printf 'container\tdocker.io/library/debian:13\n' ;;
        opensuse-leap-16.0) printf 'container\tregistry.opensuse.org/opensuse/leap:16.0\n' ;;
        opensuse-leap-16.1) printf 'container\tregistry.opensuse.org/opensuse/leap:16.1\n' ;;
        opensuse-tumbleweed) printf 'container\tregistry.opensuse.org/opensuse/tumbleweed:latest\n' ;;
        *) return 1 ;;
    esac
}
fail() { printf '%s\n' "$*" >&2; exit 2; }
output= minutes=30 targets=()
while (($#)); do
    case "$1" in
        --help|-h) usage; exit 0 ;;
        --list) printf '%s\n' "${matrix_lines[@]}"; exit 0 ;;
        --matrix)
            for entry in "${matrix_lines[@]}"; do
                IFS=$'\t' read -r name rest <<< "$entry"
                [[ $name == target ]] || targets+=("$name")
            done
            shift ;;
        --output|--timeout)
            (($# >= 2)) || fail "Missing value: $1"
            if [[ $1 == --output ]]; then output=$2; else minutes=$2; fi
            shift 2 ;;
        --*) fail "Unknown option: $1" ;;
        *) target_info "$1" >/dev/null || fail "Unknown target: $1"; targets+=("$1"); shift ;;
    esac
done
[[ $minutes =~ ^[1-9][0-9]*$ && ${#minutes} -le 4 ]] || fail 'Timeout must be 1–9999 minutes'
((${#targets[@]})) || targets=(fedora-45)
# Reject duplicates so artifacts cannot be silently overwritten.
declare -A seen=()
for target in "${targets[@]}"; do
    [[ ! ${seen[$target]:-} ]] || fail "Duplicate target: $target"
    seen[$target]=1
done
for tool in podman git tar timeout sha256sum; do command -v "$tool" >/dev/null || fail "Required host command missing: $tool"; done
if [[ -n $output ]]; then
    [[ ! -e $output && ! -L $output ]] || fail 'Output directory must not already exist'
    mkdir -p -- "$output"
else
    output=$(mktemp -d /tmp/g13-distro-results-XXXXXX)
fi
output=$(realpath -- "$output")
[[ $output != *:* && $output != *$'\t'* && $output != *$'\n'* ]] || fail 'Output path cannot contain colons, tabs, or newlines'
[[ $output != "$root" && $output != "$root/"* ]] || fail 'Output must be outside the source checkout'
printf 'Results: %s\n' "$output"
printf 'target\tstage\tstatus\texit_code\tlog\n' > "$output/summary.tsv"
row() { printf '%s\t%s\t%s\t%s\t%s\n' "$@" | tee -a "$output/summary.tsv"; }
container=
cleanup() { if [[ -n $container ]]; then timeout --foreground --kill-after=5 30 podman rm -f "$container" >> "$output/cleanup.log" 2>&1 || true; fi; }
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
if timeout --foreground --kill-after=30 60 podman info --format '{{.Host.Security.Rootless}}' > "$output/engine.log" 2>&1 &&
    [[ $(tail -n 1 "$output/engine.log") == true ]]; then
    row all engine passed 0 engine.log
else
    row all engine failed 1 engine.log
    printf 'Rootless Podman unavailable; inspect %s/engine.log\n' "$output" >&2
    exit 1
fi
# Include current tracked edits and nonignored new files, but no .git, build outputs,
# user configuration, or host home mount. Containers build their own synthetic git tree.
if ! (cd "$root" && git ls-files --cached --others --exclude-standard -z |
    while IFS= read -r -d '' path; do
        if [[ -e $path || -L $path ]]; then printf '%s\0' "$path"; fi
    done | tar --null --verbatim-files-from -T - -cf "$output/source.tar") > "$output/snapshot.log" 2>&1; then
    row all snapshot failed 1 snapshot.log
    exit 1
fi
{
    printf 'started_utc=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    printf 'source_head=%s\n' "$(git -C "$root" rev-parse HEAD)"
    printf 'source_sha256=%s\n' "$(sha256sum "$output/source.tar" | cut -d ' ' -f 1)"
    printf 'timeout_minutes=%s\n' "$minutes"
    printf 'coverage=container-build-tests-runtime-staged-deployment\n'
    printf 'vm=not-run\nhardware=not-run\n'
} > "$output/run.meta"
printf '%s\n' "${matrix_lines[@]}" > "$output/matrix.tsv"
failed=0
for target in "${targets[@]}"; do
    IFS=$'\t' read -r backend image < <(target_info "$target")
    mkdir "$output/$target"
    if [[ $backend != container ]]; then
        case "$backend" in
            vm-required) printf 'Actual %s guest required; no proxy distro counts as validation. See docs/distro-testing.md.\n' "$target" ;;
            snapshot-required) printf '%s needs a preserved package-complete previous environment; updating an old base image to current packages does not validate a previous snapshot.\n' "$target" ;;
        esac > "$output/$target/provision.log"
        row "$target" provision blocked 77 "$target/provision.log"
        failed=1
        continue
    fi
    printf '%s\n' "$image" > "$output/$target/image.txt"
    build_ok=false
    for stage in build runtime; do
        if [[ $stage == runtime && $build_ok == false ]]; then
            row "$target" "$stage" skipped 0 -
            continue
        fi
        container="g13-test-$$-$target-$stage"
        printf 'Running %s %s (%s)\n' "$target" "$stage" "$image"
        # Two mounts only; no host USB/uinput, display, service sockets, or home.
        # Script is read from the same immutable snapshot as the source being tested.
        if timeout --foreground --kill-after=30 "${minutes}m" podman run --rm --name "$container" \
            --pull=missing --security-opt=no-new-privileges \
            -v "$output/source.tar:/input/source.tar:ro,z" \
            -v "$output/$target:/output:Z" "$image" \
            bash -c 'set -eu; mkdir /workspace; tar -xf /input/source.tar -C /workspace; cd /workspace; exec bash tools/distro-tests/guest.sh "$@"' \
            bash "$target" "$stage" > "$output/$target/$stage.log" 2>&1; then
            row "$target" "$stage" passed 0 "$target/$stage.log"
            [[ $stage != build ]] || build_ok=true
        else
            code=$?
            row "$target" "$stage" failed "$code" "$target/$stage.log"
            failed=1
        fi
        cleanup
        container=
    done
done
printf 'Results: %s/summary.tsv\n' "$output"
exit "$failed"

}
main "$@"
