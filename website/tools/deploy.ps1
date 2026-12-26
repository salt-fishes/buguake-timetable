# deploy.ps1 — 先 sync（内容数据 + 导入源镜像），再把 website 静态文件直接上传到 Cloudflare Pages（项目 schedule）
# 用法（website/tools 目录或任意目录）：powershell -ExecutionPolicy Bypass -File website/tools/deploy.ps1
$ErrorActionPreference = 'Stop'
$website = Split-Path $PSScriptRoot -Parent

# 1) 同步内容数据（失败不阻塞：sync.ps1 自带快照兜底并以 0 退出）
& (Join-Path $PSScriptRoot 'sync.ps1')

# 1.5) 同步导入源镜像（resources/ + school_index.pb；失败保留旧镜像并以 0 退出）
& (Join-Path $PSScriptRoot 'sync-repo.ps1')

# 2) 组装发布目录：只带 nginx 以前对外提供的文件，不带 tools / .tmp 等
$stage = Join-Path $env:TEMP 'schedule-pages-stage'
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Path $stage | Out-Null

foreach ($name in @('index.html', 'faq.html', 'changelog.html', 'privacy.html')) {
  $file = Join-Path $website $name
  if (-not (Test-Path $file)) { throw "缺少页面文件：$file" }
  Copy-Item $file (Join-Path $stage $name)
}
foreach ($dir in @('assets', 'data', 'repo', 'downloads')) {
  $srcDir = Join-Path $website $dir
  if (Test-Path $srcDir) {
    Copy-Item $srcDir (Join-Path $stage $dir) -Recurse
  }
}

try {
  # 3) 上传到 Cloudflare Pages
  Write-Host '==> 发布到 Cloudflare Pages（项目 schedule）'
  $env:WRANGLER_HIDE_BANNER = 'true'
  $wranglerBin = $env:WRANGLER_BIN
  if (-not $wranglerBin) {
    $cmd = Get-Command wrangler -ErrorAction SilentlyContinue
    if ($cmd) { $wranglerBin = $cmd.Source }
  }
  if ($wranglerBin) {
    & $wranglerBin pages deploy $stage --project-name schedule --branch main --commit-dirty=true
  } else {
    # 本机未全局安装 wrangler 时由 npx 按需拉取（已缓存则直接复用）
    & npx --yes wrangler pages deploy $stage --project-name schedule --branch main --commit-dirty=true
  }
  if ($LASTEXITCODE -ne 0) { throw 'wrangler pages deploy 失败' }

  # 4) 线上冒烟
  try {
    $resp = Invoke-WebRequest -Uri 'https://schedule.saltfish.top/' -UseBasicParsing -TimeoutSec 20
    if ($resp.StatusCode -ne 200) { throw "HTTP $($resp.StatusCode)" }
    Write-Host '[deploy] 完成 → https://schedule.saltfish.top/'
  } catch {
    Write-Warning "部署已完成，但线上自检失败：$($_.Exception.Message)"
  }
} finally {
  if (Test-Path $stage) { Remove-Item $stage -Recurse -Force -ErrorAction SilentlyContinue }
}
