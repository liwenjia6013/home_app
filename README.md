# 家庭小管家 · Android

按 `~/Desktop/设计.pptx` 还原的家庭档案 App：暖米底 + 白卡片 + 陶土橙，四个一级 Tab（档案 / 提醒 / 成员 / 设置）与全部二级页。

纯系统 SDK 自绘（`android.view` + `Canvas`），无 AppCompat / Compose / 第三方依赖。

## 构建

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./gradlew assembleDebug --offline      # 调试包
./gradlew assembleRelease --offline    # 有签名配置时是签名包；没有则是未签名包
adb install -r app/build/outputs/apk/release/app-release.apk   # 只对签名包有效
```

产物：`app/build/outputs/apk/release/app-release.apk`（包名 `com.home.assistant`，minSdk 26，版本 2.5.0 → `versionCode 20500`）。签名配置来自 `local.properties` 的 `release.storeFile / release.storePassword / release.keyAlias / release.keyPassword`；**本机没有这些（也没有 `release.jks`）时，release 产物是 `app-release-unsigned.apk`，不是能 `adb install` 的签名包**——装机请用 `app/build/outputs/apk/debug/app-debug.apk`，要出可安装的 release 包先补签名配置。

版本号规则：`versionCode = major*10000 + minor*100 + patch`，在 `app/build.gradle.kts` 里由 `versionName` 直接推导。改 `versionName` 必须保持 `major.minor.patch` 三段式，否则 Gradle 配置阶段会直接报错（这也是「改了名字但 versionCode 没跟上，升级不生效」的防呆口）。

lint：`checkReleaseBuilds = true`（release 构建跑 lint）但 `abortOnError = false`（告警不阻断构建）。只关闭两条自绘相关、已在代码层面确认无害的检查：`ClickableViewAccessibility`（自绘控件统一在 `onTouchEvent` 里判定点击，没有可加的 `AccessibilityDelegate`）、`UseCompatLoadingForDrawables`（颜色与背景全部由 `Ui` 里的 `Paint` / `ShapeDrawable` 自建，不用 drawable 资源）。

## 冒烟

```bash
bash scripts/smoke.sh    # 装包 → 起 App → 逐页断言关键文案，全过才 exit 0
```

## 结构

| 文件 | 职责 |
|---|---|
| `ui/activity/HomeActivity.java` | 单 Activity，四个 Tab + 页面栈（push / pop / pushUp） |
| `ui/panel/Page.java` | 页面骨架：页头（返回 / 标题 / 右侧动作）+ 滚动正文 |
| `ui/panel/ArchivePages.java` | 档案 Tab：家庭档案 / 房产档案 / 证件详情 / 房产信息 |
| `ui/panel/NotePages.java` | 备忘：列表 / 详情 / 全屏编辑（富文本） |
| `ui/panel/ReminderPages.java` | 提醒 Tab：日历、账单、提醒编辑、提醒设置 |
| `ui/panel/MemberPages.java` | 成员 Tab：列表、详情（含真实档案入口）、编辑、移出 |
| `ui/panel/SettingPages.java` | 设置 Tab：账号、安全、云端备份、隐私（导出）、关于（协议 / 反馈） |
| `ui/view/Ui.java` | 设计令牌 + 组件工厂（文字 / 卡片 / 胶囊 / 头像 / 轻触） |
| `ui/view/RichText.java` | 富文本 ↔ 标记文本（`**` 粗 / `_` 斜 / `#` 放大） |
| `ui/view/IconView.java` | 24 网格自绘线性图标 |
| `ui/view/Motion.java` | 转场与按压动效 |
| `ui/view/{Toggle,Segment,Overlay}.java` | 开关、分段控件、弹层（toast / dialog / sheet / 复制） |
| `data/Data.java` | 模型与内存状态（房产 / 合同 / 证件 / 更新日志） |
| `data/Store.java` | 持久化：`filesDir/family.json` 单文档 + ZIP 导入导出 + 云端文件夹 |
| `data/FileBox.java` | 档案原文件：存入 `filesDir/docs/`、图片预览、另存为到用户选择的位置 |

## 数据与备份

存储是一个 JSON 文档，不引 Room / SQLite：档案数据量小，单文档才能「拷走即备份、打开即导入」。

- 位置：`filesDir/family.json`；原文件副本放 `filesDir/docs/<8位id>.<ext>`，档案记录里只存相对路径。
- 结构（字段名固定，新增字段只加不改）：

```json
{
  "schema": 2, "app": "home.assistant", "savedAt": 1795964595295, "savedAtText": "2026-11-29 23:03",
  "property": { "name": "", "room": "", "area": "", "layout": "", "deliver": "", "certNo": "", "address": "" },
  "contracts": [{ "id": "d1", "name": "商品房买卖合同.pdf", "note": "签署于 2019-03-15 · 36 页",
                  "date": "2019-03-15", "size": 0, "file": "", "remind": false }],
  "certs": [], "updates": [{ "who": "李晓", "what": "更新房产信息", "when": "11月29日 23:03", "at": 0 }],
  "notes": [], "members": [], "reminders": [], "bills": []
}
```

- 写入时机：改动即 `Store.save()`，退出（`onPause`）再落一次；先写 `.tmp` 再 rename，断电不会留半个文件。
- 旧版本（`shared_prefs/family_data.xml`）第一次启动自动迁移进 `family.json`，并把老键删掉。
- 读不出来时**不覆盖**：`family.json` 解析失败会改名 `family.json.bad` 留档，档案首页顶部提示「本机数据无法读取，可从云端备份恢复」并给「云端备份」入口；本次不会写空数据盖掉原文件，用户仍有恢复机会。
- 导出 / 导入：档案首页「数据与备份」。「导出备份」经系统选择器写一个 ZIP（`family.json` + `docs/*` 原文件）；「导入备份」是**合并**：档案按 `id`、提醒按「`id` + 标题」（两者都相同才算同一条）、笔记按标题、成员/账单按名字，同一条以后导入的为准，本机独有的内容保留。老备份里的提醒没有 `id` 时退回按标题认定。`schema` 比本机新则拒绝导入。残余风险：提醒的 `id` 与标题都相同（正常不会发生）时仍会覆盖。
- 云端同步：选一个云端 App 的同步目录（坚果云 / OneDrive / 阿里云盘都支持 SAF）作为「云端备份位置」，App 在该目录写 `family-backup.zip`；「立即备份到云端」覆盖它，目录权限持久化。换机「从云端恢复」是**整份替换**（快照语义）。
- 自动备份：卡片里的开关打开后，任何一次保存变动都会在后台把 ZIP 推上去，6 小时内最多一次（单线程、不占主线程）；失败原因写在那一行下面（「云端备份文件夹被删了」这类人话），重选目录即清空。
- 备份包校验：

```bash
python3 scripts/check_backup.py ~/Downloads/family-backup-*.zip
```

## 提醒通知

提醒到点在本机弹系统通知。**App 不联网、不跨设备推送**：旧文案「推送给全家人」已废弃，界面统一为「本机提醒」；提醒设置里的「提醒方式」只有「本机系统通知」一个开关，没有第三方推送渠道。

- 链路：`data/Notify.java` 建通知渠道 `reminders`（「家庭提醒」，重要性 DEFAULT）；用 `AlarmManager` 排期，到点由 `data/NotifyReceiver.java`（`exported="false"`，只接本 App 的 `PendingIntent`）收广播后发一条通知。
- 排期策略：全量只维护**最近一个闹钟**——每次把全部提醒的「下一次触发时刻」重算一遍，取最早的一条，先 `cancel` 旧闹钟再 `setAndAllowWhileIdle(RTC_WAKEUP)` 排新的；闹钟里带着「预定触发时刻」，到点后按这个时刻算出这一段窗口里所有到点的提醒，逐条投递，再统一重算下一条。
- 非精确闹钟：不申请 `SCHEDULE_EXACT_ALARM`，系统可以推迟几分钟（省电模式下更久）。家庭提醒不需要卡秒。
- 同一时刻多条：各自投递**一条独立通知**（通知 id = 7100 + 提醒 `id`，每条提醒固定一个，互不覆盖；同名不同条也不会互相顶掉），不会静默丢弃，也不会对同一条提醒的同一个触发时刻重复投递。
- 非精确推迟的边界：系统把闹钟整体推迟几分钟时，这期间到点的提醒会一起补上，不会因为「按现在重算」被越过。
- 长睡后的成批补发：设备进入 Doze/休眠数小时后闹钟才响时，这期间到点的提醒会在唤醒时**一次性补发**（每条一条通知）；这是有意取舍——提醒补出来比静默丢掉有用，家庭场景一个晚上通常只有两三条。
- 不补发：**手机重启 / 关机 / 强行停止**期间到点的提醒不会补发（系统闹钟随进程一起没了，不会触发补发窗口），下次打开 App 只按重复规则推进到下一次。进程只是被系统回收（后台清理）时，已排好的闹钟仍会到点触发，`fire` 会先读盘再补投。
- 重排时机：App 启动、`onPause` 保存之后、新增 / 修改提醒保存之后、通知触发之后。
- 触发时刻规则：不重复 / 每年 / 每月（「自定义」在编辑页固定是「每 1 年」，与每年同一套展开）；已过去的「不重复」提醒不再排期；月末日期钳到当月最后一天（每月 31 日的提醒在 2 月落在 28/29、4 月落在 30，日历打点与通知一致），2 月 29 日的生日在平年落在 2 月 28 日。
- 权限：Android 13+ 需要 `POST_NOTIFICATIONS` 运行时授权。拒绝不影响使用、提醒照常存库；设置页「提醒通知」一行、提醒页顶部横条都能重新开启（已拒绝过就跳系统通知设置页）。
- 已知取舍：手机重启后**不会自动重排**闹钟（不做开机广播），要等下次打开 App 时重新计算下一条；重启/关机/强行停止期间到点的提醒按上一条「不补发」处理。仅进程被系统回收不影响已排好的闹钟。

## 说明

- 图标、插图、照片均来自设计稿或代码绘制，无网络请求。
- 编辑（账单缴费状态、笔记、成员、提醒、房产信息、档案文件）改动即 `Store.save()` 落盘，重启后保留。
- 提醒的日期 / 时间用系统 `DatePickerDialog` / `TimePickerDialog` 选，`date`、`time`、`when`、`tail`（用户备注）分开存，重复规则与提醒范围一并保存；删提醒会同步回列表。
- 笔记可挂真附件：附件同样走系统选择器存进 `filesDir/docs/`，`notes[].attachFile` 存相对路径，随备份包一起走；详情页点附件直接看图片或 PDF 首页。
- 全局偏好（提前天数、提醒方式、按账单设置、指纹锁、档案可见范围、定位开关、头像路径）存在 `family.json` 的 `settings` 对象里，跟数据一起迁移。
- 指纹锁只调系统 `KeyguardManager`（不引 androidx.biometric）：设备设了锁屏密码/指纹就在打开 App 时验证，没设锁屏则直接进。设置页「退出登录」会清空本机 `family.json` 与 `docs/`，故带二次确认。
- 档案支持真上传：文件/相册经系统选择器取回，单份上限 20 MB，原文件复制进 App 私有目录。详情页预览：图片直接解码，PDF 用系统 `PdfRenderer` 渲染首页；其它格式只存不发。导出走系统「另存为」（`ACTION_CREATE_DOCUMENT`，任何版本都能用，由用户自己选位置），分享走系统分享面板。
- `release.jks` 与 `local.properties` 不入库；换机重新 `keytool -genkeypair` 并在 `local.properties` 填 `release.*` 即可。
