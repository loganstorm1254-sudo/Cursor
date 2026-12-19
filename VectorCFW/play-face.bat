@echo off
setlocal
cd /d "%~dp0"

if "%~2"=="" (
  echo play-face IP KEY
  echo play-face 192.168.42.111 C:\Users\Logan\Downloads\ssh_root_key
  echo.
  echo Plays the funky town fish boot video on Vector's face with sound.
  exit /b 1
)

node "%~dp0scripts\play-face.mjs" "%~1" "%~2" "%~dp0boot\boot_anim.raw" "%~dp0boot\boot_sound.wav"
pause
