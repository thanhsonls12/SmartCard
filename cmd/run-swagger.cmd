@echo off
setlocal
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\scripts\labaccess.ps1" -Action swagger
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo [ERROR] Swagger UI could not be started. See the message above.
exit /b %result%
