@echo off
setlocal
set "PYTHONUTF8=1"
if not defined SHREK_HOME set "SHREK_HOME=%LOCALAPPDATA%\ShrekExtraLarge"
if not defined VSCMD_VER if exist "%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" (
  for /f "usebackq delims=" %%i in (`"%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do call "%%i\Common7\Tools\VsDevCmd.bat" -arch=x64 -no_logo
)
if exist "%~dp0extra-large-recomp\.venv\Scripts\python.exe" (
  "%~dp0extra-large-recomp\.venv\Scripts\python.exe" -B "%~dp0bootstrap.py" %*
) else (
  where py.exe >nul 2>nul
  if errorlevel 1 (python -B "%~dp0bootstrap.py" %*) else (py -3 -B "%~dp0bootstrap.py" %*)
)
if errorlevel 1 (
  echo Setup failed. See README.md.
  if "%~1"=="" pause
  exit /b 1
)
