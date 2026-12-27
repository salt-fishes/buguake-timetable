# 发版规范（Release Guide）

> 适用范围：不挂科课表 Android 客户端、GitHub Release、应用内更新源与官网更新日志。
> 相关文档：架构见 [ARCHITECTURE.md](ARCHITECTURE.md)，构建环境见 [DEVELOPMENT_ENVIRONMENT.md](../DEVELOPMENT_ENVIRONMENT.md)。

## 1. 版本号

- 版本号采用 `vX.Y`（功能版）与 `vX.Y.Z`（修订版），写在 `ComposeApp/app/build.gradle.kts` 的 `versionName`；
  同处 `versionCode` 每次发版 **+1**，只增不减（应用内更新按 `versionCode` 比较新旧）。
- 已发布版本存在严重问题时，优先发布修订版 `X.Y.Z`（`versionCode` 继续 +1），不删除已分发 APK。

## 2. 发版说明

### 2.1 唯一事实源

每个版本的说明先写成 `docs/releases/vX.Y.md`，作为唯一事实源；其余渠道使用同一份文字，**不要在各渠道手写不同版本**：

| 渠道 | 说明 |
|---|---|
| GitHub Release 说明 | 标题 `vX.Y` + 条目列表（`- 分类｜正文`） |
| 应用内 `about.html` 更新记录（`sync.ps1` 兜底数据源） | `<li>分类｜正文</li>`，插在 `verlist` 顶部 |
| 官网 `downloads/update.json` 的 `notes`（应用内更新弹窗） | 各条 `分类｜正文` 用换行连接 |
| 官网更新日志 `website/data/changelog.json` | 发版后由 `website/tools/sync.ps1` 从 GitHub Release 自动同步 |
| README「最近更新」摘要 | 发版时手工写 1–2 句并链接到完整记录 |

统一渲染为 `分类｜正文`（例如 `新增｜…`），保证各渠道文字与顺序一致。

### 2.2 文件模板

```markdown
# v1.8 发版说明

> 日期：YYYY-MM-DD

## 新增
- 用户视角一句话，动词开头

## 优化
- ……

## 修复
- ……

## 技术
- ……
```

### 2.3 写作规则

- **四个分类固定按序**：`新增`（新能力 / 新入口）、`优化`（既有体验提升）、`修复`（缺陷修正）、`技术`（兼容性、权限 / 隐私、架构与依赖变化）；没有内容的分类可省略。
- **一条只写一个变化**，动词开头，从用户视角说明「得到什么 / 不再遇到什么问题」，不写「修改了某文件 / 重构了某类」。
- **长度**：每条 40 字左右，不超过 60 字。
- **格式**：不加句号，不使用 Markdown 粗体、行内代码、列表嵌套与 emoji；确需使用 `+`、`/`、`→` 等符号时保持全角标点统一。
- **隐私 / 权限 / 数据兼容变更必须单独成条**并写明影响与触发时机（例如新增权限只用于什么）。
- 不写 commit、类名、文件名、Issue 编号；开发细节放到 PR / 提交说明里。
- 标题 `# vX.Y 发版说明` 中的版本号必须与本次发布版本一致，分类只允许上述四类。

## 3. 发版步骤

1. **准备**：功能与文档完成，写好 `docs/releases/vX.Y.md`；若涉及权限或隐私变化，同步更新三处隐私政策：
   `PRIVACY_POLICY.md`、App 内原生页面 `ComposeApp/app/src/main/java/com/buguake/timetable/ui/mine/PrivacyPage.kt`、`website/privacy.html`；更新 README「最近更新」摘要。
2. **递增版本号**：`ComposeApp/app/build.gradle.kts` 中 `versionCode` +1、`versionName` 改为 `X.Y`。
3. **更新 `about.html`**：在 `ComposeApp/app/src/main/assets/html/about.html` 的 `verlist` 顶部插入 `vX.Y` 段，条目写为 `分类｜正文`。
4. **更新 README 当前版本行**：

   ```markdown
   > 当前版本 **vX.Y**｜支持 Android 8.0 及以上（arm64-v8a）｜JDK 21 + Android SDK 37 构建
   ```

5. **测试与签名构建**（`ComposeApp/` 下）：

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console=plain
   ```

   产物：`ComposeApp/app/build/outputs/apk/release/app-release.apk`（需本地 `keystore.properties` 与 `keystore/buguake.jks` 才会签名）。
6. **提交、打 tag、推送**：

   ```powershell
   git add ComposeApp README.md PRIVACY_POLICY.md docs
   git commit -m "chore(release): vX.Y 版本号与更新记录"
   git tag -f vX.Y
   git push origin main
   git push origin "vX.Y"
   ```

7. **创建 GitHub Release**：说明文件正文为标题 `vX.Y` 加条目列表（每行 `- 分类｜正文`），上传本地构建的 APK：

   ```powershell
   # 同版本重发时先删除旧 Release：gh release delete vX.Y --yes
   gh release create vX.Y ComposeApp\app\build\outputs\apk\release\app-release.apk --title "vX.Y" --notes-file <发版说明.md>
   ```

8. **生成自有更新源**：
   - 复制 `app-release.apk` 为 `website/downloads/buguake-vX.Y.apk`
   - 写入 `website/downloads/update.json`（UTF-8 无 BOM）：`sha256` 为 APK 的 SHA-256 小写，`size` 为字节数，`notes` 为各条 `分类｜正文` 换行连接：

   ```json
   {
     "versionCode": 13,
     "versionName": "1.8",
     "apkUrl": "https://schedule.saltfish.top/downloads/buguake-v1.8.apk",
     "sha256": "<sha256>",
     "size": 2414848,
     "publishedAt": "2026-12-26T23:09:36+08:00",
     "notes": "新增｜…\n优化｜…"
   }
   ```

9. **部署官网**（仓库根）：

   ```powershell
   pwsh -ExecutionPolicy Bypass -File website\tools\deploy.ps1
   ```

   依次执行 `sync.ps1`（同步更新日志与版本号）→ `sync-repo.ps1`（同步导入源镜像）→ 上传 Cloudflare Pages（项目 `schedule`）。若 wrangler 刷新登录令牌超时，重试即可；仍失败可先设 `$env:NODE_OPTIONS='--dns-result-order=ipv4first'`。
10. **提交官网同步改动**（`sync.ps1` 会改写 `website/data/changelog.json`、`index.html`、`changelog.html`）：

    ```powershell
    git add website
    git commit -m "chore(website): 同步 vX.Y——更新日志/版本号/下载直链"
    git push origin main
    ```

11. **线上验收**：见下方检查清单。

## 4. 发布前检查清单

- [ ] `docs/releases/vX.Y.md` 分类、格式与字数符合规范
- [ ] `:app:testDebugUnitTest` 全部通过，`:app:assembleRelease` 构建成功且已签名
- [ ] `aapt2 dump badging` 确认 `versionName` / `versionCode` 正确，权限清单无意外变化
- [ ] 涉及权限 / 隐私的改动已同步三处隐私文档，并在发版说明中单独列出
- [ ] GitHub Release vX.Y 已创建，tag 与 `main` 已推送
- [ ] 官网 `downloads/update.json` 的 `versionCode` / `sha256` / `size` 与本地 APK、GitHub 资产一致
- [ ] 官网首页版本号与下载直链、更新日志 latest、隐私政策页面均为新版本
- [ ] 导入源镜像 `https://schedule.saltfish.top/repo/...` 可访问
- [ ] 真机旧版本点「我的 → 关于 → 检查更新」能发现新版本并完成应用内安装

## 5. 回滚与重发

- **构建或推送前失败**：修复问题后重新执行对应步骤（未推送前不影响线上）。
- **GitHub Release / tag 需要重做**：先 `gh release delete vX.Y --yes`，再重新 `git tag -f vX.Y`、推送 tag 并创建 Release；tag 已推到远端时先 `git push origin :refs/tags/vX.Y` 再推。
- **仅官网有问题**：修复后重新执行 `website/tools/deploy.ps1`；`update.json` 也可单独回退到上一个已发布版本的内容（客户端只按 `versionCode` 判断是否更新）。
- **已发布版本存在严重缺陷**：发布修订版 `X.Y.Z`，不删除已分发 APK；必要时在官网更新日志与 GitHub Release 中说明。

## 6. 历史版本

- v1.7 起采用本规范的四分类发版说明，已发布版本记录在 `docs/releases/`（如 [releases/v1.7.md](releases/v1.7.md)）。
- v1.6.1 及更早版本保留原有扁平更新记录，不追溯改写。
