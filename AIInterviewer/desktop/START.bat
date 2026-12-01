@echo off
title Claire - AI Interviewer
cd /d "%~dp0"

echo ========================================
echo   Claire - AI Interviewer
echo ========================================
echo.

if not exist "%~dp0python\python.exe" (
  echo ERROR: python\python.exe not found.
  echo Unzip the WHOLE AIInterviewer-Windows folder first.
  echo Do not run this from inside the .zip window.
  echo.
  pause
  exit /b 1
)

if not exist "%~dp0app\interviewer_app.py" (
  echo ERROR: app\interviewer_app.py not found.
  echo Unzip the WHOLE folder, then run this file again.
  echo.
  pause
  exit /b 1
)

set PYTHONPATH=app
set PYTHONUTF8=1
set PYTHONIOENCODING=utf-8

echo Starting... your browser should open automatically.
echo Leave this window open while you interview.
echo.

"%~dp0python\python.exe" -u "%~dp0app\interviewer_app.py"
set ERR=%ERRORLEVEL%

if not "%ERR%"=="0" (
  echo.
  echo Claire exited with error code %ERR%.
  echo Check claire_startup.log in this folder.
  pause
)
exit /b %ERR%
