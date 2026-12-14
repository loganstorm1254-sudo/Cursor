@echo off
setlocal
cd /d "%~dp0"

if "%~3"=="" (
  echo Usage: flash-ssh.bat IP KEY_PATH OTA_URL
  echo Example:
  echo   flash-ssh.bat 192.168.0.103 C:\Users\Logan\Downloads\ssh_root_key http://HOST/quietos-3.0.1.898899d.ota
  echo.
  echo This only runs: ssh -i KEY_PATH root@IP "update-os OTA_URL"
  pause
  exit /b 1
)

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

node "%~dp0scripts\flash-ssh.mjs" "%~1" "%~2" "%~3"
set "STATUS=%ERRORLEVEL%"
echo.
if not "%STATUS%"=="0" (
  echo update-os failed. The robot output is above.
  pause
  exit /b %STATUS%
)
echo Done.
pause
