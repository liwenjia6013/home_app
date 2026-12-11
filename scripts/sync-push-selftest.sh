#!/usr/bin/env bash
# 云同步 push 结果处理的单机契约测试：全成功 / 200+errors[] / deleted 非 2xx / 退避表。
# 用法：bash scripts/sync-push-selftest.sh（纯 JDK，不需要 Android SDK / 模拟器）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${TMPDIR:-/tmp}/sync-push-selftest"
rm -rf "$OUT"
mkdir -p "$OUT"

JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17 2>/dev/null || true)}"
if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JAVAC="$JAVA_HOME/bin/javac"
  JAVA="$JAVA_HOME/bin/java"
else
  JAVAC=javac
  JAVA=java
fi

"$JAVAC" -encoding UTF-8 -d "$OUT" \
  "$ROOT/app/src/main/java/com/home/assistant/data/friend/FJson.java" \
  "$ROOT"/app/src/main/java/com/home/assistant/data/sync/*.java \
  "$ROOT/scripts/sync-push/SyncPushSelfTest.java"
"$JAVA" -cp "$OUT" SyncPushSelfTest
