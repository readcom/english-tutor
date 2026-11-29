<#
.SYNOPSIS
    Sestaví EnglishTutor.apk na lokálním disku, vygeneruje OTA version.json a volitelně publikuje GitHub Release do readcom/english-tutor.
#>
param(
    [string]$Changelog = "Opravy stability a vylepšení",
    [switch]$PublishGitHub,
    [string]$GitHubRepo = "readcom/english-tutor"
)
$ErrorActionPreference = 'Stop'

$jdk = Get-ChildItem "C:\Program Files\Eclipse Adoptium" -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdk) {
    $jdk = Get-ChildItem "C:\Program Files\Java" -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
}
if ($jdk) {
    $env:JAVA_HOME = $jdk.FullName
}
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"

$srcDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$workDir = "$env:LOCALAPPDATA\englishtutor-work"
New-Item -ItemType Directory -Force -Path $workDir | Out-Null

Write-Output "=== 1) Syncing sources to local build directory ($workDir) ==="
robocopy $srcDir $workDir /MIR /XD .gradle build dist .git .idea /XF *.apk /NFL /NDL /NJH /NJS | Out-Null
if ($LASTEXITCODE -ge 8) { throw "Robocopy failed with exit code $LASTEXITCODE" }

Set-Location $workDir
Write-Output "=== 2) Running gradlew assembleDebug ==="
& "$workDir\gradlew.bat" assembleDebug --no-daemon
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$apkSrc = "$workDir\app\build\outputs\apk\debug\app-debug.apk"
$distDir = Join-Path $srcDir "dist"
New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$apkDest = Join-Path $distDir "EnglishTutor.apk"
Copy-Item -Path $apkSrc -Destination $apkDest -Force

$gradleText = Get-Content (Join-Path $srcDir "app\build.gradle.kts") -Raw
$vCode = if ($gradleText -match 'versionCode\s*=\s*(\d+)') { [int]$Matches[1] } else { 1 }
$vName = if ($gradleText -match 'versionName\s*=\s*"([^"]+)"') { $Matches[1] } else { "0.1.0" }
$tag = "v$vName"

$otaBaseUrl = "https://github.com/$GitHubRepo/releases/latest/download"
$manifestPath = Join-Path $distDir "version.json"
$manifestObj = [ordered]@{
    versionCode = $vCode
    versionName = $vName
    apkUrl      = "$otaBaseUrl/EnglishTutor.apk"
    changelog   = $Changelog
}
$manifestObj | ConvertTo-Json | Out-File -FilePath $manifestPath -Encoding utf8

Write-Output "=== 3) APK + OTA version.json ready ($tag / build $vCode) ==="
Get-Item $apkDest, $manifestPath | Select-Object FullName, Length, LastWriteTime

if ($PublishGitHub) {
    Write-Output "=== 4) Publishing sources and Release $tag to GitHub ($GitHubRepo) ==="
    $credOut = "protocol=https`nhost=github.com`n" | git credential fill
    $token = ($credOut | Where-Object { $_ -like 'password=*' }) -replace '^password=', ''
    if (-not $token) { throw "GitHub token not found in git credential manager" }

    $gitWork = "$env:LOCALAPPDATA\english-tutor-git"
    New-Item -ItemType Directory -Force -Path $gitWork | Out-Null
    robocopy $srcDir $gitWork /MIR /XD .gradle build dist .git .idea /XF *.apk /NFL /NDL /NJH /NJS | Out-Null
    Set-Location $gitWork
    $ErrorActionPreference = 'Continue'
    git add -A
    if (git status --porcelain) {
        git commit -m "Release $tag (build $vCode): $Changelog"
    }
    git push origin main
    $ErrorActionPreference = 'Stop'

    $headers = @{
        Authorization = "Bearer $token"
        Accept        = "application/vnd.github+json"
        "User-Agent"  = "EnglishTutor-Release"
    }

    try {
        $existing = Invoke-RestMethod -Uri "https://api.github.com/repos/$GitHubRepo/releases/tags/$tag" -Headers $headers -Method Get
        if ($existing.id) {
            Invoke-RestMethod -Uri "https://api.github.com/repos/$GitHubRepo/releases/$($existing.id)" -Headers $headers -Method Delete | Out-Null
        }
    } catch { }

    $relBody = @{
        tag_name = $tag
        name     = "English Tutor $tag (build $vCode)"
        body     = $Changelog
        draft    = $false
        prerelease = $false
    } | ConvertTo-Json

    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$GitHubRepo/releases" -Headers $headers -Method Post -Body $relBody -ContentType "application/json"
    $uploadBase = ($release.upload_url -replace '\{.*\}$', '')

    foreach ($asset in @(
        @{ Path = $manifestPath; Name = "version.json"; Mime = "application/json" },
        @{ Path = $apkDest; Name = "EnglishTutor.apk"; Mime = "application/vnd.android.package-archive" }
    )) {
        $upHeaders = @{
            Authorization = "Bearer $token"
            Accept        = "application/vnd.github+json"
            "User-Agent"  = "EnglishTutor-Release"
            "Content-Type" = $asset.Mime
        }
        $upUrl = "${uploadBase}?name=$($asset.Name)"
        Invoke-RestMethod -Uri $upUrl -Headers $upHeaders -Method Post -InFile $asset.Path | Out-Null
        Write-Output "Uploaded asset: $($asset.Name)"
    }
    Write-Output "Release published: $($release.html_url)"
}
