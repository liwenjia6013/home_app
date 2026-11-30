#!/usr/bin/env bash
# 真机/模拟器冒烟：装包 → 起 App → 逐页断言关键文案。
# 用法：bash scripts/smoke.sh   （需要一台已连上的设备/模拟器）
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
PKG=com.home.assistant
XML=/tmp/home_app_smoke.xml

cd "$ROOT"
JAVA_HOME="$(/usr/libexec/java_home -v 17)" ./gradlew assembleDebug --offline -q
# 先卸载：调试包与 release 包签名不同，直接 -r 会 INSTALL_FAILED_UPDATE_INCOMPATIBLE。
"$ADB" uninstall "$PKG" >/dev/null 2>&1 || true
"$ADB" install "$APK" >/dev/null
"$ADB" shell am force-stop "$PKG"
"$ADB" shell am start -n "$PKG/.ui.activity.HomeActivity" >/dev/null
sleep 3

# 拉一份 UI 树到本地再解析。不要直接 grep 原始 XML：空 text 节点会先吃掉一整行，
# 挂在同一个节点上的 content-desc（例如「返回」）就再也匹配不到。
pull() {
  "$ADB" shell uiautomator dump /sdcard/smoke.xml >/dev/null 2>&1 || true
  "$ADB" shell cat /sdcard/smoke.xml > "$XML"
}

tap_text() {
  pull
  local xy
  xy="$(python3 - "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
label = sys.argv[1]
root = ET.parse('/tmp/home_app_smoke.xml').getroot()
for n in root.iter('node'):
    if n.get('text') == label or n.get('content-desc') == label:
        import re
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds'))[:4])
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)"
  if [ -z "$xy" ]; then echo "FAIL 找不到「$1」"; exit 1; fi
  # shellcheck disable=SC2086
  "$ADB" shell input tap $xy
  sleep 2
}

expect() {
  pull
  if grep -qF "$1" "$XML"; then
    echo "ok  $1"
  else
    echo "FAIL 缺少「$1」"; exit 1
  fi
}

echo "== 一级 Tab + 全新安装空状态（交付包不含演示数据）"
expect "家庭档案"
expect "0 份合同 · 0 份证件 · 0 条备忘"
expect "还没有改动记录"
expect "还没填写，点「房产档案」补充"
tap_text "提醒"; expect "家庭提醒"; expect "即将到期"; expect "＋ 新增提醒"
expect "本月没有待缴账单"
tap_text "成员"; expect "家庭成员"; expect "0 位成员"; expect "还没有添加家庭成员"
tap_text "设置"; expect "账号与安全"

echo "== 二级页 + 返回"
tap_text "账号与安全"; expect "指纹锁"
tap_text "返回"; expect "云端备份"
tap_text "档案"
tap_text "提醒"
# 铃铛 → 提醒设置（唯一入口）
tap_text "提醒设置"; expect "提前提醒"; expect "推送方式"; expect "按账单单独设置"
tap_text "返回"; expect "家庭提醒"
tap_text "档案"
tap_text "房产档案"; expect "还没有合同，点右上角上传"; expect "还没有证件资料，点右上角上传"
expect "还没有填写房产信息"
tap_text "返回"; expect "家庭档案"

echo "== 富文本工具栏"
tap_text "家庭备忘"; tap_text "新建"
expect "加粗"; expect "斜体"; expect "列表"; expect "标题"; expect "附件"
tap_text "返回"; expect "家庭备忘"
tap_text "返回"; expect "家庭档案"

echo "== 成员出生日期校验：非法输入不崩溃、不离开表单"
tap_text "成员"; tap_text "添加"
tap_text "成员姓名"; "$ADB" shell input text "Smoke"; sleep 1
"$ADB" shell input tap 650 735              # 出生日期输入框（空表单时没有预填值）
sleep 1
"$ADB" shell input keycombination 113 29   # 全选
"$ADB" shell input text "abcd"; sleep 1
tap_text "保存"; sleep 1
expect "添加成员"
expect "出生日期"
[ -n "$("$ADB" shell pidof "$PKG")" ] || { echo "FAIL 进程崩了"; exit 1; }
echo "ok  非法生日被拦，进程存活"

echo "== 合法生日自动生成生日提醒"
# 生日必须落在「当前月」，日历才会在当月打出这个点；月份取设备的系统时间，
# 而不是写死 6 月——日历已经改成跟随真实日期了。
MM="$("$ADB" shell date +%m | tr -d '\r')"
BIRTH="2010-$MM-20"
echo "  设备当前月份 $MM，生日取 $BIRTH"
tap_text "abcd"                    # 上一步输错后的当前值
"$ADB" shell input keycombination 113 29   # 全选
"$ADB" shell input text "$BIRTH"; sleep 1
tap_text "保存"
expect "家庭成员"
# 落库断言：提醒列表一屏放不下 7 条，Smoke 那条会被挤出可见区，所以查文件而不是看 UI。
if "$ADB" shell "run-as $PKG cat /data/data/$PKG/files/family.json" | grep -qF "生日提醒 · Smoke"; then
  echo "ok  生日提醒 · Smoke 已落库"
else
  echo "FAIL family.json 里没有「生日提醒 · Smoke」"; exit 1
fi
tap_text "提醒"
expect "生日提醒 · Smoke"
# 日历联动：生日（每年 $MM 月 20 日）当天要打点，点开能定位到这条提醒
if "$ADB" shell uiautomator dump /sdcard/smoke.xml >/dev/null 2>&1; then
  if "$ADB" shell cat /sdcard/smoke.xml | grep -qF "20日 · 有提醒"; then
    echo "ok  日历 20 日打点"
  else
    echo "FAIL 日历 20 日没有打点"; exit 1
  fi
fi
# 日历默认停在设备当前月份（设计稿的 2026 年 6 月已经不适用）
YM="$("$ADB" shell date +%Y | tr -d '\r')年$((10#$MM))月"
if "$ADB" shell cat /sdcard/smoke.xml | grep -qF "$YM"; then
  echo "ok  日历默认打开 $YM"
else
  echo "FAIL 日历没有停在 $YM"; exit 1
fi
tap_text "档案"

echo "ALL PASS"
