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

echo This runs update-os on the robot:
echo   ssh -i %USERPROFILE%\Downloads\ssh_root_key root@192.168.0.103 "update-os http://THIS-PC:8010/quietos-3.0.1.898899d.ota"
echo Robot: 192.168.0.103
echo Key:   %USERPROFILE%\Downloads\ssh_root_key
echo Keep Vector on the charger.
echo.

node "%~dp0scripts\flash-ssh.mjs" 192.168.0.103 "%USERPROFILE%\Downloads\ssh_root_key"
set "STATUS=%ERRORLEVEL%"
echo.
if not "%STATUS%"=="0" (
  echo update-os did not finish. Vector was not updated. The robot output is above.
  pause
  exit /b %STATUS%
)
echo update-os finished. The triple-click mute build is on Vector.
pause
