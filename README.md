# 家庭小管家 · Android

按 `~/Desktop/设计.pptx` 还原的家庭档案 App：暖米底 + 白卡片 + 陶土橙，四个一级 Tab（档案 / 提醒 / 成员 / 设置）与全部二级页。

纯系统 SDK 自绘（`android.view` + `Canvas`），无 AppCompat / Compose / 第三方依赖。

## 构建

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./gradlew assembleDebug --offline      # 调试包
./gradlew assembleRelease --offline    # 签名包（口令在 local.properties，已 gitignore）
adb install -r app/build/outputs/apk/release/app-release.apk
```

产物：`app/build/outputs/apk/release/app-release.apk`（包名 `com.home.assistant`，minSdk 26，版本 2.4.1）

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
| `ui/panel/MemberPages.java` | 成员 Tab：列表、详情、编辑、文件预览 |
| `ui/panel/SettingPages.java` | 设置 Tab：账号、安全、备份、隐私、关于 |
| `ui/view/Ui.java` | 设计令牌 + 组件工厂（文字 / 卡片 / 胶囊 / 头像 / 轻触） |
| `ui/view/RichText.java` | 富文本 ↔ 标记文本（`**` 粗 / `_` 斜 / `#` 放大） |
| `ui/view/IconView.java` | 24 网格自绘线性图标 |
| `ui/view/Motion.java` | 转场与按压动效 |
| `ui/view/{Toggle,Segment,Overlay}.java` | 开关、分段控件、弹层（toast / dialog / sheet / 复制） |
| `data/Data.java` | 模型与内存状态 |
| `data/Store.java` | 持久化（SharedPreferences 存 JSON） |

## 说明

- 图标、插图、照片均来自设计稿或代码绘制，无网络请求。
- 编辑（账单缴费状态、笔记、成员、提醒）在 `onPause` 落盘，重启后保留。
- `release.jks` 与 `local.properties` 不入库；换机重新 `keytool -genkeypair` 并在 `local.properties` 填 `release.*` 即可。
