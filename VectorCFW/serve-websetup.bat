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

node "%~dp0scripts\serve-websetup.mjs" %*
if errorlevel 1 (
  echo.
  echo Web setup failed to start.
  pause
)
