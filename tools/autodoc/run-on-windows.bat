@echo off
setlocal
title Ford ServiceBook - AUTODOC guide downloader
cd /d "%~dp0"

echo.
echo  Ford ServiceBook - AUTODOC guide downloader
echo  ===========================================
echo  A Microsoft Edge window will open. Log in to AUTODOC Club there, and if the site
echo  asks you to prove you're not a robot, do that too. Then leave it running.
echo  It goes slowly on purpose (a few seconds per page), so the full run takes hours.
echo  You can close it at any time - run this file again and it carries on where it stopped.
echo.

rem --- Python -----------------------------------------------------------------
where py >nul 2>nul
if errorlevel 1 (
  echo Python isn't installed. Installing it with winget...
  winget install -e --id Python.Python.3.12 --accept-source-agreements --accept-package-agreements
  echo.
  echo Python has been installed. Close this window and double-click run-on-windows.bat again.
  pause
  exit /b
)

if not exist ".venv\Scripts\python.exe" (
  echo Setting up, first run only...
  py -3 -m venv .venv || goto :failed
  ".venv\Scripts\python.exe" -m pip install --quiet --upgrade pip
  ".venv\Scripts\python.exe" -m pip install --quiet playwright==1.48.0 || goto :failed
)

rem --- Run --------------------------------------------------------------------
set HEADED=1
set BROWSER_CHANNEL=msedge
".venv\Scripts\python.exe" autodoc.py all work || goto :failed

rem --- Upload -----------------------------------------------------------------
echo.
where gh >nul 2>nul
if errorlevel 1 goto :manual
echo Uploading the guides to GitHub and starting a new app build...
gh release view guides-data -R wardy-uk1/Ford-ServiceBook >nul 2>nul || gh release create guides-data -R wardy-uk1/Ford-ServiceBook --title "Repair guides (data for the app build)" --notes "Used by the Android build. Not an app download." --prerelease
gh release upload guides-data "work\guides.tar" -R wardy-uk1/Ford-ServiceBook --clobber || goto :manual
gh workflow run android.yml -R wardy-uk1/Ford-ServiceBook --ref main
echo.
echo Done. The new app (with guides) will be on the Releases page in about 10 minutes.
pause
exit /b

:manual
echo All downloaded. To put the guides in the app:
echo   1. On GitHub open wardy-uk1/Ford-ServiceBook, then Releases.
echo   2. Create a release with the tag  guides-data  (tick "Set as a pre-release").
echo   3. Attach this file:  %~dp0work\guides.tar
echo   4. Go to Actions, then "Android app", then "Run workflow".
echo (Or install the GitHub CLI with:  winget install GitHub.cli  then run  gh auth login
echo  and run this file again - it will upload by itself.)
start "" "%~dp0work"
pause
exit /b

:failed
echo.
echo Something went wrong - see the messages above.
pause
exit /b 1
