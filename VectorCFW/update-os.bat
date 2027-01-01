@echo off
setlocal
cd /d "%~dp0"

if "%~3"=="" (
  echo update-os.bat IP KEY LINK
  echo update-os.bat 192.168.42.111 C:\Users\Logan\Downloads\ssh_root_key "https://media.githubusercontent.com/media/loganstorm1254-sudo/Cursor/cursor/vector-dvt-info-eyes-7b39/VectorCFW/hosted/quietos-3.0.1.898899.ota?v=3b536ce"
  exit /b 1
)

node "%~dp0scripts\update-os.mjs" "%~1" "%~2" "%~3"
pause
