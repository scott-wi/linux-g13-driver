#!/bin/bash
# Integration tests use only Bash/standard utilities and temporary staging roots.
set -Eeuo pipefail
test_script=$(readlink -f -- "${BASH_SOURCE[0]}")
source_dir=$(CDPATH= cd -- "$(dirname -- "$test_script")/.." && pwd)
. "$source_dir/scripts/release-common.sh"

assert_eq() { [[ $1 == "$2" ]] || die "Expected '$2', got '$1'"; }
assert_contains() { grep -Fq -- "$2" "$1" || die "Missing '$2' in $1"; }
assert_not_contains() { ! grep -Fq -- "$2" "$1" || die "Unexpected '$2' in $1"; }
run_deploy() { bash "$release/install.sh" "$@" --destdir "$stage" > "$base/output" 2>&1; }
expect_failure() {
    if run_deploy "$@"; then die "Unexpected success: $*"; fi
}

make_release() {
    release=$base/$1
    input_debug=${2:-false}
    mkdir -p "$release"/{bin,libexec,share/java,share/systemd,share/udev}
    install -m 755 "$source_dir/scripts/deploy.sh" "$release/install.sh"
    install -m 644 "$source_dir/scripts/release-common.sh" "$release/release-common.sh"
    install -m 755 "$source_dir/scripts/launch-driver.sh" "$release/bin/linux-g13-driver"
    install -m 755 "$source_dir/scripts/launch-gui.sh" "$release/bin/g13-gui"
    install -m 755 "$source_dir/scripts/launch-release.sh" "$release/bin/g13-release"
    install -m 644 "$source_dir/systemd/g13.service" "$release/share/systemd/g13.service.in"
    install -m 644 "$source_dir/udev/99-g13.rules" "$release/share/udev/99-g13.rules"
    printf '#!/bin/sh\nprintf "%%s\\n" "$0" "$@"\ncommand -v g13-gui\n' > "$release/libexec/linux-g13-driver"
    chmod 755 "$release/libexec/linux-g13-driver"
    printf '%s\n' "$1" > "$release/share/java/Linux-G13-GUI.jar"
    printf 'test payload\n' > "$release/README.md"
    read_host
    printf 'format=3\nrelease=%s\nversion=test\nrevision=test\ndirty=true\nos_id=%s\nos_version=%s\narchitecture=%s\ninput_debug=%s\n' \
        "$1" "$host_os" "$host_version" "$host_arch" "$input_debug" > "$release/release.meta"
    chmod 644 "$release/release.meta" "$release/README.md" "$release/share/java/Linux-G13-GUI.jar"
    write_checksums "$release"
}

test_update_rollback() {
    run_deploy install
    run_deploy install
    [[ ! -e $root/previous ]]
    assert_contains "$stage$XDG_DATA_HOME/applications/linux-g13-driver.desktop" 'Exec="'"$XDG_DATA_HOME"'/linux-g13-driver/current/bin/g13-gui" --desktop'
    first=$release
    make_release g13-test-two
    run_deploy install
    run_deploy install
    assert_eq "$(readlink "$root/previous")" releases/g13-test-one
    rm -rf -- "$first" "$release"
    release=$root/current
    run_deploy rollback
    assert_eq "$(readlink "$root/current")" releases/g13-test-one
    assert_eq "$(readlink "$root/previous")" releases/g13-test-two
    assert_contains "$stage$XDG_DATA_HOME/applications/linux-g13-driver.desktop" 'Name=G13 Configuration'
    run_deploy status
    assert_contains "$base/output" g13-test-one
    "$root/current/bin/g13-release" status --destdir "$stage" > "$base/output"
    assert_contains "$base/output" g13-test-one
}

test_atomic_link_gnu_alternative() {
    # Simulate an mv that refuses dangling-source -> directory-link replacement.
    # The optional GNU alternative must retain atomic replacement on reinstall.
    real_mv=$(readlink -f -- "$(command -v gnumv || command -v mv)")
    rm -f -- "$base/tools/gnumv" "$base/tools/mv"
    printf '#!/bin/bash\nprintf used > %q\nexec %q "$@"\n' "$base/gnu-mv-used" "$real_mv" > "$base/tools/gnumv"
    printf '#!/bin/bash\nif [[ $1 == -Tf && -L $3 && -d $4 ]]; then exit 99; fi\nexec %q "$@"\n' "$real_mv" > "$base/tools/mv"
    chmod 755 "$base/tools/gnumv" "$base/tools/mv"
    run_deploy install
    run_deploy install
    [[ -f $base/gnu-mv-used ]]
    assert_eq "$(readlink "$root/current")" releases/g13-test-one
}

test_corruption_and_metadata() {
    run_deploy install
    make_release g13-test-two
    printf 'corrupt\n' > "$release/share/java/Linux-G13-GUI.jar"
    expect_failure install
    assert_contains "$base/output" 'checksum mismatch'
    assert_eq "$(readlink "$root/current")" releases/g13-test-one
    write_checksums "$release"
    # Valid checksums must not turn metadata into executable shell code.
    printf 'release=$(touch %s)\n' "$base/executed" >> "$release/release.meta"
    write_checksums "$release"
    expect_failure install
    [[ ! -e $base/executed ]]
    assert_eq "$(readlink "$root/current")" releases/g13-test-one
}

test_system_layout() {
    run_deploy install --scope system
    [[ -f $stage/usr/local/lib/linux-g13-driver/current/release.meta ]]
    assert_contains "$stage/etc/systemd/user/g13.service" 'ExecStart="/usr/local/lib/linux-g13-driver/current/bin/linux-g13-driver"'
    assert_eq "$(readlink "$stage/usr/local/bin/g13-gui")" /usr/local/lib/linux-g13-driver/current/bin/g13-gui
    [[ -f $stage/etc/udev/rules.d/99-g13.rules ]]
    desktop=$stage/usr/local/share/applications/linux-g13-driver.desktop
    assert_contains "$desktop" 'Exec="/usr/local/lib/linux-g13-driver/current/bin/g13-gui" --desktop'
    assert_contains "$desktop" 'Type=Application'
    assert_contains "$desktop" 'Icon=input-gaming'
    assert_contains "$desktop" 'Terminal=false'
    assert_contains "$desktop" 'Categories=Settings;HardwareSettings;'
    assert_eq "$(stat -c '%a' "$desktop")" 644
    [[ ! -e $base/runtime-command ]]
}

test_input_debug_flag() {
    expect_failure install --scope system --debug-input
    assert_contains "$base/output" 'not compiled with input tracing'
    make_release g13-test-debug true
    run_deploy install --scope system --debug-input
    assert_contains "$stage/etc/systemd/user/g13.service" 'Environment=G13_INPUT_DEBUG=1'
    run_deploy install --scope system
    assert_not_contains "$stage/etc/systemd/user/g13.service" 'G13_INPUT_DEBUG'
}

test_user_layout_and_launchers() {
    config=$stage$XDG_CONFIG_HOME/g13/bindings-0.properties
    mkdir -p "$(dirname "$config")"
    printf 'G0=p,k.17\n' > "$config"
    run_deploy install --activate
    assert_eq "$(cat "$config")" 'G0=p,k.17'
    [[ ! -e $stage/etc/udev && ! -e $base/runtime-command ]]
    assert_contains "$stage$XDG_CONFIG_HOME/systemd/user/g13.service" "$XDG_DATA_HOME/linux-g13-driver/current/bin"
    "$root/current/bin/linux-g13-driver" 'two words' > "$base/output"
    assert_contains "$base/output" 'two words'
    assert_contains "$base/output" "$root/releases/g13-test-one/bin/g13-gui"
    "$root/current/bin/g13-gui" 'two words' > "$base/output"
    assert_eq "$(cat "$base/output")" "$(printf '%s\n' -jar "$root/releases/g13-test-one/share/java/Linux-G13-GUI.jar" 'two words')"
}

test_legacy_migration() {
    binary=$stage$HOME/.local/bin/linux-g13-driver
    mkdir -p "$(dirname "$binary")"
    printf 'old driver\n' > "$binary"
    expect_failure install
    assert_eq "$(cat "$binary")" 'old driver'
    run_deploy install --replace-legacy
    [[ -L $binary ]]
    assert_eq "$(cat "$binary.g13-before-release")" 'old driver'
    # Do not overwrite the saved original during another conflict.
    rm "$binary"
    printf 'another driver\n' > "$binary"
    expect_failure install --replace-legacy
    assert_eq "$(cat "$binary.g13-before-release")" 'old driver'
}

test_desktop_migration_and_quoting() {
    desktop=$stage$XDG_DATA_HOME/applications/linux-g13-driver.desktop
    mkdir -p "$(dirname "$desktop")"
    printf 'custom menu entry\n' > "$desktop"
    expect_failure install
    assert_eq "$(cat "$desktop")" 'custom menu entry'
    [[ ! -e $root/current ]]
    run_deploy install --replace-legacy
    assert_eq "$(cat "$desktop.g13-before-release")" 'custom menu entry'
    run_deploy install
    assert_contains "$desktop" 'Name=G13 Configuration'
    # Check both Desktop Entry escaping layers, with no shell evaluation.
    stage=$base/quoted-stage
    export XDG_DATA_HOME="$HOME/quote\" dollar\$ tick\` slash\\ percent% data"
    root=$stage$XDG_DATA_HOME/linux-g13-driver
    run_deploy install
    desktop=$stage$XDG_DATA_HOME/applications/linux-g13-driver.desktop
    assert_contains "$desktop" 'quote\\" dollar\\$ tick\\` slash\\\\ percent%% data/linux-g13-driver/current/bin/g13-gui" --desktop'
    assert_not_contains "$desktop" "$stage"
    export XDG_DATA_HOME="$HOME/invalid=data"
    expect_failure install
    assert_contains "$base/output" 'cannot contain an equals sign'
}

test_platform_and_inventory() {
    sed -i 's/^architecture=.*/architecture=wrong-architecture/' "$release/release.meta"
    write_checksums "$release"
    expect_failure install
    [[ ! -e $root/current ]]
    run_deploy install --allow-platform-mismatch
    printf 'extra\n' > "$release/unexpected"
    expect_failure install --allow-platform-mismatch
    assert_contains "$base/output" 'extra files'
}

test_history_symlinks_and_permissions() {
    expect_failure rollback
    chmod 644 "$release/libexec/linux-g13-driver"
    expect_failure install
    assert_contains "$base/output" 'permission mismatch'
    rm "$release/libexec/linux-g13-driver"
    ln -s /bin/true "$release/libexec/linux-g13-driver"
    expect_failure install
    assert_contains "$base/output" symlink
}

test_hardware_and_staging_guards() {
    run_deploy hardware
    [[ -f $stage/etc/udev/rules.d/99-g13.rules && ! -e $root/current && ! -e $base/runtime-command ]]
    if bash "$release/install.sh" install --destdir / > "$base/output" 2>&1; then die 'Accepted / as DESTDIR'; fi
    if bash "$release/install.sh" install --destdir '/tmp/../' > "$base/output" 2>&1; then die 'Accepted traversal'; fi
    mkdir -p "$root/.deploy.lockdir"
    expect_failure install
    assert_contains "$base/output" 'Another deployment'
    [[ -d $root/.deploy.lockdir ]] # Never remove someone else's lock.
}

test_runtime_preflight() {
    # Live-layout writes are confined to the temporary HOME; all runtime commands
    # are stubs, and neither the real driver nor a real service manager is run.
    if ((EUID == 0)); then
        if bash "$release/install.sh" install > "$base/output" 2>&1; then die 'Accepted root user install'; fi
        assert_contains "$base/output" 'without sudo'
        return
    fi
    if bash "$release/install.sh" install > "$base/output" 2>&1; then die 'Accepted invalid Java'; fi
    assert_contains "$base/output" 'Java 17'
    printf '#!/bin/sh\necho '\''openjdk version "17.0.1"'\'' >&2\n' > "$base/tools/java"
    printf '#!/bin/sh\necho "libmissing.so => not found"\n' > "$base/tools/ldd"
    chmod 755 "$base/tools/ldd"
    if bash "$release/install.sh" install > "$base/output" 2>&1; then die 'Accepted missing native library'; fi
    assert_contains "$base/output" 'Native runtime dependencies unavailable'
    [[ ! -e $XDG_DATA_HOME/linux-g13-driver/current ]]
    printf '#!/bin/sh\necho "All libraries resolved"\n' > "$base/tools/ldd"
    bash "$release/install.sh" install > "$base/output" 2>&1
    [[ -f $XDG_DATA_HOME/linux-g13-driver/current/release.meta && ! -e $base/runtime-command ]]
}

test_reinstall_scope() {
    # Run the real helper against the staged installer. Keep its fixed /usr
    # migration paths and all service actions inside the fixture.
    repo=$base/checkout
    mkdir -p "$repo/g13-driver/src/scripts" "$repo/dist"
    cp "$source_dir/scripts/release-common.sh" "$repo/g13-driver/src/scripts/"
    ln -s "$release" "$repo/dist/latest"
    sed -e "s|^system_root=''|system_root=$stage|" -e 's/((EUID != 0))/true/' \
        -e 's|install --scope|install --destdir "$stage" --scope|' \
        "$source_dir/../../reinstall.sh" > "$repo/reinstall.sh"
    export log=$base/actions stage
    for utility in make sleep udevadm; do
        printf '#!/bin/sh\necho "%s $*" >> "$log"\n' "$utility" > "$base/tools/$utility"
    done
    cat > "$base/tools/systemctl" <<'EOF'
#!/bin/sh
echo "$*" >> "$log"
case "$*" in
    *FragmentPath*) echo "$unit" ;;
    *LoadState*) echo loaded ;;
    *MainPID*) echo 123 ;;
esac
EOF
    cat > "$base/tools/sudo" <<'EOF'
#!/bin/sh
echo "sudo $*" >> "$log"
if [ "$1" != -v ]; then "$@"; fi
EOF
    chmod 755 "$base/tools/"{make,sleep,udevadm,systemctl,sudo}
    export unit=$stage/etc/systemd/user/g13.service
    run_deploy install --scope system
    bash "$repo/reinstall.sh" > "$base/output"
    assert_contains "$log" '--scope system'
    assert_contains "$log" 'udevadm control'
    assert_contains "$log" '--user restart g13.service'

    # The user service shadows the system installation. Use a real user layout
    # under the temporary HOME and require no privileged tools.
    export unit=$XDG_CONFIG_HOME/systemd/user/g13.service
    run_deploy install
    mkdir -p "$(dirname "$unit")"
    cp "$stage$unit" "$unit"
    make_release g13-test-two
    ln -sfn "$release" "$repo/dist/latest"
    rm "$base/tools/sudo" "$base/tools/udevadm"
    > "$log"
    bash "$repo/reinstall.sh" > "$base/output"
    assert_contains "$base/output" 'Installation scope: user'
    assert_eq "$(readlink "$root/current")" releases/g13-test-two
    assert_eq "$(readlink "$stage/usr/local/lib/linux-g13-driver/current")" releases/g13-test-one
    assert_contains "$log" '--user restart g13.service'
    assert_not_contains "$log" 'disable --now'
    assert_contains "$base/output" "$HOME/.local/bin/g13-gui"

    printf 'custom override\n' > "$unit"
    if bash "$repo/reinstall.sh" > "$base/output" 2>&1; then die 'Unmanaged user unit was overwritten'; fi
    assert_contains "$base/output" 'Unmanaged user service'
}

tests=(test_reinstall_scope test_update_rollback test_atomic_link_gnu_alternative test_corruption_and_metadata test_system_layout test_input_debug_flag
    test_user_layout_and_launchers test_legacy_migration test_desktop_migration_and_quoting test_platform_and_inventory
    test_history_symlinks_and_permissions test_hardware_and_staging_guards test_runtime_preflight)
if (($# == 0)); then
    for test in "${tests[@]}"; do
        bash "$test_script" "$test"
        printf 'PASS %s\n' "$test"
    done
    printf '%s deployment tests passed (Python is absent from the test PATH).\n' "${#tests[@]}"
    exit 0
fi
[[ " ${tests[*]} " == *" $1 "* ]] || die 'Unknown test'
base=$(mktemp -d /tmp/g13-shell-test-XXXXXX)
trap 'rm -rf -- "$base"' EXIT
trap '[[ ! -f $base/output ]] || cat "$base/output" >&2' ERR
export HOME="$base/desktop user"
export XDG_DATA_HOME="$HOME/custom data" XDG_CONFIG_HOME="$HOME/custom config"
stage=$base/staged
root=$stage$XDG_DATA_HOME/linux-g13-driver
# Use a closed list of existing Linux utilities so accidental Python/runtime
# dependencies fail even on a developer machine where Python is installed.
mkdir -p "$base/tools"
for utility in bash cat chmod cmp cp dirname find grep head install ln mkdir mktemp mv readlink realpath rm rmdir sed sha256sum sort stat uname; do
    ln -s "$(command -v "$utility")" "$base/tools/$utility"
done
# Ubuntu ships GNU alternatives alongside its default uutils implementations.
if command -v gnumv >/dev/null 2>&1; then
    ln -s "$(command -v gnumv)" "$base/tools/gnumv"
fi
for utility in systemctl udevadm; do
    printf '#!/bin/sh\nprintf "called\\n" > "%s"\nexit 99\n' "$base/runtime-command" > "$base/tools/$utility"
    chmod 755 "$base/tools/$utility"
done
printf '#!/bin/sh\nprintf "%%s\\n" "$@"\n' > "$base/tools/java"
chmod 755 "$base/tools/java"
export PATH=$base/tools
make_release g13-test-one
"$1"
