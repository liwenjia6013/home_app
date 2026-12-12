#!/usr/bin/env bash
# 真机/模拟器冒烟：装包 → 起 App → 逐页断言关键文案。
# 用法：bash scripts/smoke.sh   （需要一台已连上的设备/模拟器）
#
# 纪律：断言复用同一份 dump（只有界面变了才重抓），所以**任何直接改界面的动作之后必须 mark_dirty**——
# 点击/输入/滑动/返回/跳转用下面的 tap_*/fill_text/swipe 系列即可（都已内置置脏）。
# 新增裸 `$ADB shell input ...` 或 `am start` 时，必须紧跟一行 `mark_dirty`。
# 为什么：漏标一处，后续断言会拿旧树判 ok，失败被吞成通过（已实测复现，见 验证-smoke复用dump.md N2）。
# 另一条纪律：uiautomator 的 dump 只有**当前可见**的节点。断言首屏之外的元素（长页面下半部）
# 必须先 `input swipe` 再 `mark_dirty`，否则会一直 FAIL 或误以为没实现（实测：数据与备份页的「备份内容」）。
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
PKG=com.home.assistant
# 临时目录用 mktemp：并行跑两份脚本或多个任务时不互相覆盖，退出时清掉
TMPD="$(mktemp -d "${TMPDIR:-/tmp}/home_app_smoke.XXXXXX")"
XML="$TMPD/smoke.xml"
# 计时与 dump 次数：给「复用 dump」的收益留个可对比的数字
SECONDS=0
DUMPS=0
NEED_DUMP=1
TIME_PRINTED=0
report_time() {
  # 成功时在 ALL PASS 之前打印；失败提前 exit 时由 EXIT trap 补打，不重复
  if [ "$TIME_PRINTED" = 1 ]; then
    return 0
  fi
  TIME_PRINTED=1
  echo "总耗时 ${SECONDS} 秒 · uiautomator dump ${DUMPS} 次"
}
cleanup() {
  report_time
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
  # 全新安装/冷启动时首帧可能擦着 3 秒窗口，单手 dump 会拿到 null root 或不生成文件；
  # 这里重试最多 3 次，且每次先删旧文件，避免把上一轮的树当成这一轮的（假通过/假失败都来过）。
  local try
  for try in 1 2 3; do
    "$ADB" shell rm -f /sdcard/smoke.xml >/dev/null 2>&1 || true
    if "$ADB" shell uiautomator dump /sdcard/smoke.xml >/dev/null 2>&1; then
      if "$ADB" shell cat /sdcard/smoke.xml > "$XML" 2>/dev/null && [ -s "$XML" ]; then
        DUMPS=$((DUMPS + 1))
        NEED_DUMP=0
        return 0
      fi
    fi
    [ "$try" -lt 3 ] && sleep 2
  done
  echo "FAIL uiautomator dump 连续 3 次没拿到节点树"
  exit 1
}

# 一次 dump 服务一屏多条断言：只有「上一屏的树已经过时」时才重抓。
# 点击 / 输入 / 滑动 / 页面跳转后置脏，其余时间 expect 和 tap_* 都读同一份 XML。
mark_dirty() { NEED_DUMP=1; }
ensure_dump() { if [ "$NEED_DUMP" = 1 ]; then pull; fi; }

tap_text() {
  ensure_dump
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
  mark_dirty
}

fill_text() {
  "$ADB" shell input text "$1"
  sleep 1
  mark_dirty
}

# 按控件类型点第一个匹配项。输入框的 text 为空、hint 不进 dump，只能靠 class 定位。
tap_class() {
  ensure_dump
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
  mark_dirty
}

# 断言用轮询：3 秒内反复 dump 直到出现；超时才 FAIL。
# 起因：同一台设备上有并发 uiautomator 时（多个会话一起跑），单次 dump 偶尔返回不完整的树，
# 表现为「上一条断言 ok、下一条整页文案都抓不到」，不是 UI 或断言本身的问题。
expect() {
  local want="$1"
  local deadline=$(( $(date +%s) + 3 ))
  while :; do
    ensure_dump
    if grep -qF "$want" "$XML"; then
      echo "ok  $want"
      return 0
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then
      break
    fi
    # 缓存里没有：可能这份树是转场中抓的，允许在 3 秒窗口内重抓（同原来一样能容忍慢渲染）
    mark_dirty
    sleep 0.2
  done
  echo "FAIL 缺少「$want」（等了 3 秒仍未出现）"
  echo "  dump 里实际出现的文案（最多 20 条）："
  python3 - "$XML" <<'PYDIAG' || true
import sys
import xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print("    （dump 解析失败，文件可能是空的——多半是 uiautomator 被别的会话占了）")
    sys.exit(0)
vals = []
for n in root.iter('node'):
    t = (n.get('text') or '').strip()
    d = (n.get('content-desc') or '').strip()
    if t:
        vals.append(t)
    elif d:
        vals.append('[' + d + ']')
print("    " + " | ".join(vals[:20]) if vals else "    （这棵树里没有任何文案）")
PYDIAG
  echo "  dump 文件：$XML"
  exit 1
}

# 精确断言：某节点的 text 属性恰好等于「want」时命中（不是 grep 子串，能避开 content-desc 同名坑）。
# 例：页头「编辑」按钮的 text=编辑、content-desc=编辑笔记，用 expect_text 只认 text，不会被 content-desc 干扰。
expect_text() {
  local want="$1"
  local deadline=$(( $(date +%s) + 3 ))
  while :; do
    ensure_dump
    if python3 - "$want" "$XML" <<'PY'
import sys, xml.etree.ElementTree as ET
want = sys.argv[1]
root = ET.parse(sys.argv[2]).getroot()
for n in root.iter('node'):
    if (n.get('text') or '') == want:
        sys.exit(0)
sys.exit(1)
PY
    then
      echo "ok  text=$want"
      return 0
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then break; fi
    mark_dirty; sleep 0.2
  done
  echo "FAIL 缺少 text=\"$want\"（等了 3 秒仍未出现）"
  echo "  dump 文件：$XML"
  exit 1
}

# 精确反断言：text 属性恰好等于「want」的节点必须不存在（出现即 FAIL）。
expect_no_text() {
  local want="$1"
  local deadline=$(( $(date +%s) + 3 ))
  while :; do
    ensure_dump
    if python3 - "$want" "$XML" <<'PY'
import sys, xml.etree.ElementTree as ET
want = sys.argv[1]
root = ET.parse(sys.argv[2]).getroot()
for n in root.iter('node'):
    if (n.get('text') or '') == want:
        sys.exit(0)
sys.exit(1)
PY
    then
      :  # 仍存在，继续等
    else
      echo "ok  无 text=$want"
      return 0
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then break; fi
    mark_dirty; sleep 0.2
  done
  echo "FAIL 出现 text=\"$want\"（应已移除）"
  echo "  dump 文件：$XML"
  exit 1
}

# 按字段名点输入框：Ui.fieldRow 把字段名写进了输入框的 content-desc，
# 所以不再靠像素坐标（不同分辨率、不同字号下坐标全不一样）。
# 注意：Android 14 起 uiautomator 把 EditText 的 hint 当 text 返回（例如出生日期框
# text='2017-04-12'、身份证框 text='18 位身份证号'），所以不能再用「text 为空」当条件，
# 只用 content-desc 定位，并额外要求 class 是 EditText，避免点到同名的纯文字标签。
tap_field() {
  ensure_dump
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
  mark_dirty
}

echo "== 一级 Tab + 全新安装空状态（交付包不含演示数据）"
expect "家庭档案"
# 房产信息卡直接放在档案页首屏（原二级页取消），下面三张入口卡进合同/证件/备忘
expect "点开填写小区与户型"; expect "家庭住址"; expect "还没填写，点开补充"
expect "合同文件"; expect "还没有合同，点这里上传"
expect "证件资料"; expect "还没有证件，点这里上传"
expect "公司福利"; expect "福利卡号和密码，点一下复制"
expect "家庭备忘"; expect "还没有备忘，点这里写一条"
# 页头标题已定为「提醒」；本轮起账单/空态卡/家人生日卡都删，日历下方是「当日提醒」「未来提醒」
tap_text "提醒"; expect "回到今天"; expect "今天"; expect "未来提醒"; expect "＋ 新增提醒"
expect "这一天没有提醒"; expect "接下来 7 天没有提醒"
tap_text "成员"; expect "家庭成员"; expect "0 位成员"; expect "还没有添加家庭成员"
tap_text "设置"; expect "账号与安全"
# 设置页减两项：「缴费记录」「个人与系统」都删了，0 命中
if grep -qE "缴费记录|个人与系统" "$XML"; then
  echo "FAIL 设置页不该有「缴费记录」「个人与系统」"; exit 1
fi
echo "ok  设置页无「缴费记录」「个人与系统」"
# 同步设置：自动同步开关默认关（显「关闭」）、类别只剩 8 项（无昵称/设置）
tap_text "同步设置"; expect "自动同步"; expect "关闭"; expect "参与同步的类别"
expect "成员"; expect "备忘"; expect "账单"; expect "提醒"
# 类别 8 项首屏放不下：合同/证件/福利卡/房产在下方，按脚本纪律先滑动再断言
"$ADB" shell input swipe 540 2000 540 800 300 >/dev/null 2>&1
sleep 1
mark_dirty
expect "合同"; expect "证件"; expect "福利卡"
# 房产在更下方、首帧/滚动时序易抖：单独再滑一次并 mark_dirty，确保它在视口内再断言
"$ADB" shell input swipe 540 2000 540 800 300 >/dev/null 2>&1
sleep 1
mark_dirty
expect "房产"
if grep -qE "昵称|设置</node>" "$XML"; then
  : # 设置二字太泛，不做负向断言；昵称单独判
fi
if grep -q 'text="昵称"' "$XML"; then
  echo "FAIL 同步类别里不该再有「昵称」"; exit 1
fi
echo "ok  同步类别无「昵称」"
tap_text "返回"; expect "账号与安全"
# 设置页删隐私/关于/退出登录，底部显示版本号
if grep -qE "隐私与权限|关于家庭小管家|退出登录" "$XML"; then
  echo "FAIL 设置页不该有「隐私与权限/关于家庭小管家/退出登录」"; exit 1
fi
echo "ok  设置页无「隐私与权限/关于家庭小管家/退出登录」"
expect "数据与备份"; expect "最近更新"; expect "家庭小管家 v"

echo "== 二级页 + 返回"
tap_text "账号与安全"; expect "验证方式"; expect "关闭"; expect "锁屏验证"; expect "6 位密码"
tap_text "返回"; expect "数据与备份"
# 最近更新二级页：空态副行 + 空态文案，只读无清空
tap_text "最近更新"; expect "还没有改动记录"; expect "改档案、备忘、提醒后，这里会留一条"
tap_text "返回"; expect "数据与备份"
# 数据与备份页（本轮删掉了云端备份/从云端恢复两段，只剩导出导入 + 清空数据）
tap_text "数据与备份"; expect "导出备份"; expect "导入备份"
# 旧云端备份两段必须 0 命中（同时确认没有死链文案残留）
if grep -qE "云端备份位置|从云端恢复" "$XML"; then
  echo "FAIL 数据与备份页仍出现已删除的云端备份/从云端恢复"
  exit 1
fi
expect "清空数据"
tap_text "返回"; expect "最近更新"
tap_text "档案"
tap_text "提醒"
# 未来提醒切换：未来 7 天 / 全部（右上角铃铛「提醒设置」本轮已删除，改为卡内分段）
expect "未来 7 天"; expect "全部"
tap_text "全部"; expect "今天之后没有提醒"
tap_text "未来 7 天"; expect "接下来 7 天没有提醒"
tap_text "档案"
# 房产卡点整卡进 PropertyInfo 编辑页（无「房产信息」二级页）；合同/证件页各自进出
tap_text "点开填写小区与户型"; expect "小区名称"; expect "房号"; expect "户型"; expect "家庭住址"; expect "保存"
tap_text "返回"; expect "家庭档案"
tap_text "合同文件"; expect "还没有合同"; expect "还没有合同，点右上角上传"
tap_text "上传"; sleep 1
expect "添加档案 · 单份不超过 20 MB"; expect "从文件选择"; expect "从相册选择"
"$ADB" shell input keyevent KEYCODE_BACK; sleep 1
mark_dirty
expect "合同文件"
tap_text "返回"; expect "家庭档案"
tap_text "证件资料"; expect "还没有证件"; expect "还没有证件，点右上角上传"
tap_text "返回"; expect "家庭档案"
tap_text "公司福利"; expect "还没有福利卡"; expect "点右上「新增」录入公司发的福利卡"; expect "＋ 新增"
tap_text "返回"; expect "家庭档案"

echo "== 富文本工具栏"
tap_text "家庭备忘"; tap_text "新建"
expect "加粗"; expect "斜体"; expect "列表"; expect "标题"
tap_text "返回"; expect "家庭备忘"
# 0 条笔记时搜索框/分段/计数行全隐藏，只剩空态卡
expect "还没有笔记，新建第一条"
tap_text "返回"; expect "家庭档案"

echo "== 成员出生日期：改成点选选择器（不再手输，选不出非法组合）"
tap_text "成员"; tap_text "添加"
tap_text "成员姓名"; fill_text "Smoke"
# 旧用例「手输非法生日不崩溃」随输入框一起下线：现在只能点选，天然没有非法输入
tap_text "出生日期"; sleep 1
expect "确定"; expect "公历"; expect "农历"
tap_text "确定"                    # 默认今天，直接确定
tap_text "保存"
expect "家庭成员"
# 成员详情：关联证件卡（原「家庭档案」卡已删，未关联时显空态）
tap_text "Smoke"; expect "关联证件"; expect "还没有关联证件"; expect "在证件详情里可以关联家庭成员"
tap_text "返回"; expect "家庭成员"
if "$ADB" shell "run-as $PKG cat /data/data/$PKG/files/family.json" | grep -qF "生日提醒 · Smoke"; then
  echo "ok  生日提醒 · Smoke 已落库"
else
  echo "FAIL family.json 里没有「生日提醒 · Smoke」"; exit 1
fi
tap_text "提醒"
# 生日归进「当日提醒」：今天那格打点 + 当日卡出现生日行
expect "回到今天"; expect "今天"; expect "未来提醒"; expect "生日"; expect "岁生日"
# 生日取的是今天，所以今天那格必须打点（日历打点 = 账单 + 自定义提醒 + 生日自动项）
Y="$("$ADB" shell date +%Y | tr -d '\r')"
MM="$("$ADB" shell date +%m | tr -d '\r')"
DD0="$("$ADB" shell date +%d | tr -d '\r' | sed 's/^0//')"
YM="$Y年$((10#$MM))月"
expect "$YM"
expect "$DD0日 · 今天 · 有提醒"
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
expect "重复规则"; expect "提前提醒"; expect "保存提醒"
expect "不重复"; expect "每天"; expect "每周"; expect "自定义"
expect "不提前"; expect "提前 1 天"; expect "提前 3 天"; expect "提前 7 天"
# D 屏：空标题点吸底 CTA → 红框 + 红字 + toast，不离开页面、不崩溃
tap_text "保存提醒"; sleep 1
expect "提醒事项不能为空"
expect "保存提醒"
tap_class "EditText"; fill_text "SmokeReminder"
sleep 1   # 键盘动画期间 dump 偶尔抓不到吸底 CTA，等一下再点（曾偶发 FAIL）
tap_text "保存提醒"
sleep 1
expect "今天"; expect "SmokeReminder"
echo "== 账单：提醒页不再展示，但数据保留（seed 一条今天到期账单）"
DD="$("$ADB" shell date +%d | tr -d '\r' | sed 's/^0//')"
"$ADB" shell "run-as $PKG cat files/family.json" > "$TMPD/f.json"
python3 - "$TMPD/f.json" "$DD" <<'PYBILL'
import json, sys
d = json.load(open(sys.argv[1]))
bills = d.get("bills", [])
if not any(b.get("name") == "SmokeBill" for b in bills):
    bills.append({"name": "SmokeBill", "status": "出账中", "due": "每月 " + sys.argv[2] + " 日",
                  "day": int(sys.argv[2]), "method": "自动", "paid": False})
d["bills"] = bills
json.dump(d, open(sys.argv[1], "w"), ensure_ascii=False)
PYBILL
"$ADB" push "$TMPD/f.json" /data/local/tmp/f.json >/dev/null
"$ADB" shell am force-stop $PKG
"$ADB" shell "run-as $PKG sh -c 'cp /data/local/tmp/f.json files/family.json'"
"$ADB" shell am start -n com.home.assistant/.ui.activity.HomeActivity >/dev/null
sleep 3
mark_dirty
tap_text "提醒"
ensure_dump
if grep -qF "SmokeBill" "$XML"; then
  echo "FAIL 提醒页不该显示账单 SmokeBill"; exit 1
else
  echo "ok  提醒页不再显示账单"
fi
BILL_JSON="$("$ADB" shell "run-as $PKG cat files/family.json")"
if echo "$BILL_JSON" | grep -qF '"SmokeBill"'; then
  echo "ok  账单数据仍在 family.json"
else
  echo "FAIL 账单数据丢失"; exit 1
fi
tap_text "档案"

echo "== 本轮新增功能：预览 / 关联成员 / 水印 / 多附件（seed 数据）"
cat > "$TMPD/seed.json" <<'SEED_EOF'
{"schema":2,"app":"home.assistant","property":{},"contracts":[{"id":"c1","name":"合同一.pdf","note":"","date":"2026-12-06","size":0,"file":"docs/c1.pdf","members":[]}],"certs":[{"id":"p1","name":"证件一.jpg","note":"","date":"2026-12-06","size":0,"file":"docs/p1.jpg","members":["Smoke"]}],"notes":[{"title":"SmokeNote","body":"正文\n☐ 买牛奶\n☑ 买鸡蛋\n项目 | 数量\n牛奶 | 2\n———","author":"我","time":"12-06","attachments":[{"id":"a1","name":"附件一.jpg","note":"","date":"2026-12-06","size":0,"file":"docs/a1.jpg","members":[]}],"blocks":[{"type":"p","text":"正文"},{"type":"todo","items":[{"text":"买牛奶","done":false},{"text":"买鸡蛋","done":true}]},{"type":"table","rows":[["项目","数量"],["牛奶","2"]]},{"type":"divider"},{"type":"file","doc":{"id":"f1","name":"嵌入文件.pdf","note":"","date":"2026-12-06","size":0,"file":"docs/a1.jpg"}}]}],"members":[{"name":"Smoke"}],"reminders":[],"bills":[],"updates":[],"settings":{}}
SEED_EOF
"$ADB" push "$TMPD/seed.json" /data/local/tmp/seed.json >/dev/null
"$ADB" shell am force-stop $PKG
# seed 走 /data/local/tmp（scoped storage 下 app 读不到 /sdcard）；p1.jpg 用真实 1x1 PNG，水印页才读得到图
"$ADB" shell "run-as $PKG sh -c 'mkdir -p files/docs; cp /data/local/tmp/seed.json files/family.json; printf x > files/docs/c1.pdf; printf x > files/docs/a1.jpg; echo iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4//8/AAX+Av4N70a4AAAAAElFTkSuQmCC | base64 -d > files/docs/p1.jpg'"
"$ADB" shell am start -n com.home.assistant/.ui.activity.HomeActivity >/dev/null
sleep 3
mark_dirty
# 合同：点击行先进全屏预览页（不再是信息页），再「更多 → 信息详情」进只读信息页
tap_text "合同文件"; expect "PDF"; tap_text "合同一.pdf"
expect_text "合同一.pdf"; expect "更多"                    # 预览页：页头文件名 + 更多
tap_text "更多"; expect "信息详情"; expect "删除"           # 更多弹层（无原文件时可解析项自动隐藏）
tap_text "信息详情"; expect "档案信息"; expect "文件名称"     # 只读信息页
tap_text "返回"; expect_text "合同一.pdf"                  # 回预览页
tap_text "返回"; expect "合同文件"
tap_text "返回"; expect "家庭档案"
# 证件：点击宫格卡 → 预览页 → 更多 → 加水印导出（仍走现有 WatermarkPage）
tap_text "证件资料"; tap_text "证件一.jpg"
expect_text "证件一.jpg"; expect "更多"
tap_text "更多"; expect "信息详情"; expect "加水印导出"; expect "删除"
tap_text "加水印导出"; expect "水印文案"; expect "仅供 家庭档案 使用"; expect "保存到相册"
tap_text "返回"; expect_text "证件一.jpg"
tap_text "返回"; expect "证件资料"
tap_text "返回"; expect "家庭档案"
# 笔记详情：多附件列表（添加附件入口已删）
tap_text "家庭备忘"; expect "SmokeNote"
# 有笔记时搜索框 + 分段 + 计数行都出现（0 条时隐藏）
expect "搜索标题或内容"; expect "全部"; expect "有附件"; expect "1 条笔记"
# 笔记列表时间：种子没有 updatedAtMs → 回退老字段 time（12-06），不是「编辑于刚刚」
expect "12-06"
tap_text "SmokeNote"; expect "附件 · 1 份"
# 本轮「详情页编辑入口」：页头固定「编辑」文字按钮命中（text 精确，content-desc=编辑笔记 不算）；
# 底部「编辑笔记 / 删除」整行已移除——「编辑笔记」底栏按钮 text 必须为 0（页头那个是 content-desc 不是 text）。
# 「删除」不做 text 反向断言：附件行 SwipeRow 的「删除」是合法常驻，和旧底栏「删除」同 text，无法用 text 区分；
# 底栏整行移除已由「编辑笔记」0 命中覆盖（旧底栏两按钮同框，编辑笔记没了整行就没了）。
expect_text "编辑"
expect_no_text "编辑笔记"
# 块渲染：待办项文本、表格表头单元格都要渲染出来（分割线 0 高不可见，不判像素，交设备用例）
expect "买鸡蛋"; expect "数量"; expect "嵌入文件.pdf"
# 本轮「独立标题」：进编辑页，标题输入框预填当前标题（编辑页没有别的 SmokeNote 文案，text 精确命中即标题字段）
tap_text "编辑"
expect "编辑笔记"
expect_text "SmokeNote"
tap_text "返回"; expect "笔记详情"
tap_text "返回"; expect "家庭备忘"
tap_text "返回"; expect "家庭档案"

tap_text "档案"

report_time
echo "ALL PASS"
