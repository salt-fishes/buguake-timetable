# sync-repo.ps1 — 把导入源仓库的 resources/ 与 school_index.pb 同步到 website/repo/
#
# 用途：应用内「导入源仓库」的自有镜像。App 的候选顺序是
#   jsDelivr → schedule.saltfish.top/repo → raw.githubusercontent
# 国内直连 GitHub 经常超时，本站镜像作为第二兜底。
#
# 用法：./sync-repo.ps1   （在 website/tools/ 下，或 powershell -File sync-repo.ps1）
# 失败策略：单个仓库拉取失败时保留上一次的镜像并继续，退出码仍为 0（不阻塞部署）。
#
# 注意：服务器上另有 buguake-repo-sync.timer 每 6 小时自动同步上游
# （见 website/tools/server/）；本脚本用于部署时强制刷新一次。
param(
    [string[]]$Repos = @(
        'salt-fishes/shiguang_warehouse',
        'ShiGuangSchedule/shiguang_warehouse'
    )
)

$ErrorActionPreference = 'Continue'
$website = Split-Path $PSScriptRoot -Parent
$projectRoot = Split-Path $website -Parent
$repoRoot = Join-Path $website 'repo'
$tmpRoot = Join-Path $PSScriptRoot '.tmp\repo'
New-Item -ItemType Directory -Force -Path $tmpRoot | Out-Null

# git clone 不会读取当前仓库的 local config；本机代理常配在仓库 .git/config 里，
# 这里显式取出并传给 clone，避免「ls-remote 能通、clone 却超时」。
$gitProxy = (& git -C $projectRoot config --get http.proxy 2>$null | Select-Object -First 1)
if (-not $gitProxy) { $gitProxy = (& git -C $projectRoot config --get https.proxy 2>$null | Select-Object -First 1) }

function Clone-Branch([string]$repo, [string]$branch, [string]$dest) {
    Remove-Item $dest -Recurse -Force -ErrorAction SilentlyContinue
    $gitArgs = @()
    if ($gitProxy) { $gitArgs += @('-c', "http.proxy=$gitProxy") }
    $gitArgs += @('clone', '--depth', '1', '--single-branch', '--branch', $branch, "https://github.com/$repo", $dest)
    & git @gitArgs 2>&1 | Out-Null
    return ($LASTEXITCODE -eq 0)
}

foreach ($r in $Repos) {
    $parts = $r.Split('/')
    if ($parts.Count -lt 2) { continue }
    $owner = $parts[0]
    $name = $parts[1]

    $mainDir = Join-Path $tmpRoot "$owner-$name-main"
    if (-not (Clone-Branch $r 'main' $mainDir)) {
        Write-Host "[repo] $r main 拉取失败，保留旧镜像" -ForegroundColor Yellow
        continue
    }
    if (-not (Test-Path (Join-Path $mainDir 'resources'))) {
        Write-Host "[repo] $r 没有 resources/，跳过" -ForegroundColor Yellow
        continue
    }

    $idxDir = Join-Path $tmpRoot "$owner-$name-index"
    if (-not (Clone-Branch $r 'index-pb-release' $idxDir)) {
        Write-Host "[repo] $r 索引分支拉取失败，保留旧镜像" -ForegroundColor Yellow
        continue
    }
    $pb = Join-Path $idxDir 'school_index.pb'
    if (-not (Test-Path $pb)) {
        Write-Host "[repo] $r 索引分支缺少 school_index.pb，保留旧镜像" -ForegroundColor Yellow
        continue
    }

    # 先写到 staging，全部成功后再替换，避免中途失败留下半个镜像
    $staging = Join-Path $tmpRoot "$owner-$name-staging"
    Remove-Item $staging -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force -Path (Join-Path $staging 'main') | Out-Null
    Copy-Item (Join-Path $mainDir 'resources') (Join-Path $staging 'main') -Recurse -Force
    New-Item -ItemType Directory -Force -Path (Join-Path $staging 'index-pb-release') | Out-Null
    Copy-Item $pb (Join-Path $staging 'index-pb-release\school_index.pb') -Force

    $target = Join-Path $repoRoot "$owner\$name"
    Remove-Item $target -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force -Path (Split-Path $target) | Out-Null
    Move-Item $staging $target

    $m = Get-ChildItem $target -Recurse -File | Measure-Object Length -Sum
    Write-Host "[repo] $r → $($m.Count) 文件 / $([math]::Round($m.Sum / 1MB, 2)) MB"
}

Remove-Item $tmpRoot -Recurse -Force -ErrorAction SilentlyContinue
exit 0
