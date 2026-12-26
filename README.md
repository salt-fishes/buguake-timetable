<div align="center">

<img src="website/assets/img/icon-192.png" width="120" alt="不挂科课表图标" />

# 不挂科课表

**教务网页一键导入 · 宿舍蓝牙开门 · 校园生活工具箱**

一个免费开源的 Android 课表应用：选学校 → 登教务 → 一键导入，回宿舍蓝牙一碰开门。

[![Release](https://img.shields.io/github/v/release/salt-fishes/buguake-timetable?style=flat-square&label=release&color=333464)](https://github.com/salt-fishes/buguake-timetable/releases/latest)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
[![License](https://img.shields.io/badge/License-MIT-FFD666?style=flat-square)](LICENSE)
[![Website](https://img.shields.io/badge/%E5%AE%98%E7%BD%91-schedule.saltfish.top-333464?style=flat-square&logo=cloudflare&logoColor=white)](https://schedule.saltfish.top)

[功能一览](#-功能一览) · [下载安装](#-下载安装) · [最近更新](#-最近更新) · [项目结构](#-技术栈与项目结构) · [构建与发版](#-构建与发版) · [参与贡献](#-参与贡献) · [隐私与权限](#-隐私与权限)

</div>

> 当前版本 **v1.7**｜支持 Android 8.0 及以上｜JDK 21 + Android SDK 37 构建

> v1.7 亮点：动效升级：底栏胶囊、周数滑杆与课程块统一接入贴纸交互物理——拖动速度驱动形变、松手保持按压力直到落位、方向性按压与回弹、越界橡皮筋阻尼，课程块硬投影随手指“捏起”跟手；新增「纸面受力」开关（默认关闭）：开启后倾斜手机，课表页贴纸的硬投影随重力方向一致微动，退出课表页自动停止传感器监听；贴纸设计系统全量应用：卡片、分区卡、按钮、输入框、底部弹层、确认框与页头统一组件化，桌面小组件（白纸面 + 墨线描边 + 16dp 圆角）与「关于」页同步换新；重做「我的 → 导入源仓库」：当前数据源与本地缓存状态一目了然，支持手动刷新索引、勾选切换仓库、添加 / 删除自定义仓库（格式错误与重复仓库即时提示）；导入源下载顺序调整为 jsDelivr → 本站镜像 → GitHub raw，并对比各镜像索引版本，避免被滞后的 CDN 卡在旧数据；应用内检查更新升级：改读官网自有更新源（按 versionCode 比较），发现新版本后可在应用内下载 APK、校验 SHA-256 并调起系统安装器，不再依赖 GitHub；宿舍开门新增「注册云莓账号」「找回密码」：手机号 + 短信验证码直连云莓完成，无需跳转其他客户端；「关于」页重做为原生贴纸页：应用图标与版本徽章、核心功能速览、检查更新卡与开源 / 官网入口，支持应用内更新流程；全屏覆盖页（课表管理 / 作息 / 提醒 / 对比 / 教务导入等）打开时自动隐藏底栏；主页面常驻组合，返回后保留滚动位置；多级页面统一逐级返回：系统返回键、边缘右滑与页内返回走同一路径，不再从二级页直接退出整个功能；不可逆操作统一贴纸二次确认：删除课程 / 课表、清空当前课表、清除背景图片、清空日历 / 考试缓存、删除自定义仓库等；今日页课程卡片支持点击查看详情 / 编辑，空课表显示引导卡；课程新增 / 编辑弹层固定标题与底部操作栏，周次随总周数、节次随一日节数，起止自动联动且至少选 1 周；作息时间校验单节结束晚于开始并高亮当前预设；洗衣房、考试设置、课表对比、注册 / 找回密码等表单补齐校验与贴纸风布局；输入页适配键盘避让；适配 Android 16（API 37）：compileSdk / targetSdk 升至 37，全面适配强制 edge-to-edge（透明系统栏 + 内容避让）与统一导航条规范；架构整理：导航外壳、覆盖页宿主、设计系统与数据层拆分重组，移除旧玻璃透底与废弃代码；数据库结构与旧设置保持兼容，升级不丢数据。

## ✨ 三大特色

| 🌐 教务网页一键导入 | 🚪 宿舍蓝牙开门 | 🧺 洗衣房空闲查询 |
| :--- | :--- | :--- |
| 选学校 → 内嵌浏览器登录教务 → 一键导入课程、周次、节次、地点与教师。遵循拾光课程表生态的桥协议，覆盖 **200+ 学校**，新增学校无需修改客户端。 | 基于云莓协议的 BLE 直连门锁。登录一次后，凭据与门锁密钥经 Android Keystore AES-256/GCM 加密只存本机，**日常开门离线完成**。 | 直连顺水平台**只读**查询：哪台洗衣机 / 烘干机空着、还剩多久实时倒计时，空闲的排前面，一键跳官方小程序开洗。无需登录、不上传数据。 |

## 🧭 功能一览

| 模块 | 能力 | 源码位置 |
| :--- | :--- | :--- |
| **教务导入** | 学校索引覆盖 200+ 学校（正方、超星、青果、URP 等由社区适配器支持）；通用适配器可直接输入本校教务网址；适配器仓库可自选（预置拾光官方上游与本项目镜像，支持自定义）；下载顺序 jsDelivr → 本站镜像 → GitHub raw | `webimport/` |
| **宿舍开门** | 云莓协议 BLE 直连；应用内可用手机号 + 短信验证码注册、就地重设密码；可选开门前指纹 / 面容验证；长按应用图标「快速开锁」；开门后自动退出 | `campus/` |
| **考试安排** | 兼容正方教务（V9，实测基准：中国计量大学）：读取考试时间 / 考场 / 座位，写入系统日历「不挂科考试」或导出 `考试安排.ics`，结果加密缓存在本机 | `campus/exam/` |
| **洗衣房** | 门店可搜索 / 按附近选择；查看洗衣机、烘干机及门店实际存在的洗鞋机、吹风机等分类；剩余时间本地倒计时；一键跳官方小程序；长按图标「洗衣房」快捷方式 | `campus/laundry/` |
| **多课表** | 多张课表并存，各自独立的开学日、总周数与作息时间 | `data/ScheduleModels.kt` `data/SettingsRepository.kt` |
| **周视图 / 今日** | 滑动切周、当前时间线、考试自动上首屏、自定义时间段课次自动落格 | `ui/timetable/` `ui/today/` |
| **调课** | 长按拖拽换位（以后每周 / 仅本周，范围可设默认）；按日期调课支持跨周，落点直接覆盖 | `ui/timetable/` |
| **桌面小组件** | 2×2 / 3×2 / 4×2（今明双栏）课程小组件分别绑定课表；2×1 洗衣房空闲速览 | `widget/` |
| **上课提醒** | 准点或提前 5–60 分钟本地通知（精确闹钟），重启后自动恢复 | `reminder/` |
| **日历同步** | 课程写入系统日历「不挂科课表」、考试写入「不挂科考试」，可分别清空；课表可导出 `.ics` | `data/CalendarSync.kt` `data/CalendarExport.kt` |
| **应用内更新** | 从官网更新源读取版本清单（按 versionCode 比较），应用内下载 APK、校验 SHA-256 并调起系统安装 | `data/UpdateChecker.kt` `data/UpdateDownloader.kt` |
| **课表对比**（实验性） | 截图识别课程占用，找共同空闲时间 | `ui/compare/` `schedule/` |
| **个性化** | 校园贴纸风亮 / 暗双主题、主题色自定义或跟随壁纸取色、圆形主题切换、自定义纸面背景、可选的「纸面受力」倾角投影 | `ui/theme/` |

## 📦 下载安装

- **GitHub Releases**：[下载最新 APK](https://github.com/salt-fishes/buguake-timetable/releases/latest)
- **官网**：<https://schedule.saltfish.top> — 功能介绍 / 更新日志 / 常见问题 / 隐私政策
- **系统要求**：Android 8.0（API 26）及以上，arm64-v8a
- 应用内「我的 → 关于不挂科课表 → 检查更新」读取官网 `downloads/update.json`，不依赖 GitHub

## 🚀 最近更新

<details open>
<summary><b>v1.7</b> · 2026-12-26</summary>

- 动效升级：底栏胶囊 / 周数滑杆 / 课程块接入统一贴纸交互物理——速度形变、按压保持到落位、方向性按压回弹、越界橡皮筋阻尼、课程块「捏起」硬投影；新增「纸面受力」开关（默认关）
- 贴纸设计系统全量应用：卡片、按钮、输入框、底部弹层、确认框、页头统一组件化，桌面小组件与「关于」页同步换新
- 重做「我的 → 导入源仓库」：当前数据源与缓存状态、手动刷新索引、仓库勾选切换、自定义仓库增删与格式 / 重复校验提示
- 导入源下载顺序调整为 jsDelivr → 本站镜像 → GitHub raw，并对比各镜像索引版本，避免被滞后的 CDN 卡在旧数据
- 应用内检查更新：改读官网更新源（按 versionCode 比较），可应用内下载 APK、校验 SHA-256 并调起系统安装
- 宿舍开门新增「注册云莓账号」「找回密码」（手机号 + 短信验证码，直连云莓）
- 多级页面逐级返回、全屏覆盖页自动隐藏底栏并在返回后保留滚动位置；不可逆操作统一贴纸二次确认
- 今日页课程可点开详情、空课表显示引导卡；课程新增 / 编辑弹层固定标题与底栏，周次与节次随设置联动
- 作息时间、洗衣房、考试设置、课表对比、注册 / 找回密码等表单补齐校验与贴纸风布局；输入页适配键盘避让
- 适配 Android 16（API 37）与强制 edge-to-edge；重构导航 / 弹层 / 设计系统 / 数据层，数据库与旧设置兼容不丢数据

</details>

<details>
<summary><b>v1.6.1</b> · 2026-09-27</summary>

- 底栏胶囊拖拽重做：拖动时与手指 1:1 跟手，跨槽位轻震，松手弹簧吸附到位
- 新增圆形主题切换：换亮 / 暗主题时，新主题从手指按下的那一点扩展开来
- 新增主题色：色盘自选主题色与文字颜色，或跟随系统壁纸取色；只换品牌色与其上的文字色，纸面与墨色保持不变
- 周数滑杆支持惯性吸附；周次「全选 / 重置」按周次依次错峰弹出
- 全应用提示改用系统提示：轻提示为系统 Toast，需要确认或输入的用系统弹窗
- 教务导入：点适配器后显示「正在准备导入脚本」进度反馈，修复取脚本时界面卡住不响应
- 修复自定义纸面背景「裁剪后无法保存」，并加入应用内裁剪兜底
- 跟随系统「动画时长缩放」；修复今日页课程进度条先冲过 100% 再回落的问题

</details>

<details>
<summary><b>v1.6</b> · 2026-09-26</summary>

- 全新「校园贴纸风」界面，与官网同款设计语言，亮 / 暗双主题重做
- 课表去网格线：课程块变贴纸卡片，直接落在纸面上
- 新增按日期调课：把某天的课整日调到另一日期，支持跨周，落点直接覆盖
- 全部图标重绘为纸绘线稿风格，桌面快捷方式图标同步更新
- 二级 / 三级页右滑返回全应用统一；悬浮岛切换动效升级
- R8 代码压缩与资源收缩：APK 约 24MB 降至 2.5MB
- 修复暗色模式下深蓝文字与描边可读性问题；隐私政策与说明文档全面更新

</details>

完整历史见 [官网更新日志](https://schedule.saltfish.top/changelog.html) 或应用内「关于 → 更新记录」。

## 🧱 技术栈与项目结构

| 类别 | 选型 |
| :--- | :--- |
| 语言 | Kotlin 2.2.10 |
| UI | Jetpack Compose（BOM 2024.06.00）+ Material 3 1.4.0 |
| 构建 | AGP 9.3.1 · Gradle 9.7.1 · JDK 21 |
| SDK | compileSdk / targetSdk 37 · minSdk 26 |
| 存储 | Room 2.7.1（KSP）· SharedPreferences |
| 网络 | OkHttp 4.12.0 |
| 测试 | JUnit 4 单元测试（`ComposeApp/app/src/test/`） |

```text
.
├── ComposeApp/                     # Android 客户端（Gradle 根工程）
│   └── app/src/main/java/com/buguake/timetable/
│       ├── data/                   # Room 数据层、课表设置、日历同步 / 导出、更新检查
│       ├── webimport/              # 教务网页导入：学校索引、桥协议、适配器仓库同步
│       ├── campus/                 # 校园功能：云莓蓝牙开门、考试安排、洗衣房
│       ├── ui/shell/               # 外壳支撑：导航状态、底栏、覆盖页与弹层宿主、动作协调
│       ├── ui/theme/               # 贴纸设计系统：token、通用组件、页面壳、动效与图标
│       ├── ui/                     # 课表 / 今日 / 我的 / 课表对比（含 ui/timetable、ui/today、ui/mine、ui/compare）
│       ├── reminder/               # 课前提醒（精确闹钟 + 开机重排）
│       ├── widget/                 # 桌面小组件（课程 2×2 / 3×2 / 4×2、洗衣房 2×1）
│       └── schedule/               # 课表对比占用解析
├── website/                        # 官网静态站（Cloudflare Pages 项目 schedule）
│   ├── assets/ data/               # 样式、脚本、更新日志数据
│   └── tools/                      # sync.ps1 / sync-repo.ps1 / deploy.ps1 / server/
├── docs/                           # 设计文档、协议定义与文档索引（见 docs/README.md）
├── release.ps1                     # 一键发版脚本
├── PRIVACY_POLICY.md               # 隐私政策
├── THIRD_PARTY_NOTICES.md          # 第三方声明
├── UI_UX_DESIGN.md                 # UI/UX 设计方案
└── DEVELOPMENT_ENVIRONMENT.md      # 开发环境记录
```

更多文档见 [docs/README.md](docs/README.md)，架构说明见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 🔧 构建与发版

**环境要求**：JDK 21 + Android SDK 37（platform `android-37.0`、build-tools `37.0.0`）；发版上传需要 `gh` CLI（`gh auth login`）；部署官网需要 `npx wrangler`。

```powershell
cd ComposeApp

.\gradlew.bat :app:assembleDebug        # 调试包（包名追加 .debug，可与正式版共存）
.\gradlew.bat :app:assembleRelease      # 正式包（R8 压缩 + 资源收缩；未配置签名时为 unsigned）
.\gradlew.bat :app:testDebugUnitTest    # 单元测试
```

**本地签名**：在仓库根放置 `keystore.properties`（`storeFile=keystore/buguake.jks`、`storePassword`、`keyAlias`、`keyPassword`）与 `keystore/buguake.jks`，两者均已被 `.gitignore` 排除、不会入库；随后 `:app:assembleRelease` 即产出已签名 APK。

**一键发版**（在仓库根执行）：

```powershell
# 版本号 / about.html / README → 测试与签名构建 → tag → GitHub Release → 官网 update.json
.\release.ps1 -Version 1.7 -Notes @("新增 XXX", "修复 YYY")

# 发版并部署官网（Cloudflare Pages 项目 schedule）
.\release.ps1 -Version 1.7 -Notes @("...") -Deploy
```

**官网与导入源镜像**（`website/tools/`）：

```powershell
.\website\tools\sync.ps1        # 从 GitHub Releases + about.html 同步更新日志与版本号
.\website\tools\sync-repo.ps1   # 同步导入源镜像到 website/repo/（本站镜像）
.\website\tools\deploy.ps1      # sync + sync-repo + 上传 Cloudflare Pages
```

`website/downloads/`（APK 与 `update.json`）与 `website/repo/`（导入源镜像）为脚本生成物，已在 `website/.gitignore` 中排除；`website/tools/server/` 提供服务器端定时同步导入源镜像的 systemd 单元。

## 🤝 参与贡献

本项目的教务导入能力**完全建立在开源适配生态之上**——适配器是遵循桥协议的 JavaScript 脚本，加上一份学校索引，客户端按需懒加载执行，因此**新增 / 修复一所学校不需要改客户端代码**，非常适合作为第一次贡献：

1. **新增学校适配 / 修复失效适配**：到拾光适配仓库 [XingHeYuZhuan/shiguang_warehouse](https://github.com/XingHeYuZhuan/shiguang_warehouse) 提 Issue 或 PR（适配脚本写法见该仓库说明）。合并后本应用重新同步索引即可生效。
2. **只反馈问题也可以**：在本仓库提 Issue，附上**教务系统网址、学校名称、失败截图或日志**（内嵌浏览器页面里可长按复制报错），我们负责复现并同步到上游。
3. **客户端改进**：代码、界面、文案、性能、文档都欢迎提 PR；提交前请先跑 `.\gradlew.bat :app:testDebugUnitTest`。

> 导入源仓库可在应用内「我的 → 导入源仓库」自选（预置拾光官方上游与本项目镜像，默认拾光官方）。

## 🔒 隐私与权限

- 课表数据全部保存在设备本地；无广告、无统计埋点、无数据上报；
- 教务账号密码只在内嵌浏览器会话内使用，App 不读取、不保存、不上传；
- 云莓账号密码与门锁密钥只存本机（Android Keystore AES-256/GCM 加密），登录 / 注册请求直连云莓服务器；注册时的手机号、姓名与短信验证码由你直接提交给云莓，App 不额外保存姓名与验证码；
- 考试安排（正方教务）在同一内嵌会话内解析后加密缓存在本机，不含账号密码，可随时清空；
- 洗衣房无需登录、不上传任何数据；定位仅在你点「附近门店」时使用一次，拒绝授权功能照常可用；
- 全部权限逐项说明见 [PRIVACY_POLICY.md](PRIVACY_POLICY.md)（每条声明均标注对应实现文件，可自行核验）。

## 📄 许可证与致谢

本项目以 **MIT License** 释出（Copyright (c) 2026 咸鱼 (salt-fishes)）。

**特别感谢拾光课程表生态**：[shiguangschedule](https://github.com/XingHeYuZhuan/shiguangschedule)（Apache-2.0）与适配仓库 [shiguang_warehouse](https://github.com/XingHeYuZhuan/shiguang_warehouse)（MIT）。本应用「选学校 → 登教务 → 一键导入」的能力，来自该生态长期积累的桥协议设计与学校适配脚本，以及每一位提交过适配的贡献者；再次感谢。此外：

- **云莓不智能**（[yunmei_unintelligent](https://github.com/zxy19/yunmei_unintelligent)，MIT）：宿舍开门的通信协议

完整声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## ⚠️ 免责声明

教务导入与宿舍开门均基于**第三方逆向接口**，可能随学校或官方系统更新而失效；洗衣房查询同样基于第三方逆向接口（顺水平台），可能失效且门店覆盖以其官方为准。请仅将其用于个人课表管理与开门等合法用途，使用产生的后果由使用者自行承担。本项目与任何教务系统厂商、云莓智能官方、顺水平台官方均无关联。

## 💬 反馈

- [GitHub Issues](https://github.com/salt-fishes/buguake-timetable/issues)（推荐）
- 邮箱：xunguang255@163.com
