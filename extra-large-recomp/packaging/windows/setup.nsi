Unicode true
RequestExecutionLevel user
SetCompressor /SOLID lzma
SetCompressorDictSize 16
!include "MUI2.nsh"
!include "x64.nsh"
!include "WinVer.nsh"
!define PRODUCT "Shrek Extra Large Recompiled"
!define VERSION "1.0.0"
VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=1033 "ProductName" "${PRODUCT}"
VIAddVersionKey /LANG=1033 "ProductVersion" "${VERSION}"
VIAddVersionKey /LANG=1033 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1033 "FileDescription" "${PRODUCT} - Windows x64 Installer"
VIAddVersionKey /LANG=1033 "LegalCopyright" "Unofficial fan project. Shrek Extra Large (c) 2002 TDK Mediactive, Inc."
!define KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\ShrekExtraLarge"
!define SCRIPT "extra-large-recomp\launcher\launcher.py"
Name "${PRODUCT}"
OutFile "Launcher.exe"
InstallDir "$LOCALAPPDATA\Programs\ShrekXL"
BrandingText "${PRODUCT} ${VERSION}"
!define MUI_ICON "app\Shrek.ico"
!define MUI_UNICON "app\Shrek.ico"
!define MUI_WELCOMEPAGE_TITLE "Install Shrek Extra Large Recompiled"
!define MUI_WELCOMEPAGE_TEXT "Setup includes the launcher and all tools needed to prepare the game offline.$\r$\n$\r$\nAfter setup, drop your own USA or European GameCube image onto the launcher. Keep your image available for play."
!define MUI_FINISHPAGE_RUN
!define MUI_FINISHPAGE_RUN_FUNCTION OpenLauncher
!define MUI_FINISHPAGE_RUN_TEXT "Open the launcher"
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

Function OpenLauncher
  Exec '"$INSTDIR\python\pythonw.exe" -X utf8 -B "$INSTDIR\${SCRIPT}"'
FunctionEnd

Function .onInit
  ${IfNot} ${RunningX64}
  ${OrIfNot} ${AtLeastWin10}
    MessageBox MB_ICONSTOP "Windows 10 or later (64-bit) is required." /SD IDOK
    Abort
  ${EndIf}
FunctionEnd

Section
  SetShellVarContext current
  SetOutPath "$INSTDIR"
  File /r "app\*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$DESKTOP\${PRODUCT}.lnk" "$INSTDIR\python\pythonw.exe" '-X utf8 -B "$INSTDIR\${SCRIPT}"' "$INSTDIR\Shrek.ico"
  CreateShortcut "$SMPROGRAMS\${PRODUCT}.lnk" "$INSTDIR\python\pythonw.exe" '-X utf8 -B "$INSTDIR\${SCRIPT}"' "$INSTDIR\Shrek.ico"
  WriteRegStr HKCU "${KEY}" "DisplayName" "${PRODUCT}"
  WriteRegStr HKCU "${KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${KEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${KEY}" "DisplayIcon" "$INSTDIR\Shrek.ico"
  WriteRegStr HKCU "${KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegDWORD HKCU "${KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${KEY}" "NoRepair" 1
SectionEnd

Section "Uninstall"
  SetShellVarContext current
  ReadRegStr $0 HKCU "${KEY}" "InstallLocation"
  StrCmp $0 $INSTDIR +2
    Abort
  Delete "$DESKTOP\${PRODUCT}.lnk"
  Delete "$SMPROGRAMS\${PRODUCT}.lnk"
  !include "files.nsh"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  DeleteRegKey HKCU "${KEY}"
SectionEnd
