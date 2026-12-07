#!/bin/bash
# Internal container worker. Not a host installer.
set -Eeuo pipefail
trap 'printf "G13_TEST_FAILURE line=%s command=%s\n" "$LINENO" "$BASH_COMMAND" >&2' ERR
[[ -f /run/.containerenv || -f /.dockerenv ]] || { echo 'Run through run.sh in a disposable container' >&2; exit 2; }
[[ $PWD == /workspace && -d /output ]] || exit 2
target=${1:?} stage=${2:?}
[[ $stage == build || $stage == runtime ]] || exit 2
cat /etc/os-release > "/output/$stage-os-release.txt"
# Check identity before installing anything; a parent distro is not a replacement.
actual_id=$(. /etc/os-release; printf '%s' "$ID")
actual_version=$(. /etc/os-release; printf '%s' "${VERSION_ID:-rolling}")
case "$target" in
    ubuntu-*|fedora-*|debian-*)
        [[ $actual_id == "${target%-*}" && $actual_version == "${target##*-}" ]] || {
            echo "Wrong platform: requested $target, found $actual_id $actual_version" >&2; exit 1;
        } ;;
    arch) [[ $actual_id == arch ]] ;;
    opensuse-tumbleweed) [[ $actual_id == opensuse-tumbleweed ]] ;;
    opensuse-leap-*) [[ $actual_id == opensuse-leap && $actual_version == "${target##*-}" ]] ;;
    cachyos)
        # The official generic CachyOS image derives from Arch and may retain ID=arch.
        [[ $actual_id == arch || $actual_id == cachyos ]]
        grep -q '^\[cachyos\]$' /etc/pacman.conf
        pacman -Q cachyos-keyring ;;
esac
run_pacman() (
    # Some distro hooks consume pacman's root-relative target paths directly.
    # Do not make their result depend on the source checkout's working directory.
    cd /
    local transaction_log=/output/$stage-transactions.log
    LC_ALL=C pacman "$@" 2>&1 | tee -a "$transaction_log"
    # pacman may return zero even when required post-install scripts failed.
    if grep -Eq '^error: command failed to execute correctly|^refusing to run ' "$transaction_log"; then
        echo 'Package hooks failed; this environment is not ready for validation' >&2
        return 1
    fi
)
# Package names outside Fedora are experimental: failures are test results, not
# grounds to bypass missing dependency checks or claim distribution support.
case "$target" in
    fedora-*)
        common=(tar gzip findutils diffutils curl jq)
        if [[ $stage == build ]]; then
            dnf install -y "${common[@]}" git make cmake gcc-c++ pkgconf-pkg-config libusb1-devel gtk3-devel libappindicator-gtk3-devel maven 'java-devel >= 17'
        else
            dnf install -y "${common[@]}" 'java >= 17' libusb1 gtk3 libappindicator-gtk3
        fi ;;
    debian-12|debian-13|ubuntu-24.04|ubuntu-26.04|ubuntu-26.10)
        export DEBIAN_FRONTEND=noninteractive
        apt-get update
        common=(tar gzip findutils diffutils curl jq ca-certificates)
        build_java=openjdk-17-jdk runtime_java=openjdk-17-jre
        if [[ $target == debian-13 ]]; then build_java=default-jdk runtime_java=default-jre; fi
        if [[ $stage == build ]]; then
            apt-get install -y "${common[@]}" git build-essential cmake pkg-config libusb-1.0-0-dev libgtk-3-dev libappindicator3-dev maven "$build_java"
        else
            apt-get install -y "${common[@]}" "$runtime_java" libusb-1.0-0 libgtk-3-0 libappindicator3-1
        fi ;;
    arch|cachyos)
        if [[ $target == arch ]]; then
            # Minimal official images have no boot-time pacman key initialization.
            # Initialize only this container's keyring; signature checks stay enabled.
            pacman-key --init
            pacman-key --populate archlinux
        fi
        if [[ $target == cachyos ]]; then
            # This image's pacman refuses hooks when nested network namespaces
            # are denied by rootless Podman. Change only its disposable config;
            # keep the container rootless with no additional host capabilities.
            sed -i '/^\[options\]$/a DisableSandboxNetwork' /etc/pacman.conf
            cp /etc/pacman.conf "/output/$stage-pacman.conf"
            echo 'Container package setup: DisableSandboxNetwork (CachyOS hooks)'
        fi
        common=(tar gzip findutils diffutils curl jq)
        if [[ $stage == build ]]; then
            run_pacman -Syu --needed --noconfirm "${common[@]}" git base-devel cmake pkgconf libusb gtk3 libappindicator-gtk3 maven jdk17-openjdk
        else
            run_pacman -Syu --needed --noconfirm "${common[@]}" jre17-openjdk libusb gtk3 libappindicator-gtk3
            if [[ $target == cachyos ]]; then
                # --needed can skip an already installed package without changing
                # its dependency reason. Keep every runtime prerequisite when
                # recursively removing the upstream development metapackage.
                # The requested AppIndicator name can be a virtual dependency;
                # database operations require its installed concrete provider.
                indicator_package=$(pacman -Qqo /usr/lib/libappindicator3.so.1)
                run_pacman -D --asexplicit "${common[@]}" jre17-openjdk libusb gtk3 "$indicator_package"
                # Upstream's generic image starts from base-devel. Strip its build
                # toolchain after installing runtime packages, before verification.
                remove=()
                for package in base-devel gcc; do
                    if pacman -Q "$package" >/dev/null 2>&1; then remove+=("$package"); fi
                done
                if ((${#remove[@]})); then
                    # The generic image strips documentation but keeps package
                    # manifests. Its info-index removal hook needs those files.
                    # Restore only affected installed packages before removal;
                    # keep their dependency reason so recursive cleanup works.
                    removal_list=$(pacman -Rs --print-format '%n' "${remove[@]}")
                    repair=()
                    while IFS= read -r package; do
                        while IFS= read -r file; do
                            if [[ $file == /usr/share/info/* && $file != */ && ! -e $file ]]; then
                                repair+=("$package"); break
                            fi
                        done < <(pacman -Qlq "$package")
                    done <<< "$removal_list"
                    if ((${#repair[@]})); then run_pacman -S --asdeps --noconfirm "${repair[@]}"; fi
                    run_pacman -Rns --noconfirm "${remove[@]}"
                fi
            fi
        fi ;;
    opensuse-tumbleweed|opensuse-leap-16.0|opensuse-leap-16.1)
        # Swing/AWT needs an actual font, not only the fontconfig library.
        common=(tar gzip findutils diffutils curl jq dejavu-fonts)
        if [[ $target == opensuse-tumbleweed ]]; then
            # Align the rolling base image with its repository snapshot before
            # resolving development/runtime packages; never break dependencies.
            zypper --non-interactive dup --no-recommends
        fi
        if [[ $stage == build ]]; then
            zypper --non-interactive install "${common[@]}" git make cmake gcc-c++ pkgconf-pkg-config libusb-1_0-devel gtk3-devel libappindicator3-devel maven java-17-openjdk-devel
        else
            zypper --non-interactive install "${common[@]}" java-17-openjdk libusb-1_0-0 libgtk-3-0 libappindicator3-1
        fi ;;
    *) exit 2 ;;
esac
cat /etc/os-release > "/output/$stage-os-release.txt"
case "$target" in
    fedora-*) rpm -qa | sort > "/output/$stage-packages.txt" ;;
    ubuntu-*|debian-*) dpkg-query -W > "/output/$stage-packages.txt" ;;
    arch|cachyos) pacman -Q > "/output/$stage-packages.txt" ;;
    opensuse-*) rpm -qa | sort > "/output/$stage-packages.txt" ;;
esac
if [[ $stage == build ]]; then
    git init
    git add .
    git -c user.name='G13 container test' -c user.email='test@localhost' commit -qm 'Isolated source snapshot'
    java -version
    javac -version
    mvn -version
    make all
    make test
    release=$(readlink -f dist/latest)
    cp "$release.tar.gz" /output/release.tar.gz
    (cd /output && sha256sum release.tar.gz > release.tar.gz.sha256)
else
    # The clean runtime image must not accidentally supply build dependencies.
    for tool in cc c++ javac mvn cmake; do
        if command -v "$tool"; then echo "Unexpected build tool in runtime image: $tool" >&2; exit 1; fi
    done
    (cd /output && sha256sum -c release.tar.gz.sha256)
    mkdir /payload
    tar -xzf /output/release.tar.gz -C /payload --no-same-owner
    release=$(find /payload -mindepth 1 -maxdepth 1 -type d -name 'g13-*' -print -quit)
    [[ -n $release ]]
    source "$release/release-common.sh"
    verify_release "$release"
    source /workspace/install.sh
    java_works
    libraries=$(ldd "$release/libexec/linux-g13-driver")
    printf '%s\n' "$libraries"
    [[ $libraries != *'not found'* ]]
    # Staged deployment deliberately suppresses all service/device actions.
    export HOME=/tmp/test-home XDG_CONFIG_HOME=/tmp/test-config XDG_DATA_HOME=/tmp/test-data
    mkdir -p "$XDG_CONFIG_HOME/g13"
    printf 'preserve-me\n' > "$XDG_CONFIG_HOME/g13/sentinel"
    for scope in user system; do
        bash "$release/install.sh" install --scope "$scope" --destdir "/output/staged-$scope"
        bash "$release/install.sh" install --scope "$scope" --destdir "/output/staged-$scope"
        bash "$release/install.sh" status --scope "$scope" --destdir "/output/staged-$scope"
    done
    [[ $(cat "$XDG_CONFIG_HOME/g13/sentinel") == preserve-me ]]
    # Existing test_deploy.sh covers distinct-version upgrades, rollback, legacy
    # conflicts and failed installs. Those use synthetic payloads; this uses real bytes.
fi
