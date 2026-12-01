#!/usr/bin/env bash
# 真机/模拟器冒烟：装包 → 起 App → 逐页断言关键文案。
# 用法：bash scripts/smoke.sh   （需要一台已连上的设备/模拟器）
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
PKG=com.home.assistant
# 临时目录用 mktemp：并行跑两份脚本或多个任务时不互相覆盖，退出时清掉
TMPD="$(mktemp -d "${TMPDIR:-/tmp}/home_app_smoke.XXXXXX")"
XML="$TMPD/smoke.xml"
cleanup() {
  rm -rf "$TMPD"
}
trap cleanup EXIT INT TERM

cd "$ROOT"
# 模拟器/真机休眠时 uiautomator dump 抓不到内容，首条断言会误失败；先唤醒并保持常亮再动包
"$ADB" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
"$ADB" shell wm dismiss-keyguard >/dev/null 2>&1 || true
"$ADB" shell svc power stayon true >/dev/null 2>&1 || true
# 已有 JAVA_HOME（例如 source 过 .toolchain/env.sh）就直接用，没有再问系统要。
# 本机没有系统级 JDK 时 java_home 会报「Unable to locate a Java Runtime」，兜住它别让构建噪音刷屏。
JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17 2>/dev/null || true)}" ./gradlew assembleDebug --offline -q
# 运行中的 App 直接卸载，在设备休眠/低内存时会撞 remove-task 竞态（logcat: Destroy timeout of
# remove-task → 进程被杀 → failed to attach），首条断言就误失败；先强停再卸，别让卸载和进程打架。
"$ADB" shell am force-stop "$PKG" >/dev/null 2>&1 || true
# 先卸载：调试包与 release 包签名不同，直接 -r 会 INSTALL_FAILED_UPDATE_INCOMPATIBLE。
"$ADB" uninstall "$PKG" >/dev/null 2>&1 || true
"$ADB" install "$APK" >/dev/null
# 设计稿 A/B 画的是「通知已开启态」首屏；不授权时 S7 白卡把月历和账单卡整体顶高，
# 账单卡头会滑到导航条下面（那不是本脚本要测的东西）。装完直接授权，Android 13 以下会失败，忽略。
"$ADB" shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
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
  xy="$(python3 - "$1" "$XML" <<'PY'
import sys, xml.etree.ElementTree as ET
label = sys.argv[1]
root = ET.parse(sys.argv[2]).getroot()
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

fill_text() {
  "$ADB" shell input text "$1"
  sleep 1
}

# 按控件类型点第一个匹配项。输入框的 text 为空、hint 不进 dump，只能靠 class 定位。
tap_class() {
  pull
  local xy
  xy="$(python3 - "$1" "$XML" <<'PY'
import sys, re, xml.etree.ElementTree as ET
cls = sys.argv[1]
root = ET.parse(sys.argv[2]).getroot()
for n in root.iter('node'):
    if (n.get('class') or '').endswith(cls):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds'))[:4])
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)"
  if [ -z "$xy" ]; then echo "FAIL 找不到类型为 $1 的控件"; exit 1; fi
  # shellcheck disable=SC2086
  "$ADB" shell input tap $xy
  sleep 1
}

expect() {
  pull
  if grep -qF "$1" "$XML"; then
    echo "ok  $1"
  else
    echo "FAIL 缺少「$1」"; exit 1
  fi
}

# 按字段名点输入框：Ui.fieldRow 把字段名写进了输入框的 content-desc，
# 所以不再靠像素坐标（不同分辨率、不同字号下坐标全不一样）。
# 注意：Android 14 起 uiautomator 把 EditText 的 hint 当 text 返回（例如出生日期框
# text='2017-04-12'、身份证框 text='18 位身份证号'），所以不能再用「text 为空」当条件，
# 只用 content-desc 定位，并额外要求 class 是 EditText，避免点到同名的纯文字标签。
tap_field() {
  pull
  local xy
  xy="$(python3 - "$1" "$XML" <<'PY'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
root = ET.parse(sys.argv[2]).getroot()
for n in root.iter('node'):
    if n.get('content-desc') == want and (n.get('class') or '').endswith('EditText'):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds'))[:4])
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)"
  if [ -z "$xy" ]; then echo "FAIL 找不到字段「$1」的输入框"; exit 1; fi
  # shellcheck disable=SC2086
  "$ADB" shell input tap $xy
  sleep 1
}

echo "== 一级 Tab + 全新安装空状态（交付包不含演示数据）"
expect "家庭档案"
expect "0 份合同 · 0 份证件 · 0 条备忘"
expect "还没有改动记录"
expect "还没填写，点「房产档案」补充"
# 页头标题已定为「提醒」（与底部 Tab 同名），用「回到今天」「即将到期」证明进了提醒页
tap_text "提醒"; expect "回到今天"; expect "即将到期"; expect "＋ 新增提醒"
expect "本月没有待缴账单"; expect "本周无提醒"
tap_text "成员"; expect "家庭成员"; expect "0 位成员"; expect "还没有添加家庭成员"
tap_text "设置"; expect "账号与安全"

echo "== 二级页 + 返回"
tap_text "账号与安全"; expect "指纹锁"
tap_text "返回"; expect "云端备份"
tap_text "档案"
tap_text "提醒"
# 铃铛 → 提醒设置（唯一入口）
tap_text "提醒设置"; expect "提前提醒"; expect "提醒方式"; expect "按账单单独设置"
tap_text "返回"; expect "回到今天"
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
tap_field "出生日期"                       # 出生日期输入框（空表单时没有预填值）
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
# 生日提醒由「家人生日」卡承接，不进「我的提醒」；没有自定义提醒时是 B 空态卡
expect "回到今天"; expect "本周无提醒"; expect "本周没有自定义提醒"
# 月历默认停在设备当前月份；生日（每年 $MM 月 20 日）当天打点（日历打点含生日自动项）
Y="$("$ADB" shell date +%Y | tr -d '\r')"
DD0="$("$ADB" shell date +%d | tr -d '\r' | sed 's/^0//')"
YM="$Y年$((10#$MM))月"
expect "$YM"
if [ "$DD0" = "20" ]; then BIRTH_CELL="20日 · 今天 · 有提醒"; else BIRTH_CELL="20日 · 有提醒"; fi
expect "$BIRTH_CELL"
# 翻月 → 回到今天：月标题跟着走，点「回到今天」回本月并选中今天
NEXT_YM="$(python3 -c "
y, m = $Y, $((10#$MM))
m += 1
if m > 12:
    m = 1
    y += 1
print(f'{y}年{m}月')
")"
tap_text "下一月"; expect "$NEXT_YM"
tap_text "回到今天"; expect "$YM"
tap_text "提醒"
echo "== 新增提醒编辑页（C/D 屏）"
tap_text "＋ 新增提醒"
expect "关联成员"; expect "提前提醒（只读）"; expect "保存提醒"
# D 屏：空标题点吸底 CTA → 红框 + 红字 + toast，不离开页面、不崩溃
tap_text "保存提醒"; sleep 1
expect "提醒事项不能为空"
expect "关联成员"
tap_class "EditText"; fill_text "SmokeReminder"
tap_text "保存提醒"
sleep 1
expect "我的提醒"; expect "SmokeReminder"
echo "== 新增账单"
# 演示数据清掉后账单没有任何新增入口，这里守住这条链路，顺便验证日期计算用的是真实时间。
# 通知未开启态（S7 白卡）下账单卡头会被顶到导航条下方，先上滑一下再点；已开启态无副作用。
"$ADB" shell input swipe 540 1700 540 1200 300
sleep 1
tap_text "新增账单"
expect "新增账单"
tap_class "EditText"
# adb shell input text 只支持 ASCII，中文会抛 NPE，所以这里用英文账单名。
fill_text "SmokeBill"
# 不动到期日，直接用它默认的「今天」——既避开日期对话框里数字与底层日历重名，
# 又正好守住 days() 的「今天到期」分支。
DD=$("$ADB" shell date +%d | tr -d '\r' | sed 's/^0//')
echo "  到期日取今天（每月 $DD 日）"
tap_text "保存"
# 回到顶部：账单落库后月历上今天那格要打点（日历打点 = 账单 + 自定义提醒 + 生日自动项）
"$ADB" shell input swipe 540 700 540 2000 300
sleep 1
expect "$DD日 · 今天 · 有提醒"
# B 态首屏只露账单卡头（S17）：三行在滚动区，先上滑再断言
"$ADB" shell input swipe 540 1700 540 900 300
sleep 1
expect "SmokeBill"
BILL_JSON="$("$ADB" shell "run-as $PKG cat /data/data/$PKG/files/family.json")"
if echo "$BILL_JSON" | grep -qF '"SmokeBill"'; then
  echo "ok  账单已落库"
else
  echo "FAIL family.json 里没有「SmokeBill」"; exit 1
fi
if echo "$BILL_JSON" | grep -qF "每月 $DD 日"; then
  echo "ok  账单到期日写入正确"
else
  echo "FAIL 账单到期日不是「每月 $DD 日」"; exit 1
fi
# 到期天数必须出现三种合法形态之一，不能出现负数溢出或空白
if "$ADB" shell uiautomator dump /sdcard/bill.xml >/dev/null 2>&1; then
  if "$ADB" shell cat /sdcard/bill.xml | grep -qE "(距到期 [0-9]+ 天|今天到期|已逾期 [0-9]+ 天)"; then
    echo "ok  账单到期天数计算正常"
  else
    echo "FAIL 账单未能算出到期天数"; exit 1
  fi
  if "$ADB" shell cat /sdcard/bill.xml | grep -qF "今天到期"; then
    echo "ok  今天到期的账单显示「今天到期」"
  else
    echo "FAIL 今天到期的账单没有显示「今天到期」"; exit 1
  fi
fi
tap_text "档案"

echo "ALL PASS"
