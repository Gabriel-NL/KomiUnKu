@echo off
setlocal DisableDelayedExpansion
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0SendMangas.ps1" %*
set "status=%errorlevel%"
if not defined KOMI_NO_PAUSE pause
exit /b %status%
