@echo off
setlocal
cd /d "%~dp0"

where ssh >nul 2>nul
if errorlevel 1 (
  echo OpenSSH is required. In Windows Settings, install Optional features - OpenSSH Client.
  pause
  exit /b 1
)

where node >nul 2>nul
if errorlevel 1 (
  echo Node.js is required. Install the LTS build from https://nodejs.org/
  pause
  exit /b 1
)

echo update-os http://192.168.0.24:8010/quietos-3.0.1.898899d.ota
echo.

node "%~dp0scripts\flash-ssh.mjs" 192.168.0.103 "%USERPROFILE%\Downloads\ssh_root_key"
set "STATUS=%ERRORLEVEL%"
echo.
if not "%STATUS%"=="0" (
  echo update-os did not finish.
  pause
  exit /b %STATUS%
)
echo update-os finished.
pause
