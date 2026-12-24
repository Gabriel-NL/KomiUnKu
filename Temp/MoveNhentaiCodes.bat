@echo off
setlocal
set "KOMI_SCRIPT=%~f0"
powershell.exe -NoProfile -Command "$source=[IO.File]::ReadAllText($env:KOMI_SCRIPT); & ([scriptblock]::Create($source.Substring($source.LastIndexOf('# POWERSHELL')+12)))"
set "result=%errorlevel%"
pause
exit /b %result%
# POWERSHELL
$ErrorActionPreference = 'Stop'
$root = '/sdcard/KomiUnKuFolder/CBZFiles'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { $adb = (Get-Command adb.exe).Source }
$utf = [Text.UTF8Encoding]::new($false,$true)

function Invoke-Phone([string]$Command) {
    $info = New-Object Diagnostics.ProcessStartInfo
    $info.FileName = $adb
    $info.Arguments = "-s $serial shell -T sh"
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $info.RedirectStandardOutput = $true
    $proc = [Diagnostics.Process]::Start($info)
    try {
        $output = $proc.StandardOutput.ReadToEndAsync()
        $bytes = $utf.GetBytes("set -e`n$Command`n")
        $proc.StandardInput.BaseStream.Write($bytes,0,$bytes.Length)
        $proc.StandardInput.Close()
        $proc.WaitForExit()
        if ($proc.ExitCode -ne 0) { throw "Phone command failed. Check USB access or changed files." }
        return $output.Result.Trim()
    } finally { $proc.Dispose() }
}

function Quote-PathForPhone([string]$Path) {
    return "'" + $Path.Replace("'", "'\''") + "'"
}

function Get-Digest([byte[]]$Bytes) {
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return [BitConverter]::ToString($sha.ComputeHash($Bytes)).Replace('-','').ToLowerInvariant() }
    finally { $sha.Dispose() }
}

function Convert-MangaMetadata([byte[]]$Original) {
    $doc = New-Object Xml.XmlDocument
    $doc.PreserveWhitespace = $true
    $doc.XmlResolver = $null
    $settings = New-Object Xml.XmlReaderSettings
    $settings.XmlResolver = $null
    $settings.DtdProcessing = [Xml.DtdProcessing]::Prohibit
    $settings.MaxCharactersInDocument = 4194304
    $stream = [IO.MemoryStream]::new($Original)
    $reader = [Xml.XmlReader]::Create($stream,$settings)
    try { $doc.Load($reader) } finally { $reader.Dispose(); $stream.Dispose() }
    $comic = $doc.SelectSingleNode('/ComicInfo')
    if (!$comic) { throw "Unsupported XML root." }
    foreach ($name in 'OfficialName','Series','Title') {
        $title = $comic.SelectSingleNode($name)
        if ($title -and $title.InnerText.Trim()) { break }
    }
    if (!$title) { return }
    $old = $title.InnerText
    $pattern = '(?i)(?<![\p{L}\p{N}])nhentai-[0-9]+(?![\p{L}\p{N}])'
    $codes = @([regex]::Matches($old,$pattern) | ForEach-Object { $_.Value.ToLowerInvariant() } | Select-Object -Unique)
    if (!$codes.Count) { return }
    $summary = $comic.SelectSingleNode('Summary')
    if ($title.SelectSingleNode('*') -or ($summary -and $summary.SelectSingleNode('*'))) { throw 'Nested metadata; skipped.' }
    $wrapped = "\[\s*$pattern\s*\]|\(\s*$pattern\s*\)|\{\s*$pattern\s*\}|$pattern"
    $new = (($old -replace $wrapped,'') -replace '\s{2,}',' ').Trim()
    $new = ($new -replace '^(?:[-_|:]+\s*)+|(?:\s*[-_|:]+)+$','').Trim()
    if (!$new) { throw "Removing the code would leave an empty title." }
    $title.InnerText = $new
    if (!$summary) { $summary = $comic.AppendChild($doc.CreateElement('Summary')) }
    foreach ($code in $codes) {
        if ($summary.InnerText -notmatch ("(?i)(?<![\p{L}\p{N}])"+[regex]::Escape($code)+"(?![\p{L}\p{N}])")) {
            $prefix = $summary.InnerText
            if ($prefix.Length) { $prefix += "`n`n" }
            $summary.InnerText = $prefix + $code
        }
    }
    $output = [IO.MemoryStream]::new()
    $options = New-Object Xml.XmlWriterSettings
    $options.Encoding = $utf
    $options.NewLineHandling = [Xml.NewLineHandling]::None
    $writer = [Xml.XmlWriter]::Create($output,$options)
    try { $doc.Save($writer) } finally { $writer.Dispose() }
    $result = $output.ToArray()
    $output.Dispose()
    return [pscustomobject]@{ Before=$old; After=$new; Codes=$codes; Data=$result; Hash=(Get-Digest $Original) }
}

function Save-MangaChange($Change,[string]$Backup) {
    $path = Quote-PathForPhone $Change.Path
    $copy = Quote-PathForPhone "$Backup/$($Change.Path.Substring($root.Length+1))"
    $stage = Quote-PathForPhone "$($Change.Path).$([guid]::NewGuid().ToString('N')).tmp"
    $encoded = [Convert]::ToBase64String($Change.Data,[Base64FormattingOptions]::InsertLineBreaks).Replace("`r",'')
    $newHash = Get-Digest $Change.Data
    $script = @'
src={SRC}
bak={BAK}
tmp={TMP}
verify() {
    actual=$(sha256sum < "$1")
    test "${actual%% *}" = "$2"
}
test -f "$src" && test ! -L "$src" || exit 1
verify "$src" {OLD}
mkdir -p "${bak%/*}"
test ! -e "$bak"
cp "$src" "$bak"
verify "$bak" {OLD}
test ! -e "$tmp"
trap 'rm -f "$tmp"' EXIT
base64 -d > "$tmp" <<'KOMI_END'
{DATA}
KOMI_END
verify "$tmp" {NEW}
verify "$src" {OLD}
mv -f "$tmp" "$src"
verify "$src" {NEW}
'@
    $values = @{SRC=$path;BAK=$copy;TMP=$stage;OLD=$Change.Hash;NEW=$newHash;DATA=$encoded}
    $script = [regex]::Replace($script,'\{(SRC|BAK|TMP|OLD|NEW|DATA)\}',{param($m) $values[$m.Groups[1].Value]})
    Invoke-Phone ($script.Replace("`r",'')) | Out-Null
}

$serial = & $adb -d get-serialno
if ($LASTEXITCODE -ne 0 -or $serial -notmatch '^[a-zA-Z0-9._-]+$') { throw 'Connect and authorize one USB phone.' }
$listing = Invoke-Phone "test -d '$root'; find '$root' -type f -iname ComicInfo.xml -print0 | base64"
$paths = $utf.GetString([Convert]::FromBase64String($listing)).Split([char]0)
$changes = @()
$skipped = 0
foreach ($path in $paths) {
    if (!$path -or $path.Contains('/.komi-stage-')) { continue }
    try {
        $quoted = Quote-PathForPhone $path
        $xml = Invoke-Phone "test `"`$(wc -c < $quoted)`" -le 4194304; base64 < $quoted"
        $change = Convert-MangaMetadata ([Convert]::FromBase64String($xml))
        if ($change) {
            $change | Add-Member -NotePropertyName Path -NotePropertyValue $path
            $changes += $change
            Write-Host "$($change.Before) -> $($change.After)  [Summary: $($change.Codes -join ', ')]"
        }
    } catch { $skipped++; Write-Warning "$path - $($_.Exception.Message)" }
}
Write-Host "$($changes.Count) XML changes proposed. $skipped errors. No files changed yet."
if (!$changes.Count) { return }
if ((Read-Host 'Close KomiUnKu. Type APPLY to save, or press Enter to cancel') -cne 'APPLY') { return }
$backup = '/sdcard/KomiUnKuFolder/Backups/TitleCodes/' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
Write-Host "Phone backups: $backup"
$saved = 0
foreach ($change in $changes) {
    try { Save-MangaChange $change $backup; $saved++ }
    catch { Write-Warning "$($change.Path) - $($_.Exception.Message)" }
}
Write-Host "Saved $saved of $($changes.Count). Pull down to refresh the library."
if ($saved -ne $changes.Count) { exit 1 }
