# 文档索引

仓库根目录的说明文档与 `docs/` 下的设计、协议资料一览。

## 根目录文档

| 文档 | 内容 |
|------|------|
| [README.md](../README.md) | 项目介绍、功能、下载、构建与贡献指南 |
| [PRIVACY_POLICY.md](../PRIVACY_POLICY.md) | 隐私政策（逐项权限说明与源码对照） |
| [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) | 第三方组件与代码来源声明 |
| [UI_UX_DESIGN.md](../UI_UX_DESIGN.md) | 校园贴纸风 UI/UX 设计方案 |
| [DEVELOPMENT_ENVIRONMENT.md](../DEVELOPMENT_ENVIRONMENT.md) | 本机开发环境、构建配置与常用命令 |

## docs/ 目录

| 文档 | 说明 | 状态 |
|------|------|------|
| [ARCHITECTURE.md](ARCHITECTURE.md) | Android 客户端架构总览：分层、包职责、导航模型、数据流与扩展指南 | 现行 |
| [RELEASE.md](RELEASE.md) | 发版规范：版本号、发版说明分类格式、发布步骤、检查清单与回滚 | 现行 |
| [releases/](releases/) | 各版本发版说明（唯一事实源，v1.7 起） | 现行 |
| [design/motion-v1.7.md](design/motion-v1.7.md) | 动效升级 · v1.7 开发方案（交互物理、速度形变、倾角投影等） | 开发中 |
| [design/website/design.md](design/website/design.md) | 官网设计文档（校园贴纸风静态站） | 已上线归档 |
| [design/website/plan.md](design/website/plan.md) | 官网实施计划 | 已上线归档 |
| [design/website/homepage-mockup.html](design/website/homepage-mockup.html) | 官网首页视觉稿（浏览器直接打开） | 归档 |
| [privacy-compliance.md](privacy-compliance.md) | 隐私合规自查记录（v1.1 / v1.2 时期） | 历史记录 |
| [school_index.proto](school_index.proto) | 学校适配器索引 Protobuf 定义（协议版本 2） | 现行协议 |

> 官网源码与部署脚本在 `website/`，导入源镜像同步脚本在 `website/tools/`。
