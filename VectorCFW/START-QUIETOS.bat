@echo off
setlocal
cd /d "%~dp0"

echo QuietOS web setup
echo.

where node >nul 2>nul
if errorlevel 1 (
  echo Node.js is required. Install the LTS build from https://nodejs.org/
  echo Then close this window, open Command Prompt again, and re-run START-QUIETOS.bat
  pause
  exit /b 1
)

echo [1/3] Joining QuietOS OTA parts...
call "%~dp0join-ota.bat" nopause
if errorlevel 1 (
  echo Join failed.
  pause
  exit /b 1
)

echo.
echo [2/3] Configuring vector-web-setup...
call "%~dp0setup-websetup.bat" --add-quietos-ota nopause
if errorlevel 1 (
  echo Setup failed.
  pause
  exit /b 1
)

echo.
echo [3/3] Starting the local server.
echo Leave this window open. Closing it stops http://localhost:8000/
echo.
call "%~dp0serve-websetup.bat"
