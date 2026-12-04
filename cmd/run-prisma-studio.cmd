@echo off
setlocal
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\scripts\run-prisma-studio.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo [ERROR] Prisma Studio could not be started. See the message above.
exit /b %result%
