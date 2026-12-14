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

set "ROBOT_IP=192.168.0.103"
if not "%~1"=="" set "ROBOT_IP=%~1"

echo Flashing QuietOS from the GitHub OTA
echo Robot: %ROBOT_IP%
echo Root key: %%USERPROFILE%%\Downloads
echo Keep Vector on the charger.
echo.

node "%~dp0scripts\flash-ssh.mjs" %ROBOT_IP% %2 %3 %4 %5
set "STATUS=%ERRORLEVEL%"
echo.
if not "%STATUS%"=="0" (
  echo SSH flash failed. The reason is printed above this line.
  pause
  exit /b %STATUS%
)
echo Done.
pause
