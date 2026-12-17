#!/bin/sh
set -eu
release_dir=$(CDPATH= cd -- "$(dirname -- "$(readlink -f -- "$0")")/.." && pwd)
G13_RELEASE=${release_dir##*/}
export G13_RELEASE
if [ "${1:-}" = --journal ]; then
    shift
    if [ -S /run/systemd/journal/stdout ] && command -v systemd-cat >/dev/null 2>&1; then
        exec systemd-cat --identifier=g13-gui java -jar "$release_dir/share/java/Linux-G13-GUI.jar" "$@"
    fi
fi
exec java -jar "$release_dir/share/java/Linux-G13-GUI.jar" "$@"
