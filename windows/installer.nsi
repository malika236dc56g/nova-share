Name "Nova Share"
OutFile "NovaShare-Setup.exe"
InstallDir "$PROGRAMFILES64\Nova Share"
RequestExecutionLevel admin
Page directory
Page instfiles
Section "Install"
  SetOutPath "$INSTDIR"
  File "NovaShare.exe"
  CreateShortcut "$DESKTOP\Nova Share.lnk" "$INSTDIR\NovaShare.exe" "" "$INSTDIR\NovaShare.exe" 0 SW_SHOWNORMAL "" "Nova Share - send and receive files"
  ; Allow Nova Share through Windows Firewall so nearby devices are found
  nsExec::ExecToLog 'netsh advfirewall firewall add rule name="Nova Share" dir=in action=allow program="$INSTDIR\NovaShare.exe" enable=yes profile=any'
  nsExec::ExecToLog 'netsh advfirewall firewall add rule name="Nova Share UDP" dir=in action=allow protocol=UDP localport=8898 enable=yes profile=any'
  nsExec::ExecToLog 'netsh advfirewall firewall add rule name="Nova Share TCP" dir=in action=allow protocol=TCP localport=8899 enable=yes profile=any' 
  CreateDirectory "$SMPROGRAMS\Nova Share"
  CreateShortcut "$SMPROGRAMS\Nova Share\Nova Share.lnk" "$INSTDIR\NovaShare.exe"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
SectionEnd
Section "Uninstall"
  nsExec::ExecToLog 'netsh advfirewall firewall delete rule name="Nova Share"'
  nsExec::ExecToLog 'netsh advfirewall firewall delete rule name="Nova Share UDP"'
  nsExec::ExecToLog 'netsh advfirewall firewall delete rule name="Nova Share TCP"'
  Delete "$INSTDIR\NovaShare.exe"
  Delete "$INSTDIR\Uninstall.exe"
  Delete "$DESKTOP\Nova Share.lnk"
  RMDir /r "$SMPROGRAMS\Nova Share"
  RMDir "$INSTDIR"
SectionEnd
