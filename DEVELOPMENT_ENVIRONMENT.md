# 开发环境记录

> 更新日期：2026-12-26（随 v1.7 代码现状整理）
> 系统：Windows（Asia/Shanghai 时区）

## 一、核心组件

| 组件 | 版本 | 位置 |
|------|------|------|
| JDK (Temurin) | 21.0.13+9 LTS | `%USERPROFILE%\jdk21`（已设置 `JAVA_HOME`） |
| Android SDK | - | `%LOCALAPPDATA%\Android\Sdk`（已设置 `ANDROID_HOME`） |
| Gradle | 9.7.1（wrapper） | 仓库自带 `ComposeApp/gradlew` / `gradlew.bat` |
| adb | platform-tools 37.0.1 | `%ANDROID_HOME%\platform-tools\adb.exe`，已在 PATH |

## 二、Android SDK 组件

| 组件 | 版本 | 说明 |
|------|------|------|
| build-tools | 37.0.0 | 含 aapt2、d8、zipalign；`aapt2` 可用于权限核查 |
| platforms | android-37.0（另装有 android-31） | compileSdk 37 |
| licenses | 已接受 | android-sdk-license |

**注意**：本机已配置 AVD `sdk37`；日常调试以真机为主。

## 三、项目构建配置

| 配置项 | 值 |
|--------|-----|
| 工程结构 | 单模块 `ComposeApp/app`（Gradle 根工程在 `ComposeApp/`） |
| namespace / applicationId | `com.buguake.timetable`（debug 包名追加 `.debug`，可与正式版共存） |
| 当前版本 | v1.7（versionCode 12） |
| AGP | 9.3.1 |
| Gradle | 9.7.1（wrapper） |
| Kotlin / Compose 插件 | 2.2.10 |
| KSP | 2.2.10-2.0.2（Room 编译期处理） |
| Compose BOM | 2024.06.00 |
| material3 | 1.4.0（显式依赖，压过 BOM 映射的 1.2.1） |
| Room | 2.7.1（runtime / ktx / compiler；schema 导出到 `app/schemas`） |
| OkHttp | 4.12.0 |
| compileSdk / targetSdk / minSdk | 37 / 37 / 26 |
| Java 源码 / 目标版本 | 21 |
| ABI | release 仅 `arm64-v8a`；debug 追加 `x86_64`（模拟器可装） |
| 签名 | 仓库根 `keystore.properties` + `keystore/buguake.jks`（均不入库） |
| 二进制文件 | `*.png` / `*.onnx` 在 `.gitattributes` 中标记为 binary（未使用 Git LFS） |

> **material3 版本约束**：compose-bom 2024.06.00 映射 material3 1.2.1，
> 由显式依赖 `material3:1.4.0` 压制。当前以自建 `ui/theme/AppMotion`（Expressive 风格弹簧）替代
> 1.4.0 中仍为 internal 的 Expressive 公开 API。

## 四、模块地图（包 `com.buguake.timetable`）

- `data/`：Room（`ScheduleEntities` / `ScheduleDao` / `AppDatabase`，当前 schema v6）+
  `ScheduleRepository` + `ScheduleModels` + `SettingsRepository`（多课表设置、提醒、主题等偏好）+
  `WeekCalculator` / `TimeUtils` / `AppRefresh` + `CalendarSync` / `CalendarExport` +
  `UpdateChecker` / `UpdateDownloader`（读取官网 `downloads/update.json` 并应用内下载安装）
- `webimport/`：教务网页导入——`SchoolIndex`（学校索引 Protobuf 解码）、`RepoSyncManager`
  （适配器仓库同步，jsDelivr → 本站镜像 `schedule.saltfish.top/repo` → GitHub raw）、
  `RecentSchoolStore`、`WebImportConverter`、`bridge/`（JS 桥协议与处理器）、`ui/`（内嵌浏览器导入流程）
- `campus/`：校园功能——云莓蓝牙开门（`YunmeiClient` / `BleUnlocker` / `LocalCrypto` /
  `BiometricGate` / `QuickUnlock`）、`exam/`（正方教务考试解析与日历）、
  `laundry/`（顺水平台只读查询）、`ui/`（校园页各界面）
- `ui/`：`AppShell`（组合根）+ `shell/`（导航状态、底栏、覆盖页与弹层宿主）、`timetable/`（周视图、调课、课表管理、分享）、
  `today/`（今日页）、`mine/`（我的、关于、隐私、作息、提醒、导入源仓库、主题色）、
  `compare/`（课表对比，实验性）、`theme/`（贴纸设计系统组件、动效与交互物理、图标、触感、主题揭示）；详见 `docs/ARCHITECTURE.md`
- `reminder/`：课前提醒（精确闹钟 + 开机重排 + 诊断）
- `widget/`：桌面小组件（课程 2×2 / 3×2 / 4×2、洗衣房 2×1）
- `schedule/`：课表对比用的课程占用解析模型

## 五、环境变量

| 变量 | 值 | 作用域 |
|------|-----|--------|
| `JAVA_HOME` | `%USERPROFILE%\jdk21` | 用户级 |
| `ANDROID_HOME` | `%LOCALAPPDATA%\Android\Sdk` | 用户级 |

## 六、已知问题与注意事项

1. **签名文件不入库**：`keystore.properties` 与 `keystore/` 已被 `.gitignore` 排除；
   缺失时 release 构建仍可完成，但产出为 unsigned APK。
2. **发版依赖**：`release.ps1` 上传 GitHub Release 需要 `gh` CLI（`gh auth login`）；
   部署官网需要 `npx wrangler`（Cloudflare Pages 项目 `schedule`）。
3. **官网生成物不入库**：`website/downloads/`（APK 与 `update.json`）与 `website/repo/`
   （导入源镜像）由脚本生成，已在 `website/.gitignore` 中排除。
4. **敏感文件**：含真实课表/个人信息的导出文件（如 `MinerU_*.md`）禁止入库，已在 `.gitignore` 声明。

## 七、常用命令

```powershell
# 构建与测试（在 ComposeApp/ 下）
.\gradlew.bat :app:testDebugUnitTest --console=plain
.\gradlew.bat :app:assembleDebug --console=plain
.\gradlew.bat :app:assembleRelease --console=plain

# 安装到真机
adb install -r app\build\outputs\apk\release\app-release.apk

# 权限核查（发布前自检）
& "$env:ANDROID_HOME\build-tools\37.0.0\aapt2.exe" dump permissions app\build\outputs\apk\release\app-release.apk

# 一键发版（仓库根）：先写 docs/releases/vX.Y.md，规范见 docs/RELEASE.md
.\release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md -DryRun   # 仅预览发版说明
.\release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md -Deploy   # 发布并部署官网
```

## 八、真机信息

设备型号与序列号等设备标识**不入库**（唯一标识类信息），调试前本地执行 `adb devices -l` 查看。

> 测试真机为国产 ROM（Android 16）：系统日历无 .ics 导入入口——这是应用内置
> 「同步到系统日历」直写能力的原因。
