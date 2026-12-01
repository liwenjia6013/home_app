#!/usr/bin/env bash
# 农历核心自检：编译 Lunar + LunarCheck，跑全年比对与逐日往返，差异数必须为 0
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17 2>/dev/null || true)}"
if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  echo "需要 JDK 17：先 source .toolchain/env.sh 或设置 JAVA_HOME"; exit 1
fi
OUT="$(mktemp -d "${TMPDIR:-/tmp}/lunarcheck.XXXXXX")"
trap 'rm -rf "$OUT"' EXIT
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$OUT" \
  "$ROOT/app/src/main/java/com/home/assistant/data/Lunar.java" \
  "$ROOT/scripts/LunarCheck.java"
cd "$ROOT"
"$JAVA_HOME/bin/java" -cp "$OUT" LunarCheck "$ROOT/scripts/lunar-reference.csv"
