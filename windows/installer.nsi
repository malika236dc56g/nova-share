Name "Nova Share"
OutFile "NovaShare-Setup.exe"
InstallDir "$PROGRAMFILES64\Nova Share"
RequestExecutionLevel admin
Page directory
Page instfiles
Section "Install"
  SetOutPath "$INSTDIR"
  File "NovaShare.exe"
  CreateShortcut "$DESKTOP\Nova Share.lnk" "$INSTDIR\NovaShare.exe"
  CreateDirectory "$SMPROGRAMS\Nova Share"
  CreateShortcut "$SMPROGRAMS\Nova Share\Nova Share.lnk" "$INSTDIR\NovaShare.exe"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
SectionEnd
Section "Uninstall"
  Delete "$INSTDIR\NovaShare.exe"
  Delete "$INSTDIR\Uninstall.exe"
  Delete "$DESKTOP\Nova Share.lnk"
  RMDir /r "$SMPROGRAMS\Nova Share"
  RMDir "$INSTDIR"
SectionEnd
