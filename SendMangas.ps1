# Send only to a USB-connected Android device. No pull, install, overwrite or source removal.
param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Paths)
$ErrorActionPreference = 'Stop'
$destination = '/sdcard/KomiUnKuFolder/CBZFiles'
$inbox = Join-Path $PSScriptRoot 'MangaImport'

function Invoke-KomiAdb {
    param([string[]]$Arguments)
    $output = & $adb -d @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $output" }
    return $output
}

function Quote-AndroidPath([string]$Name) {
    if ($Name -match '[\r\n"]') { throw 'Invalid remote name.' }
    return "'" + $Name.Replace("'", "'\''") + "'"
}

function Send-VerifiedMangaFile($File, [string]$Remote) {
    if ($File.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Links are not supported.' }
    Write-Host "  Sending $($File.Name)"
    $expected = (Get-FileHash -LiteralPath $File.FullName -Algorithm SHA256).Hash
    Invoke-KomiAdb @('push', $File.FullName, $Remote) | Out-Host
    $sum = Invoke-KomiAdb @('shell', "sha256sum $(Quote-AndroidPath $Remote)")
    if (($sum -split '\s+')[0] -ne $expected) { throw "Verification failed for $Remote" }
}

function Send-KomiPackage($Item) {
    if ($Item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Links are not supported.' }
    if ($Item.Name.StartsWith('.komi-stage-')) { throw 'Reserved folder name.' }
    $files = @($Item)
    if ($Item.PSIsContainer) {
        $files = @(Get-ChildItem -LiteralPath $Item.FullName -Force)
        if ($files.Where({ $_.PSIsContainer -or $_.Name -notmatch '^(ComicInfo\.xml|cover\.webp|.+\.cbz)$' }).Count) {
            throw 'Only flat manga folders with CBZs, ComicInfo.xml and optional cover.webp are accepted.'
        }
        if ($files.Name -notcontains 'ComicInfo.xml') { throw 'Missing ComicInfo.xml.' }
        $settings = New-Object System.Xml.XmlReaderSettings
        $settings.DtdProcessing = [Xml.DtdProcessing]::Prohibit
        $settings.XmlResolver = $null
        $settings.MaxCharactersInDocument = 2097152
        $reader = [Xml.XmlReader]::Create((Join-Path $Item.FullName 'ComicInfo.xml'), $settings)
        try {
            $doc = New-Object Xml.XmlDocument
            $doc.XmlResolver = $null
            $doc.Load($reader)
        } finally { $reader.Dispose() }
        $chapters = @($doc.SelectNodes('/ComicInfo/Chapters/Chapter'))
        $archives = @($files | Where-Object { $_.Extension -eq '.cbz' })
        $ids = @{}
        $names = @{}
        if (!$chapters.Count -or $archives.Count -ne $chapters.Count) { throw 'Chapter count mismatch.' }
        foreach ($chapter in $chapters) {
            $id = [int]$chapter.ID
            $name = $chapter.File
            if ($id -le 0 -or $ids.ContainsKey($id) -or $archives.Name -cnotcontains $name -or
                $names.ContainsKey($name) -or [string]::IsNullOrWhiteSpace($chapter.Number)) {
                throw 'Missing or duplicate chapter reference.'
            }
            $ids[$id] = $true
            $names[$name] = $true
        }
    } elseif ($Item.Extension -ne '.cbz') { throw 'Expected a CBZ or manga folder.' }
    $target = Quote-AndroidPath "$destination/$($Item.Name)"
    $check = Invoke-KomiAdb @('shell', "if [ -e $target ]; then echo skip; else echo ready; fi")
    if ($check -eq 'skip') { Write-Host "Skipped existing $($Item.Name)"; return }
    if ($check -ne 'ready') { throw 'Cannot check destination.' }
    $stage = "$destination/.komi-stage-$([guid]::NewGuid().ToString('N'))"
    $quoted = Quote-AndroidPath $stage
    Invoke-KomiAdb @('shell', "mkdir $quoted")
    $source = $quoted
    foreach ($file in $files) {
        Send-VerifiedMangaFile $file "$stage/$($file.Name)"
        if (!$Item.PSIsContainer) { $source = Quote-AndroidPath "$stage/$($file.Name)" }
    }
    Invoke-KomiAdb @('shell', "test ! -e $target && mv -nT $source $target && test ! -e $source")
    if (!$Item.PSIsContainer) { Invoke-KomiAdb @('shell', "rmdir $quoted") }
    Write-Host "Verified $($Item.Name)"
}

if (!$Paths) {
    if (!(Test-Path -LiteralPath $inbox -PathType Container)) {
        New-Item -ItemType Directory -Path $inbox | Out-Null
    }
    $Paths = @(Get-ChildItem -LiteralPath $inbox | ForEach-Object { $_.FullName })
}
if (!$Paths) { Write-Host "Place CBZ files or manga folders in $inbox or drop them onto SendMangas.bat."; exit 0 }
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { $adb = (Get-Command adb.exe).Source }
if ((Invoke-KomiAdb @('get-state')) -ne 'device') { throw 'Connect and authorize one USB phone.' }
Invoke-KomiAdb @('shell', "test -d $(Quote-AndroidPath $destination)")
$failed = 0
foreach ($path in $Paths) {
    try { Send-KomiPackage (Get-Item -LiteralPath $path) }
    catch { $failed++; Write-Warning "$path - $($_.Exception.Message)" }
}
Write-Host 'Pull down to refresh the library. Failed staging folders are ignored by the app.'
if ($failed) { exit 1 }
