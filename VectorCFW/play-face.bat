@echo off
setlocal
cd /d "%~dp0"

if "%~2"=="" (
  echo play-face IP KEY
  echo play-face 192.168.42.111 C:\Users\Logan\Downloads\ssh_root_key
  echo.
  echo Plays media\kfc-pigeon.raw + media\kfc-pigeon.wav on Vector's face with sound.
  exit /b 1
)

node "%~dp0scripts\play-face.mjs" "%~1" "%~2" "%~dp0media\kfc-pigeon.raw" "%~dp0media\kfc-pigeon.wav"
pause
