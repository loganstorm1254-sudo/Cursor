@echo off
setlocal
cd /d "%~dp0"

if not exist "ota-parts\quietos-3.0.1.898899d.ota.part00" (
  echo QuietOS OTA parts are missing from ota-parts\
  echo Make sure you cloned the Cursor repo, not just this folder.
  if /I not "%~1"=="nopause" pause
  exit /b 1
)

if not exist out mkdir out

echo Joining QuietOS OTA parts...
copy /b ota-parts\quietos-3.0.1.898899d.ota.part00 + ota-parts\quietos-3.0.1.898899d.ota.part01 + ota-parts\quietos-3.0.1.898899d.ota.part02 + ota-parts\quietos-3.0.1.898899d.ota.part03 + ota-parts\quietos-3.0.1.898899d.ota.part04 + ota-parts\quietos-3.0.1.898899d.ota.part05 + ota-parts\quietos-3.0.1.898899d.ota.part06 + ota-parts\quietos-3.0.1.898899d.ota.part07 + ota-parts\quietos-3.0.1.898899d.ota.part08 out\quietos-3.0.1.898899d.ota
if errorlevel 1 (
  echo Failed to join the OTA parts.
  if /I not "%~1"=="nopause" pause
  exit /b 1
)

copy /y out\quietos-3.0.1.898899d.ota out\quietos-latest.ota >nul
echo Wrote out\quietos-3.0.1.898899d.ota
echo The OTA file is ready. The website is still off until the server starts.
echo Next: setup-websetup.bat --add-quietos-ota
echo Then: serve-websetup.bat
echo Or run START-QUIETOS.bat to do the remaining steps together.
if /I not "%~1"=="nopause" pause
