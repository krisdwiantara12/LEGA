param(
    [Parameter(Mandatory = $true)]
    [string]$VersionName,
    [int]$VersionCode = 0,
    [string[]]$Changelog = @("Pembaruan versi $VersionName."),
    [string[]]$ChangelogEn = @()
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$gradlePath = Join-Path $root 'app\build.gradle'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$gradle = [System.IO.File]::ReadAllText($gradlePath, $utf8NoBom)

if ($VersionCode -le 0) {
    if ($gradle -match 'versionCode\s+(\d+)') {
        $VersionCode = ([int]$Matches[1]) + 1
    } else {
        throw 'Tidak menemukan versionCode di app/build.gradle.'
    }
}

$gradleUpdated = $gradle `
    -replace 'versionCode\s+\d+', "versionCode $VersionCode" `
    -replace "versionName\s+'[^']+'", "versionName '$VersionName'"
[System.IO.File]::WriteAllText($gradlePath, $gradleUpdated, $utf8NoBom)

& .\gradlew.bat :app:assembleDebug :app:lintDebug
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$builtApk = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path $builtApk)) { throw 'APK debug tidak ditemukan setelah build.' }

$apksigner = Join-Path $env:ANDROID_HOME 'build-tools\34.0.0\apksigner.bat'
if (Test-Path $apksigner) {
    $certOutput = (& $apksigner verify --print-certs $builtApk | Out-String)
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    Write-Host $certOutput.Trim()
    $ksPropsPath = Join-Path $root 'keystore.properties'
    if (Test-Path $ksPropsPath) {
        $ksProps = Get-Content $ksPropsPath | Where-Object { $_ -match '^expectedCertSha256=' }
        if ($ksProps) {
            $expected = ($ksProps -split '=', 2)[1].Trim().ToLowerInvariant()
            if ($certOutput.ToLowerInvariant() -notmatch [regex]::Escape($expected)) {
                throw "Signing certificate SHA-256 tidak cocok dengan expectedCertSha256 ($expected)."
            }
        }
    }
}

$apkName = "Lega-v$VersionName.apk"
$targetApk = Join-Path $root $apkName
Copy-Item $builtApk $targetApk -Force

$parentApk = Join-Path (Split-Path -Parent $root) $apkName
Copy-Item $builtApk $parentApk -Force

$sha256 = (Get-FileHash $targetApk -Algorithm SHA256).Hash.ToLowerInvariant()
$manifest = [ordered]@{
    versionCode = $VersionCode
    versionName = $VersionName
    releasedAt  = (Get-Date -Format 'yyyy-MM-dd')
    apkFile     = $apkName
    apkUrl      = ''
    sha256      = $sha256
    minSdk      = 30
    changelog   = $Changelog
}
if ($ChangelogEn -and $ChangelogEn.Count -gt 0) {
    $manifest['changelogEn'] = $ChangelogEn
}
$manifestJson = ($manifest | ConvertTo-Json -Depth 4) + "`n"
[System.IO.File]::WriteAllText((Join-Path $root 'update.json'), $manifestJson, $utf8NoBom)

Write-Host ""
Write-Host "Rilis $apkName (versionCode $VersionCode) siap!"
Write-Host "SHA-256: $sha256"
Write-Host "Langkah berikutnya: buka GitHub Desktop, commit app/build.gradle, update.json, dan $apkName, lalu klik Push origin."
