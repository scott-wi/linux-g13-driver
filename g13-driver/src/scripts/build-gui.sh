#!/bin/bash
# Maven must run on a JDK, not a newer distro-selected JRE without ct.sym.
set -euo pipefail
root=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd)
jdk_home=${JAVA_HOME:-}
if [[ -z $jdk_home ]]; then
    compiler=$(command -v javac) || { echo 'A Java 17+ JDK with javac is required' >&2; exit 1; }
    jdk_home=$(dirname -- "$(dirname -- "$(readlink -f -- "$compiler")")")
fi
[[ -x $jdk_home/bin/javac && -x $jdk_home/bin/java ]] || {
    echo "JAVA_HOME must select a complete JDK: $jdk_home" >&2; exit 1;
}
printf 'Building GUI with JDK: %s\n' "$jdk_home"
cd "$root/g13-config-tool"
JAVA_HOME=$jdk_home exec mvn -B -ntp package -DskipTests
