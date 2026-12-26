# 不挂科课表 · 本地发版脚本
#
# 用法（在仓库根目录，发版说明规范见 docs/RELEASE.md）：
#   ./release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md            # 完整发版
#   ./release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md -DryRun    # 仅预览发版说明，不改文件
#   ./release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md -SkipBuild # 复用已构建产物
#   ./release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md -NoPush    # 仅本地，不推送
#   ./release.ps1 -Version 1.8 -NotesFile docs\releases\v1.8.md -Deploy    # 同时部署官网
#   兼容旧用法：-Notes @("...", "...")（无分类前缀；新版本请改用 -NotesFile）
#
# 发版说明：docs/releases/vX.Y.md 是唯一事实源，固定四类（新增 / 优化 / 修复 / 技术）；
# 脚本校验格式后统一渲染为「分类｜正文」，保证 about.html、GitHub Release、update.json
# 与官网更新日志（sync.ps1 同步）文字一致。
#
# 做的事（按序）：
#   1. 版本号落点：build.gradle.kts 的 versionCode(+1)/versionName
#   2. about.html 更新记录顶部插入新版本段（sync.ps1 的兜底数据源）
#   3. README 当前版本行（不再向 README 注入长篇亮点段落）
#   4. 本地测试 + 签名构建（-SkipBuild 跳过，复用现有 APK）
#   5. git 提交 + 打 tag vX.Y
#   6. gh CLI 创建 GitHub Release（上传本地构建的 APK，说明取自发版说明）
#   7. 推送 main 与 tag（-NoPush 跳过；远端已存在同名 tag 时先删除再推）
#   8. 自有更新源：复制 APK 到 website/downloads/ 并生成 update.json（含 SHA-256）
#   9. -Deploy 时调用 website/tools/deploy.ps1 直传 Cloudflare Pages（项目 schedule）
#
# 注意：PRIVACY_POLICY.md 与隐私页不自动改，涉及时手动补。

param(
    [string]$Version,
    [string]$NotesFile,
    [string[]]$Notes = @(),
    [switch]$SkipBuild,
    [switch]$NoPush,
    [switch]$NoRelease,
    [switch]$Deploy,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$gradleFile = Join-Path $root "ComposeApp\app\build.gradle.kts"
$aboutFile = Join-Path $root "ComposeApp\app\src\main\assets\html\about.html"
$readmeFile = Join-Path $root "README.md"
$apkPath = Join-Path $root "ComposeApp\app\build\outputs\apk\release\app-release.apk"

# ---- 发版说明解析与校验（规范见 docs/RELEASE.md） ----
$allowedCategories = @("新增", "优化", "修复", "技术")

function ConvertTo-HtmlText([string]$s) {
    return ($s -replace '&', '&amp;' -replace '<', '&lt;' -replace '>', '&gt;')
}

function Read-ReleaseNotes([string]$path, [string]$expectedVersion) {
    if (-not (Test-Path $path)) { throw "找不到发版说明文件：$path" }
    $items = New-Object System.Collections.Generic.List[string]
    $current = $null
    $lineNo = 0
    foreach ($raw in (Get-Content $path -Encoding UTF8)) {
        $lineNo++
        $line = $raw.Trim()
        if (-not $line) { continue }
        if ($line -match '^#\s+') {
            $m = [regex]::Match($line, 'v(\d+(?:\.\d+)+)')
            if ($m.Success -and $m.Groups[1].Value -ne $expectedVersion) {
                throw "发版说明标题版本（v$($m.Groups[1].Value)）与 -Version $expectedVersion 不一致：$path"
            }
            continue
        }
        if ($line -match '^>\s*') { continue }   # 引用行（日期等）
        if ($line -match '^##\s+(.+)$') {
            $cat = $Matches[1].Trim()
            if ($allowedCategories -notcontains $cat) {
                throw "发版说明第 $lineNo 行：分类「$cat」不规范，只允许：$($allowedCategories -join ' / ')"
            }
            $current = $cat
            continue
        }
        if ($line -match '^[-*]\s+(.+)$') {
            if (-not $current) { throw "发版说明第 $lineNo 行：条目必须写在「## 新增 / ## 优化 / ## 修复 / ## 技术」分类下" }
            $text = $Matches[1].Trim()
            if ($text.EndsWith("。")) { throw "发版说明第 $lineNo 行：条目不要以句号结尾：$text" }
            if ($text -match '`|\*\*') { throw "发版说明第 $lineNo 行：条目不要使用 Markdown 粗体或行内代码：$text" }
            if ($text.Length -gt 60) { Write-Warning "发版说明第 $lineNo 行超过 60 字（$($text.Length) 字），建议精简：$text" }
            $items.Add("${current}｜${text}")
            continue
        }
        throw "发版说明第 $lineNo 行无法识别：$line"
    }
    if ($items.Count -eq 0) { throw "发版说明为空：$path" }
    return ,$items.ToArray()
}

# ---- 1. 版本与发版说明 ----
$gradle = Get-Content $gradleFile -Raw -Encoding UTF8
$curName = [regex]::Match($gradle, 'versionName = "([^"]+)"').Groups[1].Value
$curCode = [int][regex]::Match($gradle, 'versionCode = (\d+)').Groups[1].Value
if (-not $Version) {
    $parts = $curName.Split('.')
    $parts[-1] = [string]([int]$parts[-1] + 1)
    $Version = $parts -join '.'
}
if ($Version -notmatch '^\d+(\.\d+)+$') { throw "版本号格式不规范（应形如 1.8 或 1.8.1）：$Version" }

# 未显式指定 -NotesFile 时，按约定自动查找 docs/releases/vX.Y.md
if (-not $NotesFile) {
    $conventional = Join-Path $root "docs\releases\v$Version.md"
    if (Test-Path $conventional) { $NotesFile = $conventional }
}
$noteItems = @()
if ($NotesFile) {
    $notesPath = if ([IO.Path]::IsPathRooted($NotesFile)) { $NotesFile } else { Join-Path $root $NotesFile }
    $noteItems = Read-ReleaseNotes $notesPath $Version
} elseif ($Notes.Count -gt 0) {
    $noteItems = @($Notes | ForEach-Object { ($_.Trim() -replace '。$', '') })
}

if ($DryRun) {
    Write-Host "==> [DryRun] 将发版 v$Version（versionCode $($curCode + 1)，当前 v$curName/$curCode）" -ForegroundColor Cyan
    if ($noteItems.Count -eq 0) {
        Write-Warning "未提供发版说明：请准备 docs/releases/v$Version.md 或传 -NotesFile"
    } else {
        Write-Host "==> 发版说明预览（$($noteItems.Count) 条）："
        $noteItems | ForEach-Object { Write-Host "  · $_" }
    }
    Write-Host "==> [DryRun] 已结束：未修改任何文件、未构建、未推送。" -ForegroundColor Yellow
    exit 0
}

if ($Version -eq $curName) { throw "版本未变化（当前 $curName）：请用 -Version 指定新版本" }
$newCode = $curCode + 1
Write-Host "==> 发版 v$Version（versionCode $newCode，当前 v$curName/$curCode）" -ForegroundColor Cyan

# ---- 2. 版本号落点 ----
$gradle = $gradle -replace 'versionCode = \d+', "versionCode = $newCode" `
                   -replace 'versionName = "[^"]+"', "versionName = `"$Version`""
[System.IO.File]::WriteAllText($gradleFile, $gradle, [System.Text.UTF8Encoding]::new($false))
Write-Host "==> build.gradle.kts：versionCode=$newCode versionName=$Version"

# ---- 3. about.html 更新记录 ----
if ($noteItems.Count -gt 0) {
    $about = Get-Content $aboutFile -Raw -Encoding UTF8
    $li = ($noteItems | ForEach-Object { "    <li>$(ConvertTo-HtmlText $_)</li>" }) -join "`n"
    $section = "<p><b>v$Version</b></p>`n  <ul>`n$li`n  </ul>`n  "
    if ($about -notmatch [regex]::Escape("<p><b>v$Version</b></p>")) {
        $about = $about -replace '(<div class="verlist">\s*)', ('$1' + $section)
        [System.IO.File]::WriteAllText($aboutFile, $about, [System.Text.UTF8Encoding]::new($false))
        Write-Host "==> about.html：已插入 v$Version 更新记录（$($noteItems.Count) 条）"
    } else {
        Write-Host "==> about.html：v$Version 段已存在，跳过" -ForegroundColor Yellow
    }
} else {
    Write-Host "==> 未提供 -NotesFile / -Notes，about.html 更新记录未改（请手动补）" -ForegroundColor Yellow
}

# ---- 4. README 当前版本行 ----
$readme = Get-Content $readmeFile -Raw -Encoding UTF8
$readme = [regex]::Replace(
    $readme,
    '> 当前版本 \*\*v[^*]+\*\*[^\r\n]*',
    "> 当前版本 **v$Version**｜支持 Android 8.0 及以上（arm64-v8a）｜JDK 21 + Android SDK 37 构建",
    1
)
[System.IO.File]::WriteAllText($readmeFile, $readme, [System.Text.UTF8Encoding]::new($false))
Write-Host "==> README：当前版本已更新为 v$Version"

# ---- 5. 测试与构建 ----
if (-not $SkipBuild) {
    Write-Host "==> 测试与签名构建（需要几分钟）..." -ForegroundColor Cyan
    Push-Location (Join-Path $root "ComposeApp")
    try {
        & .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console=plain
        if ($LASTEXITCODE -ne 0) { throw "构建失败（exit $LASTEXITCODE），已中止发版" }
    } finally {
        Pop-Location
    }
} else {
    if (-not (Test-Path $apkPath)) { throw "-SkipBuild 但找不到 APK：$apkPath" }
    Write-Host "==> 跳过构建，复用 $apkPath" -ForegroundColor Yellow
}

# ---- 6. 提交与 tag ----
git -C $root add -- ComposeApp README.md PRIVACY_POLICY.md
$dirty = git -C $root status --porcelain -- ComposeApp README.md PRIVACY_POLICY.md
if ($dirty) {
    git -C $root commit -m "chore(release): v$Version 版本号与更新记录"
    Write-Host "==> 已提交发版改动"
} else {
    Write-Host "==> 无待提交的发版改动" -ForegroundColor Yellow
}
git -C $root tag -f "v$Version" | Out-Null
Write-Host "==> 已打 tag v$Version"

# ---- 7. 推送（先推再建 Release：gh 要求 tag 已在远端，否则 release create 会拒绝）----
if (-not $NoPush) {
    git -C $root push origin main 2>&1 | Out-Null
    git -C $root push origin ":refs/tags/v$Version" 2>$null | Out-Null   # 远端同名 tag 先删（若有）
    git -C $root push origin "v$Version" 2>&1 | Out-Null
    Write-Host "==> 已推送 main 与 tag v$Version"
} else {
    Write-Host "==> -NoPush：未推送远端（记得手动 git push && git push origin v$Version）" -ForegroundColor Yellow
    Write-Host "    注意：未推送 tag 时 gh release create 会被拒绝，需加 -NoRelease 或自行先推 tag" -ForegroundColor Yellow
}

# ---- 8. GitHub Release（本地构建的 APK + 更新记录）----
if (-not $NoRelease) {
    if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw "未安装 gh CLI，无法创建 Release（先 winget install GitHub.cli 并 gh auth login）" }
    $notesPath = Join-Path $env:TEMP "release-notes-v$Version.md"
    $body = if ($noteItems.Count -gt 0) {
        ("v$Version`n`n" + (($noteItems | ForEach-Object { "- $_" }) -join "`n"))
    } else { "更新内容见应用内「关于 → 更新记录」。" }
    [System.IO.File]::WriteAllText($notesPath, $body, [System.Text.UTF8Encoding]::new($false))
    # 远端已存在同名 Release 时先删（同版本重发）。
    # 注意：$ErrorActionPreference = "Stop" 下，PS 5.1 会把原生命令写到 stderr 当成终止错误
    # （`gh release view` 在 Release 不存在时正是走 stderr），所以这里临时放宽为 Continue。
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    gh release view "v$Version" 2>&1 | Out-Null
    $releaseExists = ($LASTEXITCODE -eq 0)
    if ($releaseExists) { gh release delete "v$Version" --yes 2>&1 | Out-Null }
    $ErrorActionPreference = $prevEap
    gh release create "v$Version" $apkPath --title "v$Version" --notes-file $notesPath
    if ($LASTEXITCODE -ne 0) { throw "gh release create 失败" }
    Write-Host "==> GitHub Release v$Version 已创建（APK + 更新记录）"
}

# ---- 9. 自有更新源：APK + update.json（应用内检查更新读取）----
$dlDir = Join-Path $root "website\downloads"
New-Item -ItemType Directory -Force -Path $dlDir | Out-Null
$apkName = "buguake-v$Version.apk"
$destApk = Join-Path $dlDir $apkName
Copy-Item $apkPath $destApk -Force
$hash = (Get-FileHash $destApk -Algorithm SHA256).Hash.ToLower()
$size = (Get-Item $destApk).Length
$manifest = [ordered]@{
    versionCode = $newCode
    versionName = $Version
    apkUrl = "https://schedule.saltfish.top/downloads/$apkName"
    sha256 = $hash
    size = $size
    publishedAt = (Get-Date).ToString("yyyy-MM-ddTHH:mm:sszzz")
    notes = ($noteItems -join "`n")
}
$manifestPath = Join-Path $dlDir "update.json"
[System.IO.File]::WriteAllText(
    $manifestPath,
    ($manifest | ConvertTo-Json -Depth 4),
    [System.Text.UTF8Encoding]::new($false)
)
Write-Host "==> 自有更新源：$apkName（$([math]::Round($size / 1MB, 2)) MB）+ update.json"

# ---- 10. 可选：发布官网到 Cloudflare Pages ----
if ($Deploy) {
    $deployScript = Join-Path $root "website\tools\deploy.ps1"
    & $deployScript
    if ($LASTEXITCODE -ne 0) { throw "deploy.ps1 失败（exit $LASTEXITCODE）" }
    Write-Host "==> 已部署到 https://schedule.saltfish.top/downloads/update.json"
}

Write-Host "`n发版完成：v$Version（versionCode $newCode）" -ForegroundColor Green
Write-Host "提示：提交 website 同步改动（changelog.json / index.html / changelog.html）并 push；手机端可在「我的 → 关于 → 检查更新」验证新版本。"
if (-not $Deploy) {
    Write-Host "      未发布官网：先在 website/downloads/ 确认 APK 与 update.json，再执行 website/tools/deploy.ps1（或带 -Deploy 重新发版）" -ForegroundColor Yellow
}
