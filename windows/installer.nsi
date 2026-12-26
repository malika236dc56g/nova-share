; Nova Share - standard Windows installer (like other apps)
!include "MUI2.nsh"
!include "FileFunc.nsh"

Name "Nova Share"
OutFile "NovaShare-Setup.exe"
Unicode True
InstallDir "$PROGRAMFILES64\Nova Share"
InstallDirRegKey HKLM "Software\Nova Share" "InstallDir"
RequestExecutionLevel admin
SetCompressor /SOLID lzma
BrandingText "Nova Share"
VIProductVersion "1.2.0.0"
VIAddVersionKey "ProductName" "Nova Share"
VIAddVersionKey "CompanyName" "Nova Share"
VIAddVersionKey "FileDescription" "Nova Share Setup - send and receive files without internet"
VIAddVersionKey "FileVersion" "1.2.0.0"
VIAddVersionKey "ProductVersion" "1.2.0.0"

!define MUI_ICON "novashare.ico"
!define MUI_UNICON "novashare.ico"
!define MUI_ABORTWARNING
!define MUI_FINISHPAGE_RUN "$INSTDIR\NovaShare.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Open Nova Share now"
!define MUI_FINISHPAGE_LINK "Nova Share on GitHub"
!define MUI_FINISHPAGE_LINK_LOCATION "https://github.com/malika236dc56g/nova-share"

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_UNPAGE_FINISH

!insertmacro MUI_LANGUAGE "English"

Section "Install"
  SetRegView 64
  SetOutPath "$INSTDIR"
  File "NovaShare.exe"
  File "novashare.ico"

  ; Shortcuts with the app icon
  CreateShortcut "$DESKTOP\Nova Share.lnk" "$INSTDIR\NovaShare.exe" "" "$INSTDIR\novashare.ico" 0 SW_SHOWNORMAL "" "Nova Share - send and receive files"
  CreateDirectory "$SMPROGRAMS\Nova Share"
  CreateShortcut "$SMPROGRAMS\Nova Share\Nova Share.lnk" "$INSTDIR\NovaShare.exe" "" "$INSTDIR\novashare.ico" 0 SW_SHOWNORMAL "" "Nova Share - send and receive files"
  CreateShortcut "$SMPROGRAMS\Nova Share\Uninstall Nova Share.lnk" "$INSTDIR\Uninstall.exe" "" "$INSTDIR\novashare.ico"

  ; Allow Nova Share through Windows Firewall so nearby devices are found
  nsExec::ExecToLog 'netsh advfirewall firewall add rule name="Nova Share" dir=in action=allow program="$INSTDIR\NovaShare.exe" enable=yes profile=any'
  nsExec::ExecToLog 'netsh advfirewall firewall add rule name="Nova Share UDP" dir=in action=allow protocol=UDP localport=8898 enable=yes profile=any'
  nsExec::ExecToLog 'netsh advfirewall firewall add rule name="Nova Share TCP" dir=in action=allow protocol=TCP localport=8899 enable=yes profile=any'

  WriteUninstaller "$INSTDIR\Uninstall.exe"

  ; Register in Windows Settings > Apps (like every normal app)
  WriteRegStr HKLM "Software\Nova Share" "InstallDir" "$INSTDIR"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "DisplayName" "Nova Share"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "DisplayIcon" "$INSTDIR\novashare.ico"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "DisplayVersion" "1.2.0"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "Publisher" "Nova Share"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "InstallLocation" "$INSTDIR"
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "URLInfoAbout" "https://github.com/malika236dc56g/nova-share"
  WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "NoModify" 1
  WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "NoRepair" 1
  ${GetSize} "$INSTDIR" "/S=0K" $0 $1 $2
  IntFmt $0 "0x%08X" $0
  WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share" "EstimatedSize" "$0"
SectionEnd

Section "Uninstall"
  SetRegView 64
  nsExec::ExecToLog 'netsh advfirewall firewall delete rule name="Nova Share"'
  nsExec::ExecToLog 'netsh advfirewall firewall delete rule name="Nova Share UDP"'
  nsExec::ExecToLog 'netsh advfirewall firewall delete rule name="Nova Share TCP"'
  Delete "$INSTDIR\NovaShare.exe"
  Delete "$INSTDIR\novashare.ico"
  Delete "$INSTDIR\Uninstall.exe"
  Delete "$DESKTOP\Nova Share.lnk"
  RMDir /r "$SMPROGRAMS\Nova Share"
  RMDir "$INSTDIR"
  DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\Nova Share"
  DeleteRegKey HKLM "Software\Nova Share"
SectionEnd
