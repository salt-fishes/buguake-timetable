# 导入源镜像 · 服务器定时同步

服务器上的 `/var/www/buguake/repo/` 是应用「导入源仓库」的自有镜像，
App 的候选顺序是 jsDelivr → 本站镜像 → GitHub raw。

> **注意（2026-12-26）**：`schedule.saltfish.top` 已迁移到 Cloudflare Pages（项目 `schedule`），
> 线上 `/repo/` 来自 Cloudflare Pages 的部署快照。服务器上的 `buguake-repo-sync.timer`
> 每次会从 GitHub `main` 拉取官网页面/`data`/`downloads/update.json`、按当前版本从 GitHub
> Release 补下 APK、同步上游导入源镜像，重建 `/var/www/buguake` 后调用
> `buguake-deploy-pages.sh` 用 API Token 整站部署到 Cloudflare Pages；未配置 Token 时只更新本机目录。
> 因此本地发版只需推送 `website` 同步提交（含 `downloads/update.json`），无需手工维护服务器目录。

- **部署时**：`sync-repo.ps1` 在本地拉取并通过 `deploy.ps1` 上传（强制刷新）。
- **日常**：服务器上的 `buguake-repo-sync.timer` 每 6 小时直接拉取上游，
  同步后自动部署到 Cloudflare Pages；失败时保留旧镜像并标记服务失败。

## Cloudflare Pages 自动部署（服务器端）

1. 在 Cloudflare Dashboard 创建 API Token：权限选 **Account → Cloudflare Pages → Edit**
   （Account 资源选 `xunguang` 账号），复制 Token。
2. 在服务器写入 root-only 环境文件：

```bash
mkdir -p /etc/buguake
cat > /etc/buguake/cloudflare.env <<'EOF'
CLOUDFLARE_API_TOKEN=<你的 API Token>
CLOUDFLARE_ACCOUNT_ID=b8445dde38061d1df56669f05c086650
EOF
chmod 600 /etc/buguake/cloudflare.env
```

3. 安装 wrangler 并部署脚本：

```bash
npm install -g wrangler@4.177.0
scp buguake-deploy-pages.sh root@<server>:/usr/local/bin/
scp buguake-sync-repo.sh root@<server>:/usr/local/bin/
ssh root@<server> '
  sed -i "s/\r$//" /usr/local/bin/buguake-deploy-pages.sh /usr/local/bin/buguake-sync-repo.sh
  chmod 755 /usr/local/bin/buguake-deploy-pages.sh /usr/local/bin/buguake-sync-repo.sh
  systemctl start buguake-repo-sync.service
'
```

4. 验证：

```bash
journalctl -u buguake-repo-sync.service -n 40 --no-pager
curl -sI https://schedule.saltfish.top/ | head -5
```

> 服务器 `/var/www/buguake` 是整站部署源（含 `index.html`、`assets/`、`data/`、`downloads/`、`repo/`），
> 由 `buguake-sync-repo.sh` 每次从 GitHub `main` 与 Release 资产自动重建；旧 APK 会保留在服务器
> `downloads/` 中。请确保发版后 `website/downloads/update.json` 已随官网同步提交推送到 `main`。

## 安装（新服务器）

```bash
scp buguake-sync-repo.sh root@<server>:/usr/local/bin/
scp buguake-repo-sync.service buguake-repo-sync.timer root@<server>:/etc/systemd/system/
ssh root@<server> '
  sed -i "s/\r$//" /usr/local/bin/buguake-sync-repo.sh
  chmod 755 /usr/local/bin/buguake-sync-repo.sh
  systemctl daemon-reload
  systemctl enable --now buguake-repo-sync.timer
  systemctl start buguake-repo-sync.service   # 立即验证一次
'
```

## 查看状态

```bash
systemctl list-timers --all | grep buguake
journalctl -u buguake-repo-sync.service -n 30 --no-pager
```

镜像路径：`/repo/<owner>/<name>/<branch>/<path>`，需要 nginx 可读
（脚本结尾会 `chmod -R a+rX`）。
