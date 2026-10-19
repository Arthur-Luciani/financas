; Instalador de um app do Domus (ADR-0025, itens 6, 7 e 11). Inno Setup 6.3+ (ExecAndLogOutput).
; Montado pelo installer\build.ps1, que gera os #define do app a partir do deploy\app.json (o arquivo
; Defines) e junta o payload: a pasta da versão (PackageDir), o WinSW e a bandeja (PayloadDir).
; Este arquivo só monta as telas e repassa parâmetros; a lógica fica no motor (deploy\setup.ps1 e
; deploy\DomusDeploy.psm1). Nada aqui cita o app: tudo vem dos #define.
;
; Linha de comando (além das do Inno):
;   /SIMULATEFAILURE      na atualização, força a volta para a versão anterior (teste da volta)
;   /ROOT=, /DATAROOT=, /SERVICEID=, /PORT=   ensaio numa instalação paralela (a porta de ensaio)
;   /USERPROFILE=<pasta>  o perfil de onde vêm os dados (padrão: o de quem abriu o instalador)
;   /SKIPTAILSCALE        não mexe no Tailscale
;   /NOTRAY               não abre o ícone da bandeja no fim (a atualização pelo app, como SYSTEM)
;   /RESULTFILE=<arq>     grava "ok|<versão>" ou "erro|<motivo>" (a atualização pelo app, I3)
; A tela "Atualizar pelo app" (opcional) grava o token fino do GitHub em <dados>\atualizacao.properties,
; que herda a ACL de dados (só o serviço e os administradores leem).
; Na falha, o instalador termina com código de saída 1 (útil com /VERYSILENT).

#ifndef Defines
  #error Defina Defines (o arquivo de #define gerado pelo installer\build.ps1)
#endif
#include Defines

[Setup]
AppId={{{#AppGuid}}{code:AppIdSuffix}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=Domus
DefaultDirName={code:GetRoot}
DisableDirPage=yes
DisableProgramGroupPage=yes
DisableReadyPage=no
DirExistsWarning=no
UsePreviousAppDir=no
UsePreviousLanguage=no
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputBaseFilename={#AppName}-Setup-v{#AppVersion}
SetupIconFile={#AppIcon}
UninstallDisplayIcon={app}\{#AppExe}
UninstallDisplayName={code:GroupName}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
CloseApplications=no
SetupLogging=yes

[Languages]
Name: "brazilianportuguese"; MessagesFile: "compiler:Languages\BrazilianPortuguese.isl"

[Messages]
brazilianportuguese.WelcomeLabel2=Vamos instalar o {#AppName} {#AppVersion} neste PC.%n%nEle roda como um serviço do Windows: sobe com o PC, mesmo sem login, e fica num ícone perto do relógio. Pelo Tailscale, abre também no celular.%n%nO mesmo instalador atualiza uma versão que já esteja instalada.
brazilianportuguese.ReadyLabel1=Tudo pronto para começar.
brazilianportuguese.ReadyLabel2b=Confira o que vai ser feito e clique em Instalar.

[Files]
; o motor e o manifesto, de onde a atualização e o desinstalador rodam depois
Source: "..\deploy\setup.ps1"; DestDir: "{app}\setup"; Flags: ignoreversion
Source: "..\deploy\DomusDeploy.psm1"; DestDir: "{app}\setup"; Flags: ignoreversion
Source: "..\deploy\app.json"; DestDir: "{app}\setup"; Flags: ignoreversion
#if AppShortcutScript != ""
; o script do atalho extra do manifesto (atalhosExtras), que roda como o usuário
Source: "..\deploy\{#AppShortcutScript}"; DestDir: "{app}\setup"; Flags: ignoreversion
#endif
; a bandeja (installer\tray, compilada com o nome e o ícone do app); na raiz, porque em setup\ já
; está o WinSW com o nome do serviço, e o Windows não distingue maiúsculas
Source: "{#PayloadDir}\{#AppExe}"; DestDir: "{app}"; Flags: ignoreversion
; a versão e o WinSW vão para a pasta temporária: o motor copia para versoes\ e setup\
Source: "{#PackageDir}\*"; DestDir: "{tmp}\{#AppId}-v{#AppVersion}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#PayloadDir}\WinSW-x64.exe"; DestDir: "{tmp}"; Flags: ignoreversion
; cópias para a conferência antes de instalar (extraídas em {tmp})
Source: "..\deploy\setup.ps1"; Flags: dontcopy
Source: "..\deploy\DomusDeploy.psm1"; Flags: dontcopy
Source: "..\deploy\app.json"; Flags: dontcopy

[Icons]
; Menu Iniciar: abre o navegador (e põe o ícone na bandeja, se não estiver)
Name: "{autoprograms}\{code:GroupName}"; Filename: "{app}\{#AppExe}"; Parameters: "--registro ""{code:GetRegistration}"" --open"; Comment: "Abre o {#AppName} no navegador"
#if AppShortcutScript != ""
; o atalho extra do manifesto: roda o script como o usuário (nunca como o serviço)
Name: "{autoprograms}\{#AppShortcutName}"; Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; Parameters: "-NoProfile -ExecutionPolicy Bypass -File ""{app}\setup\{#AppShortcutScript}"""; IconFilename: "{app}\{#AppExe}"; Comment: "{#AppShortcutName}"
#endif

[Registry]
; no login de qualquer usuário, só o ícone da bandeja
Root: HKLM; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "{code:GroupName}"; ValueData: """{app}\{#AppExe}"" --registro ""{code:GetRegistration}"""; Flags: uninsdeletevalue

[UninstallDelete]
; o motor desinstala com -KeepRoot (o desinstalador roda de dentro da pasta); o resto sai aqui
Type: filesandordirs; Name: "{app}"
Type: dirifempty; Name: "{app}\.."

[Code]
var
  DataPage: TInputOptionWizardPage;
  OtherDirPage: TInputDirWizardPage;
  TailscalePage: TWizardPage;
  TokenPage: TInputQueryWizardPage;
  TokenLink: TNewStaticText;
  TokenSaved: Boolean;
  TsStatus: TNewStaticText;
  TsAction, TsRefresh, TsPanel: TNewButton;
  OpenButton: TNewButton;
  { Resultado do motor (linhas ##RESULT). }
  Installed, InstalledVersion, ServiceState, CheckPort, PortUse, CheckDataRoot, Registration: String;
  InstalledTailnet, TsState, TsHost, ServeState: String;
  DataSource, DataFound, DataMB, DataFile, HasData, HasToken: String;
  TsAuthUrl, TsExe, TsUnattended: String;
  UnattendedFailed: Boolean;
  ResultUrl, ResultTailnet, ResultVersion, ResultDataKept, ResultSizeKb, ErrorText, LastStep: String;
  { Progresso: a etapa ("Etapa 3 de 7: …") e o avanço de 0 a 1000. }
  StageText: String;
  ProgressValue: Integer;
  UserProfileDir: String;
  OptFound, OptOther, OptEmpty: Integer;
  ChoseNoPhone, Installing, Succeeded: Boolean;

{ --- linha de comando ------------------------------------------------------------ }

function Param(const Name: String): String;
begin
  Result := Trim(ExpandConstant('{param:' + Name + '|}'));
end;

function HasFlag(const Name: String): Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 1 to ParamCount do
    if CompareText(ParamStr(I), '/' + Name) = 0 then
      Result := True;
end;

function GetRoot(Param: String): String;
begin
  Result := ExpandConstant('{param:ROOT|}');
  if Result = '' then
    Result := ExpandConstant('{autopf}\Domus\{#AppName}');
end;

function ServiceId: String;
begin
  Result := Param('SERVICEID');
  if Result = '' then
    Result := '{#AppService}';
end;

function IsTrial: Boolean;
begin
  Result := CompareText(ServiceId, '{#AppService}') <> 0;
end;

function GroupName(Param: String): String;
begin
  if IsTrial then
    Result := '{#AppName} (' + ServiceId + ')'
  else
    Result := '{#AppName}';
end;

function AppIdSuffix(Param: String): String;
begin
  { Um ensaio com outro serviço não reaproveita o registro da instalação real. }
  if IsTrial then
    Result := '-' + ServiceId
  else
    Result := '';
end;

function GetRegistration(Param: String): String;
begin
  Result := Registration;
end;

function SkipTailscale: Boolean;
begin
  Result := HasFlag('SKIPTAILSCALE') or ChoseNoPhone;
end;

function IsUpdate: Boolean;
begin
  Result := (CompareText(Installed, 'True') = 0) and (ServiceState <> '') and (ServiceState <> 'ausente');
end;

{ --- motor (deploy\setup.ps1) ----------------------------------------------------- }

function PowerShellExe: String;
begin
  Result := ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe');
end;

{ Argumento entre aspas: uma barra no fim (ex.: "D:\") escaparia a aspa. }
function Quote(const S: String): String;
begin
  Result := S;
  if (Result <> '') and (Result[Length(Result)] = '\') then
    Result := Result + '\';
  Result := '"' + Result + '"';
end;

function EngineParams(const Script, Mode, Extra: String): String;
begin
  Result := '-NoProfile -NonInteractive -ExecutionPolicy Bypass -File ' + Quote(Script) + ' -Mode ' + Mode +
    ' -Root ' + Quote(GetRoot('')) + ' -ServiceId ' + Quote(ServiceId);
  if Param('DATAROOT') <> '' then
    Result := Result + ' -DataRoot ' + Quote(Param('DATAROOT'));
  if Param('PORT') <> '' then
    Result := Result + ' -Port ' + IntToStr(StrToIntDef(Param('PORT'), 0));
  if UserProfileDir <> '' then
    Result := Result + ' -UserProfile ' + Quote(UserProfileDir);
  if SkipTailscale then
    Result := Result + ' -SkipTailscale';
  if Extra <> '' then
    Result := Result + ' ' + Extra;
end;

procedure HandleLine(const S: String);
var
  Line, Key, Value: String;
  P: Integer;
begin
  Line := Trim(S);
  if Pos('##RESULT ', Line) = 1 then
  begin
    Line := Copy(Line, 10, Length(Line));
    P := Pos('=', Line);
    if P = 0 then Exit;
    Key := Copy(Line, 1, P - 1);
    Value := Copy(Line, P + 1, Length(Line));
    if Key = 'installed' then Installed := Value
    else if Key = 'service' then ServiceState := Value
    else if Key = 'port' then CheckPort := Value
    else if Key = 'portuse' then PortUse := Value
    else if Key = 'dataroot' then CheckDataRoot := Value
    else if Key = 'registration' then Registration := Value
    else if Key = 'tailscale' then TsState := Value
    else if Key = 'host' then TsHost := Value
    else if Key = 'serve' then ServeState := Value
    else if Key = 'datasource' then DataSource := Value
    else if Key = 'datafound' then DataFound := Value
    else if Key = 'datamb' then DataMB := Value
    else if Key = 'datafile' then DataFile := Value
    else if Key = 'authurl' then TsAuthUrl := Value
    else if Key = 'tailscaleexe' then TsExe := Value
    else if Key = 'unattended' then TsUnattended := Value
    else if Key = 'hasdata' then HasData := Value
    else if Key = 'hastoken' then HasToken := Value
    else if Key = 'url' then ResultUrl := Value
    else if Key = 'datakept' then ResultDataKept := Value
    else if Key = 'sizekb' then ResultSizeKb := Value
    { o Check diz o que está instalado; a instalação, o que ficou }
    else if (Key = 'version') and Installing then ResultVersion := Value
    else if Key = 'version' then InstalledVersion := Value
    else if (Key = 'tailnet') and Installing then ResultTailnet := Value
    else if Key = 'tailnet' then InstalledTailnet := Value;
  end
  else if Pos('##STAGE ', Line) = 1 then
    StageText := Copy(Line, 9, Length(Line))
  else if Pos('##PROGRESS ', Line) = 1 then
    ProgressValue := StrToIntDef(Copy(Line, 12, Length(Line)), ProgressValue)
  else if Pos('##ERROR ', Line) = 1 then
    ErrorText := Copy(Line, 9, Length(Line))
  else if Pos('==> ', Line) = 1 then
    LastStep := Copy(Line, 5, Length(Line));
end;

function TempEngine: String;
begin
  ExtractTemporaryFile('setup.ps1');
  ExtractTemporaryFile('DomusDeploy.psm1');
  ExtractTemporaryFile('app.json');
  Result := ExpandConstant('{tmp}\setup.ps1');
end;

{ Um modo rápido do motor (Check, Tailscale), lendo as linhas ##RESULT. }
function RunEngineQuick(const Mode: String): Boolean;
var
  Output: TExecOutput;
  ResultCode, I: Integer;
begin
  ErrorText := '';
  Result := ExecAndCaptureOutput(PowerShellExe, EngineParams(TempEngine, Mode, ''), '', SW_HIDE,
    ewWaitUntilTerminated, ResultCode, Output) and (ResultCode = 0);
  for I := 0 to GetArrayLength(Output.StdOut) - 1 do
  begin
    Log(Output.StdOut[I]);
    HandleLine(Output.StdOut[I]);
  end;
  if (not Result) and (ErrorText = '') then
    ErrorText := 'o motor terminou com código ' + IntToStr(ResultCode) + '.';
end;

{ Instalação e atualização: a etapa numerada em cima, o detalhe embaixo e a barra com o avanço. }
procedure OnEngineLog(const S: String; const Error, FirstLine: Boolean);
var
  Line: String;
begin
  Log(S);
  HandleLine(S);
  Line := Trim(S);
  if StageText <> '' then
    WizardForm.StatusLabel.Caption := StageText
  else
    WizardForm.StatusLabel.Caption := LastStep;
  if Pos('==> ', Line) = 1 then
    WizardForm.FilenameLabel.Caption := LastStep
  else if (Line <> '') and (Pos('##', Line) <> 1) then
    WizardForm.FilenameLabel.Caption := Line;
  WizardForm.ProgressGauge.Position := ProgressValue;
end;

{ O perfil de quem abriu o instalador (o elevado pode ser de outro administrador); /USERPROFILE= força. }
function OriginalUserProfile: String;
var
  Path: String;
  Lines: TArrayOfString;
  Code: Integer;
begin
  Result := Param('USERPROFILE');
  if Result <> '' then Exit;
  Path := ExpandConstant('{tmp}\perfil.txt');
  if ExecAsOriginalUser(PowerShellExe, '-NoProfile -NonInteractive -Command "[IO.File]::WriteAllText(''' + Path +
    ''', $env:USERPROFILE, (New-Object Text.UTF8Encoding $true))"', '', SW_HIDE, ewWaitUntilTerminated, Code) and
    LoadStringsFromFile(Path, Lines) and (GetArrayLength(Lines) > 0) then
    Result := Trim(Lines[0]);
  if Result = '' then
    Result := ExpandConstant('{%USERPROFILE}');
end;

{ --- versões ------------------------------------------------------------------------ }

{ -1, 0 ou 1, comparando X.Y.Z número a número. }
function CompareVersions(A, B: String): Integer;
var
  I, PA, PB, NA, NB: Integer;
begin
  Result := 0;
  for I := 1 to 3 do
  begin
    PA := Pos('.', A);
    PB := Pos('.', B);
    if PA = 0 then begin NA := StrToIntDef(A, 0); A := ''; end
    else begin NA := StrToIntDef(Copy(A, 1, PA - 1), 0); A := Copy(A, PA + 1, Length(A)); end;
    if PB = 0 then begin NB := StrToIntDef(B, 0); B := ''; end
    else begin NB := StrToIntDef(Copy(B, 1, PB - 1), 0); B := Copy(B, PB + 1, Length(B)); end;
    if NA < NB then begin Result := -1; Exit; end;
    if NA > NB then begin Result := 1; Exit; end;
  end;
end;

{ --- resultado para quem chamou em silêncio (I3) ------------------------------------- }

procedure WriteResultFile;
var
  Path: String;
  Lines: TArrayOfString;
begin
  Path := Param('RESULTFILE');
  if Path = '' then Exit;
  SetArrayLength(Lines, 1);
  if Succeeded then
    Lines[0] := 'ok|' + ResultVersion
  else
    Lines[0] := 'erro|' + ErrorText;
  SaveStringsToUTF8File(Path, Lines, False);
end;

{ --- antes das telas: porta e versão -------------------------------------------------- }

function InitializeSetup: Boolean;
begin
  Result := False;
  Succeeded := False;
  if (Param('ROOT') <> '') and (RemoveBackslash(Param('ROOT')) = RemoveBackslash(ExtractFileDrive(Param('ROOT')))) then
    ErrorText := '/ROOT= precisa ser uma pasta, não a raiz de um drive.'
  else
  begin
    UserProfileDir := OriginalUserProfile;
    if not RunEngineQuick('Check') then
      ErrorText := 'não foi possível conferir este PC: ' + ErrorText
    else if (not IsUpdate) and (PortUse <> '') then
      { a porta é a do app no Domus; ocupada, o instalador para e diz quem a usa }
      ErrorText := PortUse
    else if IsUpdate and (CompareVersions('{#AppVersion}', InstalledVersion) = 0) then
      ErrorText := 'o {#AppName} {#AppVersion} já está instalado e no ar.'
    else if IsUpdate and (CompareVersions('{#AppVersion}', InstalledVersion) < 0) then
      ErrorText := 'o {#AppName} instalado (' + InstalledVersion + ') é mais novo que este instalador ({#AppVersion}).'
    else
      Result := True;
  end;
  if not Result then
  begin
    SuppressibleMsgBox('Não dá para instalar: ' + ErrorText, mbError, MB_OK, IDOK);
    WriteResultFile;
  end;
end;

{ --- Tailscale ---------------------------------------------------------------------- }

procedure UpdateTailscalePage;
begin
  TsAction.Visible := True;
  TsPanel.Visible := False;
  if TsState = 'missing' then
  begin
    TsStatus.Caption := 'O Tailscale não está instalado. Ele dá ao {#AppName} um endereço HTTPS para abrir no celular, de casa ou da rua, sem abrir portas no roteador.';
    TsAction.Caption := 'Instalar';
  end
  else if (TsState = 'needslogin') or (TsState = 'stopped') then
  begin
    TsStatus.Caption := 'O Tailscale está instalado, mas não está conectado. Clique em Entrar, faça o login no navegador e depois em Verificar de novo.';
    TsAction.Caption := 'Entrar';
  end
  else if TsState = 'nohttps' then
  begin
    TsStatus.Caption := 'Falta ligar os certificados HTTPS do seu tailnet: no painel do Tailscale, em DNS, ative "HTTPS Certificates". Depois clique em Verificar de novo.';
    TsAction.Visible := False;
    TsPanel.Visible := True;
  end
  else if TsState = 'ready' then
  begin
    TsStatus.Caption := 'Tudo certo. No celular, o {#AppName} vai ficar em https://' + TsHost + ':' + CheckPort;
    TsAction.Visible := False;
  end
  else
  begin
    TsStatus.Caption := 'O Tailscale está iniciando. Aguarde alguns segundos e clique em Verificar de novo.';
    TsAction.Visible := False;
  end;
  if TsState = 'ready' then
    WizardForm.NextButton.Caption := SetupMessage(msgButtonNext)
  else
    WizardForm.NextButton.Caption := 'Continuar sem o celular';
end;

procedure RefreshTailscale;
begin
  WizardForm.NextButton.Enabled := False;
  TsStatus.Caption := 'Verificando o Tailscale…';
  { só o Tailscale: o Check inteiro (portas, dados) seria lento a cada clique }
  RunEngineQuick('Tailscale');
  UpdateTailscalePage;
  WizardForm.NextButton.Enabled := True;
end;

{ `tailscale up` como quem abriu o instalador (a conexão e o navegador são dele, não do administrador
  elevado) e o link de login no navegador dele. Se o Tailscale não conectar por aqui (por exemplo, com
  preferências que o `up` sem flags recusa), a pessoa conecta pelo ícone dele. }
procedure TailscaleLogin;
var
  ResultCode, I: Integer;
begin
  TsAuthUrl := '';
  if (TsExe = '') or not ExecAsOriginalUser(TsExe, 'up', '', SW_HIDE, ewNoWait, ResultCode) then
  begin
    SuppressibleMsgBox('Não consegui iniciar o Tailscale por aqui. Conecte pelo ícone do Tailscale, perto do relógio, ' +
      'e clique em Verificar de novo.', mbInformation, MB_OK, IDOK);
    Exit;
  end;
  for I := 1 to 8 do
  begin
    Sleep(1000);
    RunEngineQuick('Tailscale');
    if TsAuthUrl <> '' then
    begin
      ShellExecAsOriginalUser('open', TsAuthUrl, '', '', SW_SHOWNORMAL, ewNoWait, ResultCode);
      Exit;
    end;
    if (TsState = 'ready') or (TsState = 'nohttps') then Exit;
  end;
  SuppressibleMsgBox('O Tailscale não conectou por aqui. Conecte pelo ícone do Tailscale, perto do relógio (Log in ou ' +
    'Connect), e clique em Verificar de novo.', mbInformation, MB_OK, IDOK);
end;

procedure TsActionClick(Sender: TObject);
begin
  TsAction.Enabled := False;
  try
    if TsState = 'missing' then
    begin
      TsStatus.Caption := 'Baixando e instalando o Tailscale…';
      if not RunEngineQuick('TailscaleInstall') then
        SuppressibleMsgBox('Não foi possível instalar o Tailscale: ' + ErrorText, mbError, MB_OK, IDOK);
      { o caminho do tailscale.exe recém-instalado }
      RunEngineQuick('Tailscale');
    end
    else
    begin
      TsStatus.Caption := 'Abrindo o login do Tailscale no navegador…';
      TailscaleLogin;
    end;
    RefreshTailscale;
  finally
    TsAction.Enabled := True;
  end;
end;

procedure TsRefreshClick(Sender: TObject);
begin
  RefreshTailscale;
end;

procedure TsPanelClick(Sender: TObject);
var
  ErrorCode: Integer;
begin
  ShellExec('open', 'https://login.tailscale.com/admin/dns', '', '', SW_SHOWNORMAL, ewNoWait, ErrorCode);
end;

{ O endereço do celular que esta instalação vai ter ('' sem o Tailscale). }
function PhoneAddress: String;
begin
  Result := '';
  if SkipTailscale then
  begin
    if IsUpdate then Result := InstalledTailnet;
  end
  else if (TsState = 'ready') and ((ServeState = 'free') or (ServeState = 'ours')) then
    Result := 'https://' + TsHost + ':' + CheckPort
  else if IsUpdate then
    Result := InstalledTailnet;
end;

{ Com o celular ligado, o Tailscale precisa ficar conectado sem login: o serviço sobe sem ninguém
  logado, e o celular só o alcança se o Tailscale também estiver no ar (decisão do usuário, I2). }
function SetsUnattended: Boolean;
begin
  Result := (not SkipTailscale) and (TsState = 'ready') and (TsUnattended = 'no') and (TsExe <> '') and (PhoneAddress <> '');
end;

{ `tailscale set --unattended` como quem abriu o instalador (a conexão é dele); confere depois. }
procedure EnsureUnattended;
var
  ResultCode: Integer;
begin
  if not SetsUnattended then Exit;
  ExecAsOriginalUser(TsExe, 'set --unattended', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  RunEngineQuick('Tailscale');
  UnattendedFailed := TsUnattended <> 'yes';
  if UnattendedFailed then
    Log('O Unattended Mode do Tailscale não ligou (código ' + IntToStr(ResultCode) + ').');
end;

{ --- atualizar pelo app (I3) --------------------------------------------------------------- }

procedure TokenLinkClick(Sender: TObject);
var
  ErrorCode: Integer;
begin
  ShellExecAsOriginalUser('open', 'https://github.com/settings/personal-access-tokens/new', '', '', SW_SHOWNORMAL, ewNoWait, ErrorCode);
end;

{ O token colado na tela, em <dados>\atualizacao.properties (herda a ACL de dados). Vazio: fica o que já havia. }
procedure SaveToken;
var
  Token: String;
begin
  TokenSaved := False;
  if '{#AppRepository}' = '' then Exit;
  Token := Trim(TokenPage.Values[0]);
  if Token = '' then Exit;
  TokenSaved := SaveStringToFile(CheckDataRoot + '\dados\atualizacao.properties', 'githubToken=' + Token + #13#10, False);
  if not TokenSaved then
    Log('Não foi possível gravar o token em ' + CheckDataRoot + '\dados.');
end;

{ --- telas ---------------------------------------------------------------------------- }

procedure InitializeWizard;
var
  Index: Integer;
begin
  { Dados: só na primeira instalação, e se o destino ainda não tem banco. }
  DataPage := CreateInputOptionPage(wpWelcome, 'Seus dados', 'De onde vêm os dados do {#AppName} instalado.', '', True, False);
  Index := 0;
  OptFound := -1;
  if DataFound = 'yes' then
  begin
    DataPage.SubCaptionLabel.Caption := 'Encontrei os dados do {#AppName} em ' + DataSource + '. Eles são copiados e conferidos; ' +
      'os originais ficam guardados numa pasta ao lado e não são apagados.';
    DataPage.Add('Trazer de ' + DataSource + ' (' + DataMB + ' MB)');
    OptFound := Index;
    Index := Index + 1;
  end
  else
    DataPage.SubCaptionLabel.Caption := 'Não encontrei os dados do {#AppName} em ' + DataSource + '. Escolha a pasta onde eles estão, ou comece vazio.';
  DataPage.Add('Trazer de outra pasta…');
  OptOther := Index;
  DataPage.Add('Começar vazio');
  OptEmpty := Index + 1;
  if OptFound >= 0 then
    DataPage.SelectedValueIndex := OptFound
  else
    DataPage.SelectedValueIndex := OptEmpty;

  OtherDirPage := CreateInputDirPage(DataPage.ID, 'Pasta dos dados', 'Onde estão os dados do {#AppName} atual.',
    'Escolha a pasta que tem o banco do {#AppName}.', False, '');
  OtherDirPage.Add('');
  OtherDirPage.Values[0] := DataSource;

  TailscalePage := CreateCustomPage(OtherDirPage.ID, 'Celular (Tailscale)',
    'Acesso pelo celular, com HTTPS, sem abrir portas no roteador.');
  TsStatus := TNewStaticText.Create(TailscalePage);
  TsStatus.Parent := TailscalePage.Surface;
  TsStatus.WordWrap := True;
  TsStatus.AutoSize := False;
  TsStatus.Width := TailscalePage.SurfaceWidth;
  TsStatus.Height := ScaleY(72);
  TsAction := TNewButton.Create(TailscalePage);
  TsAction.Parent := TailscalePage.Surface;
  TsAction.Top := TsStatus.Top + TsStatus.Height + ScaleY(8);
  TsAction.Width := ScaleX(160);
  TsAction.Height := WizardForm.NextButton.Height;
  TsAction.OnClick := @TsActionClick;
  TsPanel := TNewButton.Create(TailscalePage);
  TsPanel.Parent := TailscalePage.Surface;
  TsPanel.Top := TsAction.Top;
  TsPanel.Width := ScaleX(160);
  TsPanel.Height := WizardForm.NextButton.Height;
  TsPanel.Caption := 'Abrir o painel';
  TsPanel.OnClick := @TsPanelClick;
  TsRefresh := TNewButton.Create(TailscalePage);
  TsRefresh.Parent := TailscalePage.Surface;
  TsRefresh.Top := TsAction.Top;
  TsRefresh.Left := TsAction.Left + TsAction.Width + ScaleX(8);
  TsRefresh.Width := ScaleX(160);
  TsRefresh.Height := WizardForm.NextButton.Height;
  TsRefresh.Caption := 'Verificar de novo';
  TsRefresh.OnClick := @TsRefreshClick;

  TokenPage := CreateInputQueryPage(TailscalePage.ID, 'Atualizar pelo app',
    'Avisar das versões novas e atualizar com um toque (opcional).',
    'As versões do {#AppName} ficam num repositório privado do GitHub ({#AppRepository}). Para o {#AppName} ' +
    'consultar e baixar, ele precisa de um token fino do GitHub: só o repositório {#AppRepository}, permissão ' +
    '"Contents: Read-only", a validade mais longa que o GitHub permitir. Sem token, tudo funciona; para ' +
    'atualizar, rode o instalador da versão nova.');
  TokenPage.Add('Token do GitHub (github_pat_…):', True);
  TokenLink := TNewStaticText.Create(TokenPage);
  TokenLink.Parent := TokenPage.Surface;
  TokenLink.Top := TokenPage.Edits[0].Top + TokenPage.Edits[0].Height + ScaleY(12);
  TokenLink.Caption := 'Criar um token no GitHub';
  TokenLink.Font.Style := [fsUnderline];
  TokenLink.Font.Color := clBlue;
  TokenLink.Cursor := crHand;
  TokenLink.OnClick := @TokenLinkClick;
end;

function ShouldSkipPage(PageID: Integer): Boolean;
begin
  Result := False;
  if PageID = DataPage.ID then
    Result := IsUpdate or (HasData = 'yes')
  else if PageID = OtherDirPage.ID then
    Result := IsUpdate or (HasData = 'yes') or (DataPage.SelectedValueIndex <> OptOther)
  else if PageID = TailscalePage.ID then
    { só aparece quando há o que fazer (instalar, entrar, ligar o HTTPS) }
    Result := HasFlag('SKIPTAILSCALE') or (TsState = 'ready')
  else if PageID = TokenPage.ID then
    Result := '{#AppRepository}' = '';
end;

procedure ShowFinished; forward;

procedure CurPageChanged(CurPageID: Integer);
begin
  if CurPageID = TailscalePage.ID then
  begin
    ChoseNoPhone := False;
    RefreshTailscale;
  end
  else if CurPageID = TokenPage.ID then
  begin
    if HasToken = 'yes' then
      TokenPage.PromptLabels[0].Caption := 'Já há um token. Para trocar (vencido, revogado), cole o novo; vazio mantém o atual:'
  end
  else if (CurPageID = wpReady) and IsUpdate then
    WizardForm.NextButton.Caption := 'Atualizar'
  else if CurPageID = wpFinished then
    ShowFinished;
end;

{ --- espaço em disco ------------------------------------------------------------------- }

function FormatMB(MB: Int64): String;
begin
  if MB >= 1024 then
    Result := IntToStr(MB div 1024) + ',' + IntToStr((MB mod 1024) * 10 div 1024) + ' GB'
  else
    Result := IntToStr(MB) + ' MB';
end;

{ Espaço livre (MB) no drive de um caminho que pode ainda não existir; -1 se não der para saber. }
function FreeMB(const Path: String): Int64;
var
  Free, Total: Int64;
begin
  Result := -1;
  if GetSpaceOnDisk64(AddBackslash(ExtractFileDrive(Path)), Free, Total) then
    Result := Free div (1024 * 1024);
end;

function BringsData: Boolean;
begin
  Result := (not IsUpdate) and (HasData <> 'yes') and (DataPage.SelectedValueIndex <> OptEmpty);
end;

function DataFrom: String;
begin
  if DataPage.SelectedValueIndex = OptOther then
    Result := RemoveBackslash(Trim(OtherDirPage.Values[0]))
  else
    Result := DataSource;
end;

{ Programa (a versão nova) + dados trazidos, em MB. }
function NeedMB: Int64;
begin
  Result := StrToInt64Def('{#PackageMB}', 0);
  if BringsData then
    Result := Result + StrToInt64Def(DataMB, 0);
end;

function NextButtonClick(CurPageID: Integer): Boolean;
var
  Free: Int64;
begin
  Result := True;
  if CurPageID = OtherDirPage.ID then
  begin
    if not FileExists(AddBackslash(Trim(OtherDirPage.Values[0])) + DataFile) then
    begin
      SuppressibleMsgBox('Essa pasta não tem o ' + DataFile + '. Escolha a pasta onde ele está, ou volte e escolha começar vazio.',
        mbError, MB_OK, IDOK);
      Result := False;
    end;
  end
  else if CurPageID = TailscalePage.ID then
    ChoseNoPhone := TsState <> 'ready'
  else if CurPageID = wpReady then
  begin
    Free := FreeMB(GetRoot(''));
    if (Free >= 0) and (Free < NeedMB) then
    begin
      SuppressibleMsgBox('Falta espaço em ' + ExtractFileDrive(GetRoot('')) + ': o {#AppName} precisa de ~' + FormatMB(NeedMB) +
        ' e há ' + FormatMB(Free) + ' livres.' + #13#10#13#10 + 'Libere espaço e clique em Instalar de novo.', mbError, MB_OK, IDOK);
      Result := False;
    end;
  end;
end;

{ Tela "Pronto para instalar": o que vai acontecer, os endereços e o espaço. }
function UpdateReadyMemo(Space, NewLine, MemoUserInfoInfo, MemoDirInfo, MemoTypeInfo,
  MemoComponentsInfo, MemoGroupInfo, MemoTasksInfo: String): String;
var
  Phone: String;
begin
  if IsUpdate then
    Result := 'Atualizar o {#AppName} ' + InstalledVersion + ' para a {#AppVersion}.' + NewLine +
      Space + 'Ele fica fora do ar por cerca de 1 minuto. Antes, o banco é copiado; se algo der errado,' + NewLine +
      Space + 'a versão ' + InstalledVersion + ' volta sozinha, com o banco de antes.' + NewLine
  else
  begin
    Result := 'Instalar o {#AppName} {#AppVersion} em ' + GetRoot('') + ', com os dados em ' + CheckDataRoot + '.' + NewLine +
      NewLine + 'Dados' + NewLine;
    if HasData = 'yes' then
      Result := Result + Space + 'O destino já tem um banco: ele é usado como está.' + NewLine
    else if BringsData then
      Result := Result + Space + 'Trazer de ' + DataFrom + ', conferir a cópia e guardar os originais ao lado.' + NewLine
    else
      Result := Result + Space + 'Começar vazio.' + NewLine;
  end;

  Result := Result + NewLine + 'Endereços' + NewLine + Space + 'Neste PC: http://localhost:' + CheckPort + NewLine;
  Phone := PhoneAddress;
  if Phone <> '' then
  begin
    Result := Result + Space + 'No celular: ' + Phone + NewLine;
    if SetsUnattended then
      Result := Result + Space + 'O Tailscale passa a ficar conectado mesmo sem login (Unattended Mode), para o celular' + NewLine +
        Space + 'alcançar o {#AppName} depois de um reinício. Vale para todo o Tailscale deste PC.' + NewLine;
  end
  else if (not SkipTailscale) and (TsState = 'ready') and (ServeState = 'other') then
    Result := Result + Space + 'No celular: a porta ' + CheckPort + ' do Tailscale já é de outro app; o {#AppName} fica sem ela.' + NewLine
  else
    Result := Result + Space + 'No celular: sem o Tailscale (dá para ligar depois, rodando o instalador de novo).' + NewLine;

  Result := Result + NewLine + 'Espaço em disco' + NewLine + Space + ExtractFileDrive(GetRoot('')) + ': precisa de ~' +
    FormatMB(NeedMB) + ', livre ' + FormatMB(FreeMB(GetRoot(''))) + '.' + NewLine;
end;

{ --- instalação ------------------------------------------------------------------------ }

procedure RunInstall;
var
  Params: String;
  ResultCode: Integer;
begin
  Params := '-PackageDir ' + Quote(ExpandConstant('{tmp}\{#AppId}-v{#AppVersion}'));
  if IsUpdate then
  begin
    if HasFlag('SIMULATEFAILURE') then
      Params := Params + ' -SimulateFailure';
    Params := EngineParams(ExpandConstant('{app}\setup\setup.ps1'), 'Update', Params);
  end
  else
  begin
    Params := Params + ' -WinSWSource ' + Quote(ExpandConstant('{tmp}\WinSW-x64.exe'));
    if (HasData <> 'yes') and (DataPage.SelectedValueIndex = OptEmpty) then
      Params := Params + ' -SkipData'
    else if (HasData <> 'yes') and (DataPage.SelectedValueIndex = OptOther) then
      Params := Params + ' -SourceDir ' + Quote(DataFrom);
    Params := EngineParams(ExpandConstant('{app}\setup\setup.ps1'), 'Install', Params);
  end;

  WizardForm.ProgressGauge.Style := npbstNormal;
  WizardForm.ProgressGauge.Min := 0;
  WizardForm.ProgressGauge.Max := 1000;
  WizardForm.ProgressGauge.Position := 0;
  ErrorText := '';
  StageText := '';
  ProgressValue := 0;
  ResultVersion := '';
  ResultTailnet := '';
  Installing := True;
  LastStep := 'Preparando…';
  WizardForm.StatusLabel.Caption := LastStep;
  WizardForm.FilenameLabel.Caption := '';
  Succeeded := ExecAndLogOutput(PowerShellExe, Params, '', SW_HIDE, ewWaitUntilTerminated, ResultCode, @OnEngineLog) and (ResultCode = 0);
  if Succeeded then
    WizardForm.ProgressGauge.Position := 1000
  else
  begin
    if ErrorText = '' then
      ErrorText := 'o motor terminou com código ' + IntToStr(ResultCode) + '.';
    SuppressibleMsgBox(ErrorText, mbError, MB_OK, IDOK);
  end;
end;

{ Fecha o ícone da bandeja desta instalação (para trocar ou apagar o .exe). }
procedure CloseTray;
var
  ResultCode: Integer;
begin
  Exec(PowerShellExe, '-NoProfile -NonInteractive -Command "Get-Process -ErrorAction SilentlyContinue | ' +
    'Where-Object { $_.Path -eq ''' + ExpandConstant('{app}\{#AppExe}') + ''' } | Stop-Process -Force"',
    '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
end;

procedure StartTray;
var
  ResultCode: Integer;
begin
  ExecAsOriginalUser(ExpandConstant('{app}\{#AppExe}'), '--registro ' + Quote(Registration), '', SW_SHOWNORMAL, ewNoWait, ResultCode);
end;

{ O tamanho real em "Adicionar ou remover programas" (as versões, o runtime, a bandeja). }
procedure WriteEstimatedSize;
var
  Key: String;
  Kb: Integer;
begin
  Kb := StrToIntDef(ResultSizeKb, 0);
  if Kb <= 0 then Exit;
  Key := 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{' + '{#AppGuid}' + '}' + AppIdSuffix('') + '_is1';
  if RegKeyExists(HKLM, Key) then
    RegWriteDWordValue(HKLM, Key, 'EstimatedSize', Kb);
end;

function GetCustomSetupExitCode: Integer;
begin
  Result := 0;
  if not Succeeded then
    Result := 1;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  CloseTray;
  Result := '';
end;

procedure CurStepChanged(CurStep: TSetupStep);
var
  ResultCode: Integer;
begin
  if CurStep = ssPostInstall then
  begin
    RunInstall;
    if Succeeded then
    begin
      EnsureUnattended;
      SaveToken;
    end;
    WriteResultFile;
    { o ícone, como o usuário (não elevado); numa atualização que falhou também: a versão anterior está no ar }
    if (Succeeded or IsUpdate) and not HasFlag('NOTRAY') then
      StartTray;
  end
  else if (CurStep = ssDone) and Succeeded then
    WriteEstimatedSize
  else if (CurStep = ssDone) and not IsUpdate then
    { instalação nova que não subiu: o motor já tirou o serviço; o desinstalador tira o resto (o
      registro em "Adicionar ou remover programas", o atalho, a bandeja no login), sem os dados }
    Exec(ExpandConstant('{uninstallexe}'), '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
end;

procedure OpenButtonClick(Sender: TObject);
var
  ErrorCode: Integer;
begin
  ShellExec('open', ResultUrl, '', '', SW_SHOWNORMAL, ewNoWait, ErrorCode);
end;

procedure ShowFinished;
var
  Text: String;
begin
  if not Succeeded then
  begin
    WizardForm.FinishedHeadingLabel.Caption := 'Não deu certo';
    if IsUpdate then
      WizardForm.FinishedLabel.Caption := 'A atualização falhou: ' + ErrorText + #13#10#13#10 +
        'O log fica em ' + CheckDataRoot + '\logs\instalador.'
    else
      WizardForm.FinishedLabel.Caption := 'A instalação não terminou: ' + ErrorText + #13#10#13#10 +
        'Corrija e rode o instalador de novo. O log fica em ' + CheckDataRoot + '\logs\instalador.';
    Exit;
  end;

  WizardForm.FinishedHeadingLabel.Caption := '{#AppName} ' + ResultVersion + ' no ar';
  Text := 'Neste PC: ' + ResultUrl + #13#10;
  if ResultTailnet <> '' then
    Text := Text + 'No celular: ' + ResultTailnet + #13#10 + '(o QR code está no ícone perto do relógio → Abrir no celular…)' + #13#10
  else
    Text := Text + 'Sem o celular por enquanto: dá para ligar depois, rodando o instalador de novo.' + #13#10;
  if UnattendedFailed then
    Text := Text + #13#10 + 'Não consegui deixar o Tailscale conectado sem login: no ícone do Tailscale, ative ' +
      '"Run unattended" (Preferências), para o celular alcançar o {#AppName} depois de um reinício.' + #13#10;
  if ResultDataKept <> '' then
    Text := Text + #13#10 + 'Seus dados foram copiados e conferidos. Os originais estão em ' + ResultDataKept +
      ' e podem ser apagados depois de conferir o {#AppName} instalado.' + #13#10;
  Text := Text + #13#10 + 'Ele fica rodando em segundo plano, mesmo sem login. O ícone perto do relógio mostra o estado e tem Abrir, Abrir no celular e Parar/Iniciar.';
  WizardForm.FinishedLabel.Caption := Text;
  WizardForm.FinishedLabel.AdjustHeight;

  OpenButton := TNewButton.Create(WizardForm.FinishedPage);
  OpenButton.Parent := WizardForm.FinishedPage;
  OpenButton.Left := WizardForm.FinishedLabel.Left;
  OpenButton.Top := WizardForm.FinishedLabel.Top + WizardForm.FinishedLabel.Height + ScaleY(16);
  OpenButton.Width := ScaleX(150);
  OpenButton.Height := ScaleY(30);
  OpenButton.Caption := 'Abrir o {#AppName}';
  OpenButton.OnClick := @OpenButtonClick;
end;

{ --- desinstalação ---------------------------------------------------------------------- }

{ Um campo de texto do install.json ("dados": "C:\\ProgramData\\..."), sem parser de JSON. }
function InstallInfoField(const Root, Name: String): String;
var
  Lines: TArrayOfString;
  I, P: Integer;
  Line: String;
begin
  Result := '';
  if not LoadStringsFromFile(Root + '\install.json', Lines) then Exit;
  for I := 0 to GetArrayLength(Lines) - 1 do
  begin
    Line := Trim(Lines[I]);
    if Pos('"' + Name + '"', Line) = 1 then
    begin
      Line := Copy(Line, Pos(':', Line) + 1, Length(Line));
      P := Pos('"', Line);
      if P = 0 then Exit;
      Line := Copy(Line, P + 1, Length(Line));
      P := Pos('"', Line);
      if P = 0 then Exit;
      Result := Copy(Line, 1, P - 1);
      StringChangeEx(Result, '\\', '\', True);
      Exit;
    end;
  end;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  Root, DataRoot, Params: String;
  ResultCode: Integer;
begin
  if CurUninstallStep <> usUninstall then Exit;
  CloseTray;
  Root := ExpandConstant('{app}');
  DataRoot := InstallInfoField(Root, 'dados');
  { serviço, porta e dados saem do install.json da raiz (é assim que o motor acha um ensaio) }
  Params := '-NoProfile -NonInteractive -ExecutionPolicy Bypass -File ' + Quote(Root + '\setup\setup.ps1') +
    ' -Mode Uninstall -Root ' + Quote(Root) + ' -KeepRoot';
  if (DataRoot <> '') and DirExists(DataRoot) then
    if SuppressibleMsgBox('Apagar também os dados do {#AppName} (o banco, as credenciais, os backups e os logs)?' + #13#10#13#10 +
      DataRoot + #13#10#13#10 + 'Escolha Não para manter (padrão).', mbConfirmation, MB_YESNO or MB_DEFBUTTON2, IDNO) = IDYES then
      Params := Params + ' -RemoveData';
  if not Exec(PowerShellExe, Params, '', SW_HIDE, ewWaitUntilTerminated, ResultCode) or (ResultCode <> 0) then
    SuppressibleMsgBox('A remoção do serviço não terminou (código ' + IntToStr(ResultCode) + '). Rode o desinstalador de novo ' +
      'como administrador, ou veja o motor em ' + Root + '\setup.', mbError, MB_OK, IDOK);
end;
