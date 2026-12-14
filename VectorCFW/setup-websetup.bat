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

where npm >nul 2>nul
if errorlevel 1 (
  echo npm was not found. Reinstall Node.js from https://nodejs.org/ and try again.
  pause
  exit /b 1
)

node "%~dp0scripts\setup-websetup.mjs" %*
set EXITCODE=%ERRORLEVEL%
if not "%EXITCODE%"=="0" (
  echo.
  echo Setup failed with exit code %EXITCODE%.
  pause
  exit /b %EXITCODE%
)

echo.
echo Setup finished. Next, run: serve-websetup.bat
pause
