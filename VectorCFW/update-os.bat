@echo off
setlocal
cd /d "%~dp0"

if "%~3"=="" (
  echo update-os IP KEY LINK
  echo update-os 192.168.42.111 C:\Users\Logan\Downloads\ssh_root_key http://192.168.42.PC:8010/quietos-3.0.1.898899p.ota
  exit /b 1
)

node "%~dp0scripts\update-os.mjs" "%~1" "%~2" "%~3"
pause
