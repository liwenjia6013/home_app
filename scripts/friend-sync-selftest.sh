#!/usr/bin/env bash
# 好友同步 P1 的单机契约测试：纯 JDK 编译 + 运行，不需要 Android SDK / 模拟器 / 两台真机。
# 用法：bash scripts/friend-sync-selftest.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${TMPDIR:-/tmp}/friendsync-selftest"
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
  "$ROOT"/app/src/main/java/com/home/assistant/data/friend/*.java \
  "$ROOT/scripts/friendsync/FriendSyncSelfTest.java"
"$JAVA" -cp "$OUT" FriendSyncSelfTest
