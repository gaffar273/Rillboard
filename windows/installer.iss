; Rillboard setup wizard. Built by windows/installer.ps1 after build.ps1 and package.ps1.
; Installs per user into the folder used by the earlier install.ps1, so an existing
; installation is upgraded in place. Boards and history live in a separate profile
; (%LOCALAPPDATA%\CraftSketchDesktop) that setup and uninstall never touch.

#ifndef AppVersion
  #error Pass /DAppVersion=x.y.z
#endif
#define DistDir "..\dist"

[Setup]
AppId={{6F2B7C1E-4E8A-4C55-9B3D-2A7F1E9C5D40}
AppName=Rillboard
AppVersion={#AppVersion}
AppVerName=Rillboard {#AppVersion}
AppPublisher=AGS Labs
AppPublisherURL=https://agslabs.tech/product/rillboard
AppSupportURL=https://github.com/gaffar273/Rillboard
AppUpdatesURL=https://agslabs.tech/product/rillboard
AppComments=Independent offline whiteboard with optional live teaching
VersionInfoVersion={#AppVersion}
VersionInfoProductName=Rillboard
VersionInfoDescription=Rillboard Setup
DefaultDirName={localappdata}\Programs\CraftSketchDesktop
DisableDirPage=auto
DisableProgramGroupPage=yes
DisableWelcomePage=no
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
WizardStyle=modern
SetupIconFile=icon.ico
UninstallDisplayIcon={app}\Rillboard.exe
UninstallDisplayName=Rillboard
LicenseFile=..\LICENSE
CloseApplications=yes
RestartApplications=no
Compression=lzma2/max
SolidCompression=yes
OutputDir={#DistDir}
OutputBaseFilename=Rillboard-Setup

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &desktop shortcut"; GroupDescription: "Shortcuts:"

[Files]
Source: "{#DistDir}\Rillboard.exe"; DestDir: "{app}"; Flags: ignoreversion
; Earlier integrations open the app by its original name; keep that copy current.
Source: "{#DistDir}\Rillboard.exe"; DestDir: "{app}"; DestName: "Excalidraw Desktop.exe"; Flags: ignoreversion; Check: LegacyCopyExists
Source: "{#DistDir}\README.md"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#DistDir}\TEACHER.md"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#DistDir}\Connect Teacher.cmd"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#DistDir}\LICENSE"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#DistDir}\THIRD-PARTY-NOTICES.txt"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#DistDir}\teacher-bridge\*"; DestDir: "{app}\teacher-bridge"; Excludes: "launcher.json"; Flags: ignoreversion recursesubdirs

[InstallDelete]
; The script installer is replaced by this wizard and the uninstaller.
Type: files; Name: "{app}\Install Drawing.cmd"
Type: files; Name: "{app}\install.ps1"

[Icons]
Name: "{autoprograms}\Rillboard"; Filename: "{app}\Rillboard.exe"; WorkingDir: "{app}"; Comment: "Independent whiteboard with optional live teaching"
Name: "{autodesktop}\Rillboard"; Filename: "{app}\Rillboard.exe"; WorkingDir: "{app}"; Comment: "Independent whiteboard with optional live teaching"; Tasks: desktopicon

[Run]
Filename: "{app}\Rillboard.exe"; Description: "Launch Rillboard"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
Type: files; Name: "{app}\Excalidraw Desktop.exe"
Type: files; Name: "{app}\teacher-bridge\launcher.json"
Type: dirifempty; Name: "{app}\teacher-bridge"
Type: dirifempty; Name: "{app}"

[Code]
function LegacyCopyExists: Boolean;
begin
  Result := FileExists(ExpandConstant('{app}\Excalidraw Desktop.exe'));
end;

function WebView2Installed: Boolean;
var
  Version: String;
begin
  Result :=
    (RegQueryStringValue(HKLM, 'SOFTWARE\WOW6432Node\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}', 'pv', Version) and (Version <> '') and (Version <> '0.0.0.0')) or
    (RegQueryStringValue(HKCU, 'Software\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}', 'pv', Version) and (Version <> '') and (Version <> '0.0.0.0'));
end;

function DotNet48Installed: Boolean;
var
  Release: Cardinal;
begin
  Result := RegQueryDWordValue(HKLM, 'SOFTWARE\Microsoft\NET Framework Setup\NDP\v4\Full', 'Release', Release) and (Release >= 528040);
end;

function InitializeSetup: Boolean;
var
  Missing: String;
begin
  Result := True;
  Missing := '';
  if not DotNet48Installed then Missing := Missing + #13#10 + '  - .NET Framework 4.8';
  if not WebView2Installed then Missing := Missing + #13#10 + '  - Microsoft Edge WebView2 Runtime';
  if (Missing <> '') and not WizardSilent then
    Result := MsgBox('Rillboard needs these Windows components, which were not found:' + Missing + #13#10#13#10 +
      'You can install them from Microsoft after setup. Continue installing Rillboard?', mbConfirmation, MB_YESNO) = IDYES;
end;
