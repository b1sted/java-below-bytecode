#!/usr/bin/env bash
# Запуск JMH-бенчмарков с флагами, которые нужны OffHeapBenchmark,
# VectorBenchmark и MachineCodeBenchmark.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="$ROOT_DIR/target/benchmarks.jar"

if [[ -n "${JAVA_HOME:-}" ]]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
else
    JAVA_BIN="java"
fi

if [[ ! -f "$JAR" ]]; then
    echo "Не найден $JAR. Сначала выполните ./mvnw package." >&2
    exit 1
fi

JAVA_VERSION="$("$JAVA_BIN" -XshowSettings:properties -version 2>&1 \
    | awk -F'= ' '/java.specification.version/ {print $2}')"

if [[ "${JAVA_VERSION%%.*}" -lt 27 ]]; then
    echo "Нужен OpenJDK 27 или новее, найден Java $JAVA_VERSION." >&2
    exit 1
fi

exec "$JAVA_BIN" \
    --add-modules jdk.incubator.vector \
    --enable-native-access=ALL-UNNAMED \
    --sun-misc-unsafe-memory-access=allow \
    -jar "$JAR" "$@"
