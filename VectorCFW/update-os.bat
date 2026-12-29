@echo off
setlocal
cd /d "%~dp0"

if "%~3"=="" (
  echo update-os.bat IP KEY LINK
  echo update-os.bat 192.168.43.3 C:\Users\Logan\Downloads\ssh_root_key "https://media.githubusercontent.com/media/loganstorm1254-sudo/Cursor/cursor/vector-xbox-drive-7b39/VectorCFW/hosted/quietos-3.0.1.898899d.ota?v=d8c5f34"
  exit /b 1
)

node "%~dp0scripts\update-os.mjs" "%~1" "%~2" "%~3"
pause
