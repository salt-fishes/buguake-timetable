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

[界面预览](#-界面预览) · [它能做什么](#-它能做什么) · [下载安装](#-下载安装) · [最近更新](#-最近更新) · [文档与结构](#-文档与项目结构) · [构建与发版](#-构建与发版) · [参与贡献](#-参与贡献)

</div>

> 当前版本 **v1.8.7**｜支持 Android 8.0 及以上（arm64-v8a）｜JDK 21 + Android SDK 37 构建

## 🖼️ 界面预览

| 课表 · 亮色 | 今日 · 亮色 | 校园 · 亮色 | 导入源仓库 · 亮色 | 课表 · 暗色 |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/timetable-light.png" width="160" alt="课表周视图（亮色）" /> | <img src="docs/screenshots/today-light.png" width="160" alt="今日页（亮色）" /> | <img src="docs/screenshots/campus-light.png" width="160" alt="校园页（亮色）" /> | <img src="docs/screenshots/repo-light.png" width="160" alt="导入源仓库（亮色）" /> | <img src="docs/screenshots/timetable-dark.png" width="160" alt="课表周视图（暗色）" /> |

## ✨ 它能做什么

- 🌐 **教务网页一键导入**：选学校 → 内嵌浏览器登录教务 → 一键导入课程、周次、节次、地点与教师；覆盖 200+ 学校，支持通用适配器与自选导入源仓库（jsDelivr → 本站镜像 → GitHub raw）
- 🚪 **宿舍蓝牙开门**：云莓协议 BLE 直连，登录一次后凭据与门锁密钥经 Android Keystore AES-256/GCM 加密存本机，日常开门离线完成；支持应用内注册 / 找回密码、指纹或面容验证与长按图标「快速开锁」
- 🧺 **洗衣房空闲查询**：只读查询顺水平台门店设备状态，空闲排前、剩余时间本地倒计时，一键跳官方小程序开洗；无需登录、不上传数据
- 📚 **课表与学习管理**：多课表、周视图与今日页、拖拽 / 按日期调课、桌面小组件（课程 2×2 / 3×2 / 4×2、洗衣房 2×1）、课前提醒、系统日历同步与 .ics 导出、正方教务考试安排、课表对比（实验性）
- 🎨 **校园贴纸风体验**：亮 / 暗双主题、主题色自定义或跟随壁纸取色、圆形主题切换、自定义纸面背景，以及贴纸交互物理（速度形变、按压落位、捏起投影、可选「纸面受力」）
- 🔄 **应用内更新**：读取官网更新源（按 versionCode 比较），应用内下载 APK、校验 SHA-256 并调起系统安装器，不依赖 GitHub

## 📦 下载安装

- **GitHub Releases**：[下载最新 APK](https://github.com/salt-fishes/buguake-timetable/releases/latest)
- **官网**：<https://schedule.saltfish.top>（功能介绍 / 更新日志 / 常见问题 / 隐私政策）
- **系统要求**：Android 8.0（API 26）及以上，arm64-v8a
- 应用内「我的 → 关于不挂科课表 → 检查更新」读取官网 `downloads/update.json`，覆盖安装不丢数据

## 🚀 最近更新

**v1.8.7**（2026-12-31）：首启空状态升级为完整新手教程，课表页与今日页统一引导；考试导入页与考试设置页重做，操作流程更清晰。

完整记录见 [官网更新日志](https://schedule.saltfish.top/changelog.html) · [GitHub Releases](https://github.com/salt-fishes/buguake-timetable/releases) · [v1.8.7 发版说明](docs/releases/v1.8.7.md)（[v1.8.6](docs/releases/v1.8.6.md)、[v1.8.5](docs/releases/v1.8.5.md)、[v1.8.4](docs/releases/v1.8.4.md)、[v1.8.3](docs/releases/v1.8.3.md)、[v1.8.2](docs/releases/v1.8.2.md)、[v1.8.1](docs/releases/v1.8.1.md)、[v1.8](docs/releases/v1.8.md)）。

## 📚 文档与项目结构

| 文档 | 内容 |
| :--- | :--- |
| [docs/README.md](docs/README.md) | 文档索引 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 客户端架构与包职责 |
| [docs/RELEASE.md](docs/RELEASE.md) | 发版规范（版本号、发版说明格式、发布清单） |
| [UI_UX_DESIGN.md](UI_UX_DESIGN.md) | 校园贴纸风 UI/UX 设计规范 |
| [PRIVACY_POLICY.md](PRIVACY_POLICY.md) · [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) | 隐私政策与第三方声明 |
| [DEVELOPMENT_ENVIRONMENT.md](DEVELOPMENT_ENVIRONMENT.md) | 本机开发环境与常用命令 |

```text
ComposeApp/   Android 客户端（单模块，Kotlin + Jetpack Compose）
website/      官网静态站与导入源镜像脚本（Cloudflare Pages）
docs/         架构、发版规范、各版本说明与设计 / 协议文档
```

## 🔧 构建与发版

环境：JDK 21 + Android SDK 37（platform `android-37.0`、build-tools `37.0.0`）；签名配置 `keystore.properties` 与 `keystore/buguake.jks` 不入库（见 `DEVELOPMENT_ENVIRONMENT.md`）。

```powershell
cd ComposeApp
.\gradlew.bat :app:testDebugUnitTest    # 单元测试
.\gradlew.bat :app:assembleDebug        # 调试包（.debug 后缀，可与正式版共存）
.\gradlew.bat :app:assembleRelease      # 正式包（R8 压缩；配置签名后产出已签名 APK）
```

发版前先写 `docs/releases/vX.Y.md`；版本号递增、测试与签名构建、GitHub Release、更新源与官网部署的完整步骤及检查清单见 [docs/RELEASE.md](docs/RELEASE.md)。

## 🤝 参与贡献

- **新增 / 修复学校适配**：到 [ShiGuangSchedule/shiguang_warehouse](https://github.com/ShiGuangSchedule/shiguang_warehouse) 提 Issue 或 PR，合并后应用内重新同步索引即可生效，无需改客户端
- **反馈问题**：在本仓库提 Issue，附教务系统网址、学校名称、失败截图或日志
- **客户端改进**：代码、界面、文案、文档都欢迎 PR，提交前请跑 `.\gradlew.bat :app:testDebugUnitTest`

## 🔒 隐私与权限

- 课表数据只存设备本地；无广告、无统计埋点、无数据上报
- 教务账号密码只在内嵌浏览器会话内使用；云莓凭据与门锁密钥经 Android Keystore AES-256/GCM 加密存本机，注册 / 找回密码的手机号、姓名与验证码直连云莓且不额外保存
- 洗衣房无需登录、不上传数据；定位仅在你点「附近门店」时使用一次
- 全部权限逐项说明与源码对照见 [PRIVACY_POLICY.md](PRIVACY_POLICY.md)

## 📄 许可证与致谢

本项目以 **MIT License** 释出（Copyright (c) 2026 咸鱼 (salt-fishes)）。特别感谢拾光课程表生态（shiguangschedule、shiguang_warehouse）与云莓不智能（yunmei_unintelligent）的协议研究与适配贡献；完整声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## ⚠️ 免责声明

教务导入与宿舍开门基于第三方逆向接口，洗衣房查询基于顺水平台，可能随官方更新而失效；请仅用于个人课表管理与开门等合法用途。本项目与任何教务系统厂商、云莓智能官方、顺水平台官方均无关联。

## 💬 反馈

[GitHub Issues](https://github.com/salt-fishes/buguake-timetable/issues)（推荐） · 邮箱：xunguang255@163.com
