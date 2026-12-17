#!/bin/sh
set -eu
release_dir=$(CDPATH= cd -- "$(dirname -- "$(readlink -f -- "$0")")/.." && pwd)
PATH="$release_dir/bin:$PATH"
G13_RELEASE=${release_dir##*/}
export PATH G13_RELEASE
exec "$release_dir/libexec/linux-g13-driver" "$@"
