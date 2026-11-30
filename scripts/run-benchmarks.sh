#!/usr/bin/env bash
# Run the JMH benchmarks with the flags required by OffHeapBenchmark,
# VectorBenchmark, and MachineCodeBenchmark.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="$ROOT_DIR/target/benchmarks.jar"

if [[ -n "${JAVA_HOME:-}" ]]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
else
    JAVA_BIN="java"
fi

if [[ ! -f "$JAR" ]]; then
    echo "$JAR not found. Run ./mvnw package first." >&2
    exit 1
fi

JAVA_VERSION="$("$JAVA_BIN" -XshowSettings:properties -version 2>&1 \
    | awk -F'= ' '/java.specification.version/ {print $2}')"

if [[ "${JAVA_VERSION%%.*}" -lt 27 ]]; then
    echo "OpenJDK 27 or newer is required; found Java $JAVA_VERSION." >&2
    exit 1
fi

exec "$JAVA_BIN" \
    --add-modules jdk.incubator.vector \
    --enable-native-access=ALL-UNNAMED \
    --sun-misc-unsafe-memory-access=allow \
    -jar "$JAR" "$@"
