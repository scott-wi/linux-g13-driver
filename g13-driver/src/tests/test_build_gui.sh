#!/bin/bash
# Verify Maven/JDK selection when distro java and javac point to different homes.
set -euo pipefail
root=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd)
base=$(mktemp -d)
trap 'rm -rf -- "$base"' EXIT
mkdir -p "$base/repo/g13-driver/src/scripts" "$base/repo/g13-config-tool" "$base/tools" "$base/jdk-a/bin" "$base/jdk-b/bin" "$base/jre/bin"
cp "$root/g13-driver/src/scripts/build-gui.sh" "$base/repo/g13-driver/src/scripts/"
for executable in "$base/jdk-a/bin/java" "$base/jdk-a/bin/javac" "$base/jdk-b/bin/java" "$base/jdk-b/bin/javac" "$base/jre/bin/java"; do
    printf '#!/bin/sh\nexit 0\n' > "$executable"
    chmod +x "$executable"
done
ln -s "$base/jdk-a/bin/javac" "$base/tools/javac"
ln -s "$base/jre/bin/java" "$base/tools/java"
cat > "$base/tools/mvn" <<'MAVEN'
#!/bin/bash
set -euo pipefail
[[ $JAVA_HOME == "$EXPECTED_JDK" && $PWD == "$EXPECTED_PROJECT" ]]
[[ $* == '-B -ntp package -DskipTests' ]]
printf 'Selected expected JDK\n'
MAVEN
chmod +x "$base/tools/mvn"
export PATH="$base/tools:$PATH" EXPECTED_PROJECT="$base/repo/g13-config-tool"
script=$base/repo/g13-driver/src/scripts/build-gui.sh
env -u JAVA_HOME EXPECTED_JDK="$base/jdk-a" bash "$script"
JAVA_HOME="$base/jdk-b" EXPECTED_JDK="$base/jdk-b" bash "$script"
if JAVA_HOME="$base/jre" bash "$script" > "$base/error" 2>&1; then
    echo 'Accepted a JRE as JAVA_HOME' >&2; exit 1
fi
grep -q 'complete JDK' "$base/error"
printf 'GUI build JDK selection tests passed\n'
