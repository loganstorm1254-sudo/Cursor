@echo off
setlocal
cd /d "%~dp0"

if "%~3"=="" (
  echo update-os IP KEY LINK
  echo update-os 192.168.43.130 C:\Users\Logan\Downloads\ssh_root_key https://media.githubusercontent.com/media/loganstorm1254-sudo/Cursor/cursor/vector-cloud-panel-7b39/VectorCFW/hosted/quietos-3.0.1.898899p.ota
  echo Pull first so this command serves the OTA from this PC.
  exit /b 1
)

node "%~dp0scripts\update-os.mjs" "%~1" "%~2" "%~3"
pause
