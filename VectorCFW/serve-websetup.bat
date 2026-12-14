@echo off
setlocal
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 (
  echo Node.js is required. Install the LTS build from https://nodejs.org/
  echo Then close this window, open Command Prompt again, and re-run this file.
  pause
  exit /b 1
)

echo Starting QuietOS web setup on http://localhost:8000/
echo Leave this window open. Closing it stops localhost.
echo If Windows Firewall asks, allow Node.js on private networks.
echo.

start "" powershell -NoProfile -WindowStyle Hidden -Command "Start-Sleep -Seconds 3; Start-Process 'http://localhost:8000/'"

node "%~dp0scripts\serve-websetup.mjs" %*
if errorlevel 1 (
  echo.
  echo Web setup failed to start.
  pause
)
