@echo off
setlocal
cd /d "%~dp0"
call "%~dp0update-os.bat" 192.168.0.103 "%USERPROFILE%\Downloads\ssh_root_key" http://192.168.0.24:8010/quietos-3.0.1.898899d.ota
