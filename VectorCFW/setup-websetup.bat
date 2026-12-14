@echo off
setlocal
cd /d "%~dp0"

set "NOPAUSE="
set "ARGS="
:parse
if "%~1"=="" goto parsed
if /I "%~1"=="nopause" (
  set "NOPAUSE=1"
) else (
  set "ARGS=%ARGS% %~1"
)
shift
goto parse
:parsed

where node >nul 2>nul
if errorlevel 1 (
  echo Node.js is required. Install the LTS build from https://nodejs.org/
  echo Then close this window, open Command Prompt again, and re-run this file.
  if not defined NOPAUSE pause
  exit /b 1
)

where npm >nul 2>nul
if errorlevel 1 (
  echo npm was not found. Reinstall Node.js from https://nodejs.org/ and try again.
  if not defined NOPAUSE pause
  exit /b 1
)

node "%~dp0scripts\setup-websetup.mjs" %ARGS%
set EXITCODE=%ERRORLEVEL%
if not "%EXITCODE%"=="0" (
  echo.
  echo Setup failed with exit code %EXITCODE%.
  if not defined NOPAUSE pause
  exit /b %EXITCODE%
)

echo.
echo Setup finished. Next, run: serve-websetup.bat
echo Keep that window open, then open Chrome at http://localhost:8000/
if not defined NOPAUSE pause
