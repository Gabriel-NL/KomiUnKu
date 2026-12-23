@echo off
setlocal
set "LAUNCHER_PATH=%~f0"
set "LAUNCH_OPTION=%~1"
powershell.exe -NoProfile -Command "$body = [IO.File]::ReadAllText($env:LAUNCHER_PATH) -split '# BEGIN POWERSHELL', 3; & ([scriptblock]::Create($body[2]))"
if errorlevel 1 (
    echo KomiUnKu deployment failed.
    if /i not "%LAUNCH_OPTION%"=="--verify" pause
    exit /b 1
)
exit /b 0

# BEGIN POWERSHELL
$ErrorActionPreference = 'Stop'
$properties = Join-Path (Split-Path -Parent $env:LAUNCHER_PATH) 'local.properties'
$projectSdk = $null
if (Test-Path -LiteralPath $properties) {
    foreach ($line in Get-Content -LiteralPath $properties) {
        if ($line -match '^\s*sdk\.dir\s*=\s*(.+)$') {
            $projectSdk = $Matches[1].Trim().Replace('\:', ':').Replace('\\', '\')
        }
    }
}
$emulator = $null
foreach ($sdk in @($projectSdk, $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
    if (!$sdk) { continue }
    $candidate = Join-Path $sdk 'emulator\emulator.exe'
    if (Test-Path -LiteralPath $candidate -PathType Leaf) {
        $emulator = $candidate
        break
    }
}
if (!$emulator) {
    $emulator = (Get-Command emulator.exe -ErrorAction SilentlyContinue).Source
}
if (!$emulator) { throw 'Android Emulator not found. Check sdk.dir or ANDROID_HOME.' }


$root = Split-Path -Parent $env:LAUNCHER_PATH
Set-Location -LiteralPath $root
$env:ANDROID_AVD_HOME = Join-Path $root 'VirtualDevices'
$avd = 'KomiUnKu'
$port = 5580
$serial = "emulator-$port"
$adb = Join-Path (Split-Path -Parent (Split-Path -Parent $emulator)) 'platform-tools\adb.exe'
$profile = Join-Path $env:ANDROID_AVD_HOME "$avd.ini"
$disk = Join-Path $env:ANDROID_AVD_HOME "$avd.avd"
if (!(Test-Path -LiteralPath $profile) -or !(Test-Path -LiteralPath "$disk\config.ini")) {
    throw "Missing local AVD in $env:ANDROID_AVD_HOME"
}
if ((Get-Content -LiteralPath $profile) -notcontains "path=$disk") {
    throw "Check the local path in $profile before launching."
}
if ($env:LAUNCH_OPTION -ne '--stop') {
    foreach ($required in 'qemu-version.txt', 'version_num.cache', 'userdata-qemu.img.qcow2', 'encryptionkey.img.qcow2') {
        if (!(Test-Path -LiteralPath (Join-Path $disk $required))) {
            throw "Incomplete local clone. Missing $required. Refusing to initialize a new data disk."
        }
    }
}
if ((& $emulator -list-avds) -notcontains $avd) { throw "Local AVD not recognized." }
function Assert-LocalEmulator {
    $identity = & $adb -s $serial emu avd name | ForEach-Object { $_.Trim() }
    if ($LASTEXITCODE -ne 0 -or $identity -notcontains $avd) {
        throw "Expected $avd on $serial. No app changes made."
    }
}

$running = Get-CimInstance Win32_Process -Filter "Name LIKE 'qemu-system-%' OR Name='emulator.exe'" |
    Where-Object { $_.CommandLine -match '(?:^|\s)-avd\s+"?KomiUnKu"?(?:\s|$)' }
if ($env:LAUNCH_OPTION -eq '--stop') {
    if (!$running) { Write-Host 'Local emulator is already stopped.'; return }
    Assert-LocalEmulator
    & $adb -s $serial emu kill
    return
}
if (!$running) {
    if ((& $adb devices) -match "^$serial\s") { throw "$serial is already in use." }
    Write-Host "Starting local $avd without a desktop window..."
    Start-Process -FilePath $emulator -ArgumentList '-avd', $avd, '-port', $port, '-no-window', '-no-snapshot', '-no-boot-anim' -WindowStyle Hidden
}

$deadline = (Get-Date).AddMinutes(8)
Write-Host "Waiting for $serial..."
while ($true) {
    if ((& $adb devices) -match "^$serial\s+device\b") {
        Assert-LocalEmulator
        if ((& $adb -s $serial shell getprop sys.boot_completed) -eq '1') { break }
    }
    if ((Get-Date) -gt $deadline) { throw 'Emulator boot timed out.' }
    Start-Sleep -Seconds 2
}

$studioJava = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
if (Test-Path "$studioJava\bin\java.exe") { $env:JAVA_HOME = $studioJava }
& "$root\gradlew.bat" :app:assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'Build failed. No installation attempted.' }
Assert-LocalEmulator
& $adb -s $serial install -r "$root\app\build\outputs\apk\debug\app-debug.apk"
if ($LASTEXITCODE -ne 0) { throw 'Installation failed. Existing data was retained.' }
if ($env:LAUNCH_OPTION -ne '--verify') {
    Assert-LocalEmulator
    & $adb -s $serial shell am start -n com.gabriel.komiunku/.MainActivity
    if ($LASTEXITCODE -ne 0) { throw 'Unable to open KomiUnKu.' }
}
Write-Host "Ready. Run ADB Mirror: Start Device Mirror in VS Code and choose $serial."
