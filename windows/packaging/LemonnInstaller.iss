; Inno Setup script for Universal Windows 10 & 11 installer (x64, ARM64, x86)
#ifndef AppArch
  #define AppArch "x64"
#endif

[Setup]
AppId={{8F65E9F1-4D88-4A5E-9A23-4C1B2A9E7D01}
AppName=Lemonn
AppVersion=1.0.0
AppPublisher=Jyothi Raditya C
AppCopyright=Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
DefaultDirName={autopf}\Lemonn
DefaultGroupName=Lemonn
OutputDir=..\dist
OutputBaseFilename=LemonnSetup-{#AppArch}
SetupIconFile=..\assets\AppIcon.ico
UninstallDisplayIcon={app}\Lemonn.exe
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
PrivilegesRequiredOverridesAllowed=dialog
MinVersion=10.0

[Tasks]
Name: "desktopicon"; Description: "Create a Desktop shortcut"; Flags: unchecked
Name: "sendto"; Description: "Add 'Send to Lemonn' in File Explorer right-click menu"; Flags: checkedonce
Name: "startup"; Description: "Launch Lemonn automatically at Windows login"; Flags: unchecked

[Files]
Source: "..\dist\Lemonn.exe"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\Lemonn"; Filename: "{app}\Lemonn.exe"
Name: "{autodesktop}\Lemonn"; Filename: "{app}\Lemonn.exe"; Tasks: desktopicon
Name: "{usersendto}\Lemonn"; Filename: "{app}\Lemonn.exe"; Tasks: sendto

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "Lemonn"; ValueData: """{app}\Lemonn.exe"""; Flags: uninsdeletevalue; Tasks: startup

[Run]
Filename: "{app}\Lemonn.exe"; Description: "Launch Lemonn"; Flags: nowait postinstall skipifsilent
