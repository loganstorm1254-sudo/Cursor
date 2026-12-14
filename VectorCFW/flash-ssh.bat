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

if not exist "out\quietos-3.0.1.898899d.ota" (
  echo Joining QuietOS OTA parts...
  call "%~dp0join-ota.bat" nopause
  if errorlevel 1 (
    echo Join failed.
    pause
    exit /b 1
  )
)

set "ROBOT_IP=192.168.0.103"
if not "%~1"=="" set "ROBOT_IP=%~1"

echo Flashing QuietOS over SSH to %ROBOT_IP%
echo Root key is taken from %%USERPROFILE%%\Downloads
echo Keep Vector on the charger.
echo.

node "%~dp0scripts\flash-ssh.mjs" %ROBOT_IP% %2 %3 %4 %5
set "STATUS=%ERRORLEVEL%"
echo.
if not "%STATUS%"=="0" (
  echo SSH flash failed.
  pause
  exit /b %STATUS%
)
echo Done.
pause
