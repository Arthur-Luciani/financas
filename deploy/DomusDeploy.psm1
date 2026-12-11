# Motor de instalação do Domus (ADR-0025, itens 1 a 6 e 11): serviço do Windows pelo WinSW, pastas
# e ACLs, portas, versões com volta e a primeira cópia dos dados. Não conhece o app: tudo o que é do
# app vem do manifesto (deploy/app.json). Usado pelo setup.ps1, pelos atalhos install.ps1 e
# update.ps1 e, na I2, pelo instalador. Compatível com o Windows PowerShell 5.1. Salvo com BOM.

Set-StrictMode -Version Latest

# WinSW 2.12.0 (x64), o mesmo do Stemma, conferido pelo SHA256 antes de usar.
$script:WinSWUrl = 'https://github.com/winsw/winsw/releases/download/v2.12.0/WinSW-x64.exe'
$script:WinSWSha256 = '05b82d46ad331cc16bdc00de5c6332c1ef818df8ceefcd49c726553209b3a0da'

# Tailscale: o MSI oficial numa versão fixa, conferido pelo SHA256, para todo app do Domus (ADR-0025,
# item 6). Depois de instalado, ele se atualiza sozinho.
$script:TailscaleMsiUrl = 'https://pkgs.tailscale.com/stable/tailscale-setup-1.102.4-amd64.msi'
$script:TailscaleMsiSha256 = '80eb007e39dfebe17299fa1a09c79a8e1d934f76e0246c0817ebe3af675b7ef6'

# Faixa do Domus: 7300–7399, blocos de 10 por app (ADR-0025, item 11).
$script:PortMin = 7300
$script:PortMax = 7399

# Pastas de dados que um app pode pedir para o serviço escrever, e os marcadores dos argumentos.
$script:KnownFolders = @('dados', 'logs', 'tmp', 'atualizacao')
$script:KnownMarkers = @('dados', 'logs', 'tmp', 'porta', 'arquivo', 'perfil', 'tailnet', 'atualizacao', 'tarefaAtualizar',
    'repositorio', 'nome')

# SIDs conhecidos (os nomes mudam com o idioma do Windows; os SIDs, não).
$script:SidSystem = 'S-1-5-18'
$script:SidAdmins = 'S-1-5-32-544'
$script:SidUsers = 'S-1-5-32-545'

$script:BackupsToKeep = 3
$script:VersionsFolder = 'versoes'

function Join-DomusPath {
    <# [IO.Path]::Combine: o Join-Path do 5.1 exige que o drive exista (o ensaio pode apontar outro). #>
    param([Parameter(Mandatory)][string]$Base, [Parameter(Mandatory, ValueFromRemainingArguments)][string[]]$Parts)
    $path = $Base
    foreach ($part in $Parts) { $path = [IO.Path]::Combine($path, $part) }
    return $path
}

# --- saída e protocolo com o instalador ----------------------------------------------
# Com o protocolo ligado (setup.ps1, lido pelo Inno na I2), a etapa sai como
# `##STAGE Etapa i de n: texto` e o avanço como `##PROGRESS 0..1000`. Sem ele, como `==> texto`.

$script:ProgressProtocol = $false

function Set-DomusProgressProtocol([bool]$Enabled) { $script:ProgressProtocol = $Enabled }

function Write-DomusStep([string]$Message) {
    if ($script:ProgressProtocol) { Write-Host "==> $Message" } else { Write-Host "==> $Message" -ForegroundColor Cyan }
}

function Enter-DomusStage {
    param([Parameter(Mandatory)][int]$Index, [Parameter(Mandatory)][int]$Total, [Parameter(Mandatory)][string]$Text)
    if ($script:ProgressProtocol) {
        Write-Host "##STAGE Etapa $Index de ${Total}: $Text"
        Write-Host ("##PROGRESS {0}" -f [int](1000 * ($Index - 1) / $Total))
    }
    else { Write-DomusStep "Etapa $Index de ${Total}: $Text" }
}

function Complete-DomusProgress {
    if ($script:ProgressProtocol) { Write-Host '##PROGRESS 1000' }
}

# --- manifesto ------------------------------------------------------------------------

function Get-DomusField($Object, [string]$Name) {
    <# O campo, ou $null se não existe (o StrictMode não deixa ler campo ausente) ou se o objeto é $null. #>
    if ($null -eq $Object) { return $null }
    $property = $Object.PSObject.Properties[$Name]
    if ($property) { return $property.Value }
    return $null
}

function Assert-DomusManifest {
    <# Esquema do app.json: falha com a primeira coisa errada, em português. #>
    param([Parameter(Mandatory)]$Manifest)
    $required = 'id', 'appId', 'nome', 'icone', 'servico', 'porta', 'portaEnsaio', 'runtime', 'artefato', 'health',
    'argumentosJvm', 'argumentosApp', 'pastasDoServico', 'pastasPrivadas', 'banco', 'primeiraInstalacao'
    foreach ($name in $required) {
        if ($null -eq (Get-DomusField $Manifest $name)) { throw "Manifesto sem o campo '$name'." }
    }
    if ("$($Manifest.appId)" -notmatch '^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$') {
        throw "Manifesto: appId precisa ser um GUID sem chaves (é o AppId do instalador e não muda nunca)."
    }
    if ("$($Manifest.icone)" -notmatch '\.ico$') { throw "Manifesto: icone precisa ser um arquivo .ico." }
    foreach ($name in 'id', 'servico') {
        if ("$(Get-DomusField $Manifest $name)" -cnotmatch '^[a-z][a-z0-9-]{1,30}$') {
            throw "Manifesto: '$name' precisa ser minúsculo, sem espaço (letras, números e hífen)."
        }
    }
    foreach ($name in 'porta', 'portaEnsaio') {
        $port = [int](Get-DomusField $Manifest $name)
        if ($port -lt $script:PortMin -or $port -gt $script:PortMax) {
            throw "Manifesto: $name $port fora da faixa do Domus ($($script:PortMin)–$($script:PortMax))."
        }
    }
    if ($Manifest.runtime -ne 'java') { throw "Manifesto: runtime '$($Manifest.runtime)' desconhecido (só 'java')." }
    if ("$($Manifest.health)" -notmatch '^/') { throw "Manifesto: health precisa começar com '/'." }
    foreach ($folder in @($Manifest.pastasDoServico)) {
        if ($script:KnownFolders -notcontains $folder) { throw "Manifesto: pasta do serviço '$folder' desconhecida." }
    }
    foreach ($folder in @($Manifest.pastasPrivadas)) {
        if (@($Manifest.pastasDoServico) -notcontains $folder) {
            throw "Manifesto: pasta privada '$folder' não está entre as pastas do serviço."
        }
    }
    foreach ($name in 'arquivos', 'verificar') {
        if (@(Get-DomusField $Manifest.banco $name).Count -eq 0) { throw "Manifesto: banco sem '$name'." }
    }
    foreach ($name in 'origem', 'arquivos', 'guardarEm') {
        if ($null -eq (Get-DomusField $Manifest.primeiraInstalacao $name)) { throw "Manifesto: primeiraInstalacao sem '$name'." }
    }
    foreach ($port in @(Get-DomusField $Manifest 'portasExtras')) {
        if ($null -eq $port) { continue }
        if ([int]$port -lt $script:PortMin -or [int]$port -gt $script:PortMax) {
            throw "Manifesto: portasExtras $port fora da faixa do Domus ($($script:PortMin)–$($script:PortMax))."
        }
        if ([int]$port -eq [int]$Manifest.porta -or [int]$port -eq [int]$Manifest.portaEnsaio) {
            throw "Manifesto: portasExtras $port repete a porta do app ou a de ensaio."
        }
    }
    foreach ($shortcut in @(Get-DomusField $Manifest 'atalhosExtras')) {
        if ($null -eq $shortcut) { continue }
        if ([string]::IsNullOrWhiteSpace("$(Get-DomusField $shortcut 'nome')")) { throw "Manifesto: atalhosExtras sem 'nome'." }
        if ("$(Get-DomusField $shortcut 'script')" -notmatch '^[\w.-]+\.ps1$') {
            throw "Manifesto: atalhosExtras.script precisa ser o nome de um arquivo .ps1 (sem pasta), ao lado do manifesto."
        }
    }
    $companion = Get-DomusField $Manifest 'companheiro'
    if ($null -ne $companion) {
        if ([string]::IsNullOrWhiteSpace("$(Get-DomusField $companion 'nome')")) { throw "Manifesto: companheiro sem 'nome'." }
        if ("$(Get-DomusField $companion 'api')" -notmatch '^/') { throw "Manifesto: companheiro.api precisa começar com '/'." }
        $programs = @(Get-DomusField $companion 'executaveis' | Where-Object { $null -ne $_ })
        $blank = @($programs | Where-Object { [string]::IsNullOrWhiteSpace("$_") })
        if ($programs.Count -eq 0 -or $blank.Count -gt 0) {
            throw "Manifesto: companheiro.executaveis precisa listar ao menos um caminho (com variáveis do Windows como %LOCALAPPDATA%), sem itens vazios."
        }
        $environment = Get-DomusField $companion 'ambiente'
        if ($null -ne $environment -and "$environment" -notmatch '^[A-Za-z_][A-Za-z0-9_]*\z') {
            throw "Manifesto: companheiro.ambiente precisa ser o nome de uma variável de ambiente (letras, dígitos e '_')."
        }
    }
    $update = Get-DomusField $Manifest 'atualizacao'
    if ($null -ne $update) {
        if ("$(Get-DomusField $update 'repositorio')" -notmatch '^[\w.-]+/[\w.-]+$') {
            throw "Manifesto: atualizacao.repositorio precisa ser 'dono/repositorio'."
        }
        foreach ($name in 'api', 'tela') {
            if ("$(Get-DomusField $update $name)" -notmatch '^/') { throw "Manifesto: atualizacao.$name precisa começar com '/'." }
        }
        if (@($Manifest.pastasDoServico) -notcontains 'atualizacao') {
            throw "Manifesto: com 'atualizacao', o serviço precisa escrever na pasta 'atualizacao' (o pedido)."
        }
    }
    $texts = @($Manifest.argumentosJvm) + @($Manifest.argumentosApp) + @($Manifest.banco.verificar) + @($Manifest.primeiraInstalacao.origem)
    foreach ($text in $texts) {
        foreach ($match in [regex]::Matches("$text", '\{([^}]*)\}')) {
            if ($script:KnownMarkers -notcontains $match.Groups[1].Value) {
                throw "Manifesto: marcador {$($match.Groups[1].Value)} desconhecido em '$text'."
            }
        }
    }
}

function Read-DomusManifest {
    param([Parameter(Mandatory)][string]$Path)
    $manifest = Get-Content -LiteralPath $Path -Raw -Encoding UTF8 | ConvertFrom-Json
    Assert-DomusManifest $manifest
    return $manifest
}

function Resolve-DomusTemplate {
    <# Troca os marcadores {nome} pelos valores. #>
    param([Parameter(Mandatory)][AllowEmptyString()][string]$Text, [Parameter(Mandatory)][hashtable]$Values)
    $result = $Text
    foreach ($key in $Values.Keys) { $result = $result.Replace("{$key}", "$($Values[$key])") }
    return $result
}

# --- layout: pastas, registro e install.json ----------------------------------------------

function Get-DomusLayout {
    <#
      Onde fica cada coisa do app. Padrão: `Program Files\Domus\<Nome>` (programa) e
      `ProgramData\Domus\<Nome>` (dados), com o registro em `ProgramData\Domus\apps\<servico>.json`.
      O ensaio passa outras raízes, outro serviço e outra porta; o registro dele fica ao lado dos
      dados do ensaio, para não se misturar com o da instalação real. Com -FromInstallInfo, o que não
      foi passado (serviço, porta, dados) vem do install.json da raiz, se existir: é como o
      desinstalador, que só sabe a raiz, acha um ensaio.
    #>
    param(
        [Parameter(Mandatory)]$Manifest,
        [string]$Root,
        [string]$DataRoot,
        [string]$ServiceId,
        [int]$Port,
        [switch]$FromInstallInfo
    )
    if (-not $Root) { $Root = Join-DomusPath $env:ProgramFiles 'Domus' $Manifest.nome }
    $infoPath = Join-DomusPath ([IO.Path]::GetFullPath($Root)) 'install.json'
    if ($FromInstallInfo -and (Test-Path -LiteralPath $infoPath)) {
        $info = Get-Content -LiteralPath $infoPath -Raw -Encoding UTF8 | ConvertFrom-Json
        if (-not $DataRoot) { $DataRoot = Get-DomusField $info 'dados' }
        if (-not $ServiceId) { $ServiceId = Get-DomusField $info 'servico' }
        if (-not $Port) { $Port = [int](Get-DomusField $info 'porta') }
    }
    if (-not $DataRoot) { $DataRoot = Join-DomusPath $env:ProgramData 'Domus' $Manifest.nome }
    if (-not $ServiceId) { $ServiceId = $Manifest.servico }
    if (-not $Port) { $Port = [int]$Manifest.porta }
    $Root = [IO.Path]::GetFullPath($Root)
    $DataRoot = [IO.Path]::GetFullPath($DataRoot)
    $data = Join-DomusPath $DataRoot 'dados'
    $logs = Join-DomusPath $DataRoot 'logs'
    $apps = Join-DomusPath ([IO.Path]::GetDirectoryName($DataRoot)) 'apps'
    $updates = Join-DomusPath $DataRoot 'atualizacao'
    # as tarefas da atualização pelo app (ADR-0025, item 8); um ensaio leva o serviço no nome
    $update = Get-DomusField $Manifest 'atualizacao'
    $suffix = if ($ServiceId -eq $Manifest.servico) { '' } else { "-$ServiceId" }
    $taskPath = "\Domus\$($Manifest.nome)\"
    return [pscustomobject]@{
        Id            = $Manifest.id
        Name          = $Manifest.nome
        ServiceId     = $ServiceId
        Port          = $Port
        Root          = $Root
        Versions      = Join-DomusPath $Root $script:VersionsFolder
        Setup         = Join-DomusPath $Root 'setup'
        InstallInfo   = Join-DomusPath $Root 'install.json'
        DataRoot      = $DataRoot
        Data          = $data
        Logs          = $logs
        Tmp           = Join-DomusPath $DataRoot 'tmp'
        Updates       = $updates
        UpdateRequest = Join-DomusPath $updates 'pedido.json'
        UpdateResult  = Join-DomusPath $updates 'resultado.json'
        TokenFile     = Join-DomusPath $data 'atualizacao.properties'
        Repository    = $(if ($update) { "$($update.repositorio)" } else { '' })
        TaskPath      = $taskPath
        UpdateTask    = $(if ($update) { "Atualizar$suffix" } else { $null })
        TrayTask      = $(if ($update) { "Bandeja$suffix" } else { $null })
        UpdateTaskFull = $(if ($update) { "$($taskPath)Atualizar$suffix" } else { '' })
        TrayExe       = Join-DomusPath $Root "$($Manifest.nome).exe"
        Downloads     = Join-DomusPath $DataRoot 'downloads'
        Backups       = Join-DomusPath $data 'backups' 'antes-de-atualizar'
        InstallerLogs = Join-DomusPath $logs 'instalador'
        AppsDir       = $apps
        Registration  = Join-DomusPath $apps "$ServiceId.json"
    }
}

function Write-DomusJson([string]$Path, $Value) {
    $dir = [IO.Path]::GetDirectoryName($Path)
    if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [IO.File]::WriteAllText($Path, ($Value | ConvertTo-Json -Depth 5), [Text.UTF8Encoding]::new($false))
}

function Get-DomusInstallInfo {
    <# O install.json (versão no ar, a anterior, conta do serviço…), ou $null se não instalado. #>
    param([Parameter(Mandatory)]$Layout)
    if (-not (Test-Path -LiteralPath $Layout.InstallInfo)) { return $null }
    return Get-Content -LiteralPath $Layout.InstallInfo -Raw -Encoding UTF8 | ConvertFrom-Json
}

function Set-DomusInstallInfo {
    <# Grava o install.json juntando `$Values` ao que já existe. #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][hashtable]$Values)
    $info = [ordered]@{}
    $current = Get-DomusInstallInfo -Layout $Layout
    if ($current) { foreach ($property in $current.PSObject.Properties) { $info[$property.Name] = $property.Value } }
    foreach ($key in $Values.Keys) { $info[$key] = $Values[$key] }
    $info['id'] = $Layout.Id
    $info['servico'] = $Layout.ServiceId
    $info['porta'] = $Layout.Port
    $info['dados'] = $Layout.DataRoot
    Write-DomusJson $Layout.InstallInfo ([pscustomobject]$info)
}

# --- versões ------------------------------------------------------------------------

function ConvertTo-DomusVersion {
    param([string]$Name)
    if ($Name -match '^v?(\d+\.\d+\.\d+)$') { return [version]$Matches[1] }
    return $null
}

function Get-DomusVersionFromPackage {
    <# A versão da pasta de um pacote (`<id>-vX.Y.Z`, como o installer/package.ps1 monta). #>
    param([Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$PackageDir)
    $name = [IO.Path]::GetFileName($PackageDir.TrimEnd('\', '/'))
    if ($name -match ('^' + [regex]::Escape($Manifest.id) + '-v(\d+\.\d+\.\d+)$')) { return $Matches[1] }
    throw "Pacote '$name' não é de $($Manifest.nome) ($($Manifest.id)-vX.Y.Z)."
}

function Select-DomusVersionsToRemove {
    <#
      Guarda a versão no ar e a anterior, para voltar, e devolve o resto, da mais nova para a mais
      velha. A anterior é `$Previous` (a de onde a atualização veio, que pode não ser a mais nova
      abaixo da no ar depois de uma volta de versão); sem ela, a mais nova abaixo da no ar. Nomes que
      não são versão ficam fora.
    #>
    param([Parameter(Mandatory)][AllowEmptyCollection()][string[]]$Names, [Parameter(Mandatory)][string]$Current,
        [string]$Previous)
    $current = ConvertTo-DomusVersion $Current
    $versions = @($Names | Where-Object { ConvertTo-DomusVersion $_ } | Sort-Object { ConvertTo-DomusVersion $_ } -Descending)
    $previousVersion = if ($Previous) { ConvertTo-DomusVersion $Previous } else {
        $versions | ForEach-Object { ConvertTo-DomusVersion $_ } | Where-Object { $_ -lt $current } | Select-Object -First 1
    }
    return @($versions | Where-Object { (ConvertTo-DomusVersion $_) -ne $current -and (ConvertTo-DomusVersion $_) -ne $previousVersion })
}

function Get-DomusVersionDir([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][string]$Version) {
    return Join-DomusPath $Layout.Versions ('v' + $Version.TrimStart('v'))
}

# --- executáveis, downloads e SHA256 ---------------------------------------------------------

function Invoke-DomusNative {
    <#
      Roda um executável, mostra a saída e falha se o código de saída não for 0. No 5.1, cada linha
      de stderr vira um ErrorRecord, e com ErrorActionPreference=Stop um aviso derrubaria o script:
      só o código de saída decide. Devolve as linhas do stdout.
    #>
    param([Parameter(Mandatory)][string]$FilePath, [string[]]$Arguments = @(), [switch]$Quiet)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $stdout = New-Object System.Collections.Generic.List[string]
    try {
        & $FilePath @Arguments 2>&1 | ForEach-Object {
            if ($_ -is [System.Management.Automation.ErrorRecord]) { if (-not $Quiet) { Out-Host -InputObject "$_" } }
            else { $stdout.Add("$_"); if (-not $Quiet) { Out-Host -InputObject "$_" } }
        }
        $code = $LASTEXITCODE
    }
    finally { $ErrorActionPreference = $previous }
    if ($code -ne 0) {
        throw "'$([IO.Path]::GetFileName($FilePath)) $($Arguments -join ' ')' falhou (código $code): $($stdout -join ' ')"
    }
    return $stdout.ToArray()
}

function Assert-DomusSha256 {
    param([Parameter(Mandatory)][string]$Path, [Parameter(Mandatory)][string]$Expected)
    $actual = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actual -ne $Expected.ToLowerInvariant()) {
        throw "SHA256 não confere para $([IO.Path]::GetFileName($Path)): esperado $Expected, veio $actual."
    }
}

function Invoke-DomusDownload {
    param([Parameter(Mandatory)][string]$Url, [Parameter(Mandatory)][string]$Dest)
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $previous = $ProgressPreference
    $ProgressPreference = 'SilentlyContinue'  # a barra de progresso do 5.1 deixa o download lento
    try { Invoke-WebRequest -Uri $Url -OutFile $Dest -UseBasicParsing }
    finally { $ProgressPreference = $previous }
}

function Get-DomusWinSW {
    <# O WinSW em `$Dest`: de `$Source` (cópia já baixada) ou da release oficial; sempre conferido. #>
    param([Parameter(Mandatory)][string]$Dest, [string]$Source)
    if (Test-Path -LiteralPath $Dest) { Assert-DomusSha256 -Path $Dest -Expected $script:WinSWSha256; return }
    $tmp = "$Dest.download"
    if ($Source -and (Test-Path -LiteralPath $Source)) { Copy-Item -LiteralPath $Source -Destination $tmp -Force }
    else {
        Write-DomusStep 'Baixando o WinSW 2.12.0'
        Invoke-DomusDownload -Url $script:WinSWUrl -Dest $tmp
    }
    Assert-DomusSha256 -Path $tmp -Expected $script:WinSWSha256
    Move-Item -LiteralPath $tmp -Destination $Dest -Force
}

# --- configuração do serviço (WinSW) ------------------------------------------------------

function Get-DomusServiceSid {
    <#
      O SID do serviço (NT SERVICE\<nome>), como o Windows calcula: S-1-5-80 + SHA1 do nome em
      maiúsculas (UTF-16). Dá para conceder acesso a ele antes de o serviço existir.
    #>
    param([Parameter(Mandatory)][string]$ServiceName)
    $sha = [Security.Cryptography.SHA1]::Create()
    try { $hash = $sha.ComputeHash([Text.Encoding]::Unicode.GetBytes($ServiceName.ToUpperInvariant())) }
    finally { $sha.Dispose() }
    $parts = for ($i = 0; $i -lt 20; $i += 4) { [BitConverter]::ToUInt32($hash, $i) }
    return 'S-1-5-80-' + ($parts -join '-')
}

function ConvertTo-DomusArgument([string]$Value) {
    <# Um argumento da linha de comando: entre aspas se tem espaço (ex.: Program Files). #>
    if ($Value -eq '' -or $Value -match '[\s"]') { return '"' + $Value.Replace('"', '\"') + '"' }
    return $Value
}

function Get-DomusMarkerValues([Parameter(Mandatory)]$Layout, [string]$TailnetUrl) {
    return @{ dados = $Layout.Data; logs = $Layout.Logs; tmp = $Layout.Tmp; porta = $Layout.Port; tailnet = "$TailnetUrl"
        atualizacao = $Layout.Updates; tarefaAtualizar = $Layout.UpdateTaskFull; repositorio = $Layout.Repository
        nome = $Layout.Name
    }
}

function Get-DomusJavaCommand {
    <# O java.exe do runtime da versão e os argumentos da JVM do manifesto, já resolvidos. #>
    param([Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][string]$Version,
        [string]$TailnetUrl)
    $dir = Get-DomusVersionDir $Layout $Version
    $values = Get-DomusMarkerValues $Layout $TailnetUrl
    return [pscustomobject]@{
        Dir     = $dir
        Java    = Join-DomusPath $dir 'runtime' 'bin' 'java.exe'
        Jar     = Join-DomusPath $dir $Manifest.artefato
        JvmArgs = @($Manifest.argumentosJvm | ForEach-Object { Resolve-DomusTemplate $_ $values })
        AppArgs = @($Manifest.argumentosApp | ForEach-Object { Resolve-DomusTemplate $_ $values })
    }
}

function New-DomusServiceXml {
    <#
      A configuração do WinSW para a versão: o java.exe do runtime dela com os argumentos do
      manifesto, início automático atrasado, reinício se cair, Ctrl+C e prazo para parar, log por
      tamanho. Conta virtual (NT SERVICE\<servico>, sem senha) ou LocalSystem (sem conta declarada).
      `$TailnetUrl` é o endereço do celular (marcador {tailnet}; vazio sem o Tailscale).
    #>
    param(
        [Parameter(Mandatory)]$Manifest,
        [Parameter(Mandatory)]$Layout,
        [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][ValidateSet('virtual', 'localsystem')][string]$Account,
        [string]$TailnetUrl
    )
    $command = Get-DomusJavaCommand -Manifest $Manifest -Layout $Layout -Version $Version -TailnetUrl $TailnetUrl
    $arguments = @($command.JvmArgs) + @('-jar', $command.Jar) + @($command.AppArgs)
    $line = ($arguments | ForEach-Object { ConvertTo-DomusArgument $_ }) -join ' '
    $e = { param($text) [Security.SecurityElement]::Escape("$text") }
    $accountXml = ''
    if ($Account -eq 'virtual') {
        $accountXml = @"

  <serviceaccount>
    <domain>NT SERVICE</domain>
    <user>$(& $e $Layout.ServiceId)</user>
  </serviceaccount>
"@
    }
    return @"
<!-- Gerado pelo DomusDeploy (ADR-0025): não edite; a próxima atualização reescreve. -->
<service>
  <id>$(& $e $Layout.ServiceId)</id>
  <name>$(& $e (Get-DomusServiceDisplayName -Manifest $Manifest -Layout $Layout))</name>
  <description>$(& $e $Manifest.descricao)</description>
  <executable>$(& $e $command.Java)</executable>
  <arguments>$(& $e $line)</arguments>
  <workingdirectory>$(& $e $command.Dir)</workingdirectory>
  <startmode>Automatic</startmode>
  <delayedAutoStart>true</delayedAutoStart>$accountXml
  <stopparentprocessfirst>true</stopparentprocessfirst>
  <stoptimeout>30 sec</stoptimeout>
  <onfailure action="restart" delay="10 sec"/>
  <onfailure action="restart" delay="30 sec"/>
  <onfailure action="restart" delay="60 sec"/>
  <resetfailure>1 hour</resetfailure>
  <logpath>$(& $e $Layout.Logs)</logpath>
  <log mode="roll-by-size">
    <sizeThreshold>10240</sizeThreshold>
    <keepFiles>3</keepFiles>
  </log>
</service>
"@
}

function Get-DomusServiceDisplayName {
    <# O nome do app; um ensaio (outro serviço) leva o serviço junto: o Windows recusa dois serviços com o mesmo nome de exibição. #>
    param([Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)]$Layout)
    if ($Layout.ServiceId -eq $Manifest.servico) { return $Manifest.nome }
    return "$($Manifest.nome) ($($Layout.ServiceId))"
}

function Get-DomusServiceXmlPath([Parameter(Mandatory)]$Layout) { return Join-DomusPath $Layout.Setup "$($Layout.ServiceId).xml" }

function Write-DomusServiceXml {
    <# Grava a configuração do WinSW (ao lado do `<servico>.exe`); o WinSW a relê a cada subida. #>
    param([Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$Account, [string]$TailnetUrl)
    $xml = New-DomusServiceXml -Manifest $Manifest -Layout $Layout -Version $Version -Account $Account -TailnetUrl $TailnetUrl
    if (-not (Test-Path -LiteralPath $Layout.Setup)) { New-Item -ItemType Directory -Force -Path $Layout.Setup | Out-Null }
    [IO.File]::WriteAllText((Get-DomusServiceXmlPath $Layout), $xml, [Text.UTF8Encoding]::new($false))
}

function Get-DomusServiceXmlVersion {
    <# A versão para onde a configuração do WinSW aponta, ou $null. #>
    param([Parameter(Mandatory)]$Layout)
    $path = Get-DomusServiceXmlPath $Layout
    if (-not (Test-Path -LiteralPath $path)) { return $null }
    $executable = ([xml](Get-Content -LiteralPath $path -Raw -Encoding UTF8)).service.executable
    $relative = $executable.Substring($Layout.Versions.Length).TrimStart('\')
    return ($relative -split '\\')[0].TrimStart('v')
}

# --- portas ------------------------------------------------------------------------------

function ConvertFrom-DomusExcludedPortRanges {
    <# Saída do `netsh int ipv4 show excludedportrange protocol=tcp` → faixas {Start, End}. #>
    param([AllowEmptyCollection()][AllowNull()][string[]]$Lines)
    return @(foreach ($line in @($Lines)) {
            if ($line -match '^\s*(\d+)\s+(\d+)') { [pscustomobject]@{ Start = [int]$Matches[1]; End = [int]$Matches[2] } }
        })
}

function ConvertFrom-DomusDynamicPortRange {
    <#
      Saída do `netsh int ipv4 show dynamicport tcp` → {Start, End}. Pega os dois primeiros números
      depois de ':' (início e quantidade), porque os rótulos mudam com o idioma do Windows.
    #>
    param([AllowEmptyCollection()][AllowNull()][string[]]$Lines)
    $numbers = @(foreach ($line in @($Lines)) { if ($line -match ':\s*(\d+)\s*$') { [int]$Matches[1] } })
    if ($numbers.Count -lt 2) { return [pscustomobject]@{ Start = 49152; End = 65535 } }
    return [pscustomobject]@{ Start = $numbers[0]; End = $numbers[0] + $numbers[1] - 1 }
}

function Get-DomusNetsh([string[]]$Arguments) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { return @(& netsh.exe @Arguments 2>$null) }
    finally { $ErrorActionPreference = $previous }
}

function Get-DomusExcludedPortRanges { ConvertFrom-DomusExcludedPortRanges (Get-DomusNetsh @('int', 'ipv4', 'show', 'excludedportrange', 'protocol=tcp')) }

function Get-DomusDynamicPortRange { ConvertFrom-DomusDynamicPortRange (Get-DomusNetsh @('int', 'ipv4', 'show', 'dynamicport', 'tcp')) }

function ConvertFrom-DomusListeners {
    <#
      Porta → PID de quem escuta onde o app escuta (127.0.0.1): o loopback e o "qualquer endereço". Quem
      escuta só noutro IP não ocupa a porta do app: é o caso do tailscaled no IP do tailnet, depois do
      `tailscale serve` na mesma porta.
    #>
    param([AllowEmptyCollection()][object[]]$Connections)
    $map = @{}
    foreach ($connection in @($Connections)) {
        if (-not $connection) { continue }
        $address = "$($connection.LocalAddress)"
        if ($address -like '127.*' -or $address -in '0.0.0.0', '::', '::1') {
            $map[[int]$connection.LocalPort] = [int]$connection.OwningProcess
        }
    }
    return $map
}

function Get-DomusListeningPorts {
    <# Porta → PID de quem escuta onde o app escutaria. #>
    return ConvertFrom-DomusListeners -Connections @(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue)
}

function Get-DomusPortProblem {
    <# Por que a porta não serve ("em uso por java (PID 123)", "reservada pelo Windows…") ou $null. #>
    param([Parameter(Mandatory)][int]$Port, [AllowEmptyCollection()][object[]]$ExcludedRanges, [hashtable]$Listening, $DynamicRange)
    if ($Listening.ContainsKey($Port)) {
        $owner = $Listening[$Port]
        $process = Get-Process -Id $owner -ErrorAction SilentlyContinue
        $name = if ($process) { $process.ProcessName } else { 'outro programa' }
        return "em uso por $name (PID $owner)"
    }
    foreach ($range in @($ExcludedRanges)) {
        if ($Port -ge $range.Start -and $Port -le $range.End) {
            return "reservada pelo Windows ($($range.Start)–$($range.End): Hyper-V, WSL ou Docker)"
        }
    }
    if ($DynamicRange -and $Port -ge $DynamicRange.Start -and $Port -le $DynamicRange.End) {
        return "na faixa dinâmica do Windows ($($DynamicRange.Start)–$($DynamicRange.End))"
    }
    return $null
}

function Test-DomusPort {
    <# A porta do app está livre? Se não, para e diz por quê. Nunca escolhe outra (ADR-0025, item 6). #>
    param([Parameter(Mandatory)][int]$Port)
    $problem = Get-DomusPortProblem -Port $Port -ExcludedRanges (Get-DomusExcludedPortRanges) -Listening (Get-DomusListeningPorts) `
        -DynamicRange (Get-DomusDynamicPortRange)
    if ($problem) { throw "A porta $Port não serve: $problem. Libere a porta e tente de novo." }
}

# --- pastas e ACLs ------------------------------------------------------------------------

function New-DomusRule {
    param([Parameter(Mandatory)][string]$Sid, [Parameter(Mandatory)][string]$Rights, [switch]$ThisFolderOnly)
    $inheritance = if ($ThisFolderOnly) { 'None' } else { 'ContainerInherit,ObjectInherit' }
    return New-Object Security.AccessControl.FileSystemAccessRule(
        (New-Object Security.Principal.SecurityIdentifier $Sid), $Rights, $inheritance, 'None', 'Allow')
}

function Set-DomusProtectedAcl {
    <# Troca a ACL da pasta por só estas regras, sem herança de cima (os filhos herdam dela). #>
    param([Parameter(Mandatory)][string]$Path, [Parameter(Mandatory)][object[]]$Rules)
    $acl = New-Object Security.AccessControl.DirectorySecurity
    $acl.SetAccessRuleProtection($true, $false)
    foreach ($rule in $Rules) { $acl.AddAccessRule($rule) }
    (Get-Item -LiteralPath $Path).SetAccessControl($acl)
}

function Add-DomusRule {
    param([Parameter(Mandatory)][string]$Path, [Parameter(Mandatory)]$Rule)
    $acl = Get-Acl -LiteralPath $Path
    $acl.AddAccessRule($Rule)
    (Get-Item -LiteralPath $Path).SetAccessControl($acl)
}

function New-DomusFolder([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path)) { New-Item -ItemType Directory -Force -Path $Path | Out-Null }
}

function Initialize-DomusFolders {
    <#
      Cria as pastas do app com as ACLs do ADR-0025 (item 3) antes de gravar qualquer coisa nelas:
      - programa: herda de Program Files (só administradores alteram); o serviço lê;
      - dados do app: sem herança; SYSTEM e Administradores com controle total, Usuários só leem;
      - pastas privadas (dados, logs): nem Usuários leem;
      - o serviço modifica só as pastas em que escreve.
      O SID do serviço é calculado (Get-DomusServiceSid), então dá para fazer isto antes de instalá-lo.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$ServiceSid)
    Write-DomusStep "Criando as pastas em $($Layout.Root) e $($Layout.DataRoot)"
    foreach ($path in $Layout.Root, $Layout.Versions, $Layout.Setup) { New-DomusFolder $path }
    Add-DomusRule $Layout.Root (New-DomusRule $ServiceSid 'ReadAndExecute')

    New-DomusFolder $Layout.DataRoot
    Set-DomusProtectedAcl $Layout.DataRoot @(
        (New-DomusRule $script:SidSystem 'FullControl'), (New-DomusRule $script:SidAdmins 'FullControl'),
        (New-DomusRule $script:SidUsers 'ReadAndExecute'), (New-DomusRule $ServiceSid 'ReadAndExecute' -ThisFolderOnly))
    $folders = @{ dados = $Layout.Data; logs = $Layout.Logs; tmp = $Layout.Tmp; atualizacao = $Layout.Updates }
    foreach ($name in $script:KnownFolders) {
        $path = $folders[$name]
        New-DomusFolder $path
        if (@($Manifest.pastasPrivadas) -contains $name) {
            Set-DomusProtectedAcl $path @((New-DomusRule $script:SidSystem 'FullControl'), (New-DomusRule $script:SidAdmins 'FullControl'))
        }
        if (@($Manifest.pastasDoServico) -contains $name) { Add-DomusRule $path (New-DomusRule $ServiceSid 'Modify') }
    }
    New-DomusFolder $Layout.Downloads

    if (-not (Test-Path -LiteralPath $Layout.AppsDir)) {
        New-DomusFolder $Layout.AppsDir
        Set-DomusProtectedAcl $Layout.AppsDir @(
            (New-DomusRule $script:SidSystem 'FullControl'), (New-DomusRule $script:SidAdmins 'FullControl'),
            (New-DomusRule $script:SidUsers 'ReadAndExecute'))
    }
}

# --- registro do app no Domus ----------------------------------------------------------------

function Register-DomusApp {
    <# `apps\<servico>.json`: o que um hub ou a bandeja do Domus precisa saber do app (ADR-0025, item 11). #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version, [string]$TailnetUrl)
    Write-DomusJson $Layout.Registration ([pscustomobject][ordered]@{
            id           = $Manifest.id
            nome         = $Manifest.nome
            servico      = $Layout.ServiceId
            porta        = $Layout.Port
            versao       = $Version
            programa     = $Layout.Root
            dados        = $Layout.DataRoot
            health       = "http://127.0.0.1:$($Layout.Port)$($Manifest.health)"
            url          = "http://localhost:$($Layout.Port)/"
            tailnet      = $(if ($TailnetUrl) { $TailnetUrl } else { $null })
            atualizacao  = $(Get-DomusUpdateRegistration -Layout $Layout -Manifest $Manifest)
            atalhos      = $(Get-DomusShortcutsRegistration -Layout $Layout -Manifest $Manifest)
            companheiro  = $(Get-DomusCompanionRegistration -Layout $Layout -Manifest $Manifest)
            atualizadoEm = (Get-Date).ToString('o')
        })
}

function Get-DomusShortcutsRegistration {
    <# Para a bandeja: os atalhos extras do manifesto ("<App> · <nome>" e o script em setup\), ou $null se não há. #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest)
    $shortcuts = @(Get-DomusField $Manifest 'atalhosExtras' | Where-Object { $null -ne $_ })
    if ($shortcuts.Count -eq 0) { return $null }
    # a vírgula protege a lista de um item só de ser desenrolada (viraria um objeto no JSON)
    return , @($shortcuts | ForEach-Object {
            [pscustomobject][ordered]@{
                nome   = "$($Manifest.nome) · $($_.nome)"
                script = Join-DomusPath $Layout.Setup $_.script
            }
        })
}

function Get-DomusCompanionRegistration {
    <#
      Para a bandeja: o programa companheiro do app (ADR-0054), ou $null se não há. A bandeja consulta `api` a cada poucos
      segundos (conta se achou o programa, recebe se deve ligá-lo) e o sobe escondido, na conta de quem entrou no
      Windows, procurando o programa nos `executaveis` (variáveis do Windows como %LOCALAPPDATA% valem). Se declara
      `ambiente`, é o nome da variável de ambiente pela qual o programa recebe o `host:porta` que o app diz na resposta
      da consulta (`address`), para o servidor subir onde o app o procura.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest)
    $companion = Get-DomusField $Manifest 'companheiro'
    if (-not $companion) { return $null }
    $programs = @(Get-DomusField $companion 'executaveis' | Where-Object { $null -ne $_ } | ForEach-Object { "$_" })
    return [pscustomobject][ordered]@{
        nome        = "$($companion.nome)"
        api         = "http://127.0.0.1:$($Layout.Port)$($companion.api)"
        executaveis = $programs
        argumentos  = "$(Get-DomusField $companion 'argumentos')"
        ambiente    = "$(Get-DomusField $companion 'ambiente')"
    }
}

function Get-DomusUpdateRegistration {
    <# Para a bandeja: onde perguntar se há versão nova e que tela abrir para mostrar (ou $null, sem atualização pelo app). #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest)
    $update = Get-DomusField $Manifest 'atualizacao'
    if (-not $update) { return $null }
    return [pscustomobject][ordered]@{
        api  = "http://127.0.0.1:$($Layout.Port)$($update.api)"
        tela = "http://localhost:$($Layout.Port)$($update.tela)"
    }
}

function Unregister-DomusApp {
    <# Apaga o registro só se ele é desta instalação (a mesma pasta do programa): o de outra, com o mesmo serviço, fica. #>
    param([Parameter(Mandatory)]$Layout)
    if (-not (Test-Path -LiteralPath $Layout.Registration)) { return }
    $app = Get-Content -LiteralPath $Layout.Registration -Raw -Encoding UTF8 | ConvertFrom-Json
    $programa = Get-DomusField $app 'programa'
    if ($programa -and -not (Test-DomusSamePath $programa $Layout.Root)) {
        Write-DomusStep "O registro $($Layout.Registration) é da instalação em ${programa}: fica como está."
        return
    }
    Remove-Item -LiteralPath $Layout.Registration -Force
}

function Test-DomusSamePath([string]$A, [string]$B) {
    if (-not $A -or -not $B) { return $false }
    return [string]::Equals([IO.Path]::GetFullPath($A.Trim().Trim('"')).TrimEnd('\'),
        [IO.Path]::GetFullPath($B.Trim().Trim('"')).TrimEnd('\'), [StringComparison]::OrdinalIgnoreCase)
}

# --- serviço -----------------------------------------------------------------------------

function Test-DomusAdmin {
    $principal = New-Object Security.Principal.WindowsPrincipal ([Security.Principal.WindowsIdentity]::GetCurrent())
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Assert-DomusAdmin {
    if (-not (Test-DomusAdmin)) { throw 'Rode como administrador (instalar e atualizar um serviço do Windows exige).' }
}

function Test-DomusService([string]$ServiceId) { return [bool](Get-Service -Name $ServiceId -ErrorAction SilentlyContinue) }

function Install-DomusService {
    <# Registra o serviço com o WinSW (`setup\<servico>.exe` + `.xml`). #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$Account, [string]$WinSWSource, [string]$TailnetUrl)
    Write-DomusStep "Registrando o serviço $($Layout.ServiceId) ($Account)"
    $exe = Join-DomusPath $Layout.Setup "$($Layout.ServiceId).exe"
    Get-DomusWinSW -Dest $exe -Source $WinSWSource
    Write-DomusServiceXml -Manifest $Manifest -Layout $Layout -Version $Version -Account $Account -TailnetUrl $TailnetUrl
    Invoke-DomusNative -FilePath $exe -Arguments @('install') | Out-Null
}

function Add-DomusStartStopAce {
    <#
      A SDDL do serviço com o direito de iniciar (RP) e parar (WP) para os usuários interativos (IU),
      no fim do DACL e antes do SACL; o resto do descritor fica como está. Nunca dá DC (mudar a
      configuração). Se os usuários interativos já iniciam e param, devolve a mesma SDDL.
    #>
    param([Parameter(Mandatory)][string]$Sddl)
    foreach ($ace in [regex]::Matches($Sddl, '\(A;[^;]*;([A-Z]*);[^;]*;[^;]*;IU\)')) {
        $rights = @([regex]::Matches($ace.Groups[1].Value, '..') | ForEach-Object { $_.Value })
        if ($rights -contains 'RP' -and $rights -contains 'WP') { return $Sddl }
    }
    $new = '(A;;RPWP;;;IU)'
    $sacl = $Sddl.IndexOf('S:')
    if ($sacl -lt 0) { return $Sddl + $new }
    return $Sddl.Substring(0, $sacl) + $new + $Sddl.Substring($sacl)
}

function Grant-DomusStartStop {
    <# Os usuários interativos iniciam e param o serviço sem pedir administrador (a bandeja; ADR-0025, item 7). #>
    param([Parameter(Mandatory)][string]$ServiceId)
    $current = (@(Invoke-DomusNative -FilePath 'sc.exe' -Arguments @('sdshow', $ServiceId) -Quiet) |
            Where-Object { "$_".Trim() } | Select-Object -First 1)
    $current = "$current".Trim()
    if (-not $current) { throw "Não foi possível ler as permissões do serviço $ServiceId." }
    $updated = Add-DomusStartStopAce $current
    if ($updated -eq $current) { return }
    Write-DomusStep 'Dando aos usuários o direito de iniciar e parar o serviço'
    Invoke-DomusNative -FilePath 'sc.exe' -Arguments @('sdset', $ServiceId, $updated) -Quiet | Out-Null
}

function Start-DomusService {
    param([Parameter(Mandatory)][string]$ServiceId)
    Write-DomusStep "Iniciando o serviço $ServiceId"
    Start-Service -Name $ServiceId
}

function Stop-DomusService {
    <# Para e espera parar (o WinSW manda Ctrl+C e dá o prazo do stoptimeout antes de matar). #>
    param([Parameter(Mandatory)][string]$ServiceId, [int]$TimeoutSec = 60)
    $service = Get-Service -Name $ServiceId -ErrorAction SilentlyContinue
    if (-not $service) { throw "O serviço '$ServiceId' não existe." }
    if ($service.Status -ne 'Stopped') {
        Write-DomusStep "Parando o serviço $ServiceId"
        Stop-Service -Name $ServiceId -Force
        $service.WaitForStatus('Stopped', [TimeSpan]::FromSeconds($TimeoutSec))
    }
}

function Get-DomusServiceBinary([string]$ServiceId) {
    <# O executável registrado do serviço (ImagePath), ou $null. #>
    $key = "HKLM:\SYSTEM\CurrentControlSet\Services\$ServiceId"
    return (Get-ItemProperty -LiteralPath $key -Name ImagePath -ErrorAction SilentlyContinue).ImagePath
}

function Test-DomusServiceBinary {
    <# O ImagePath (com ou sem aspas) é o executável esperado? #>
    param([string]$ImagePath, [Parameter(Mandatory)][string]$Expected)
    if (-not $ImagePath) { return $false }
    $path = $ImagePath.Trim()
    if ($path.StartsWith('"')) { $path = $path.Substring(1, $path.IndexOf('"', 1) - 1) }
    return Test-DomusSamePath $path $Expected
}

function Uninstall-DomusService {
    <# Remove o serviço só se ele roda o WinSW desta instalação: um de mesmo nome noutra pasta (a instalação real, vista de um ensaio) fica. #>
    param([Parameter(Mandatory)]$Layout)
    if (-not (Test-DomusService $Layout.ServiceId)) { return }
    $binary = Get-DomusServiceBinary $Layout.ServiceId
    if (-not (Test-DomusServiceBinary -ImagePath $binary -Expected (Join-DomusPath $Layout.Setup "$($Layout.ServiceId).exe"))) {
        Write-DomusStep "O serviço $($Layout.ServiceId) é de outra instalação ($binary): fica como está."
        return
    }
    Stop-DomusService -ServiceId $Layout.ServiceId
    Write-DomusStep "Removendo o serviço $($Layout.ServiceId)"
    $exe = Join-DomusPath $Layout.Setup "$($Layout.ServiceId).exe"
    if (Test-Path -LiteralPath $exe) { Invoke-DomusNative -FilePath $exe -Arguments @('uninstall') | Out-Null }
    else { Invoke-DomusNative -FilePath 'sc.exe' -Arguments @('delete', $Layout.ServiceId) | Out-Null }
}

function Wait-DomusHealth {
    <# Espera o health responder com a versão esperada. Devolve $true/$false. #>
    param([Parameter(Mandatory)][int]$Port, [Parameter(Mandatory)][string]$Path, [Parameter(Mandatory)][string]$ExpectedVersion,
        [int]$TimeoutSec = 120, [int]$IntervalSec = 2)
    $expected = $ExpectedVersion.TrimStart('v')
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    $last = 'sem resposta'
    do {
        try {
            $health = Invoke-RestMethod -Uri "http://127.0.0.1:$Port$Path" -TimeoutSec 5
            $version = Get-DomusField $health 'version'
            if ($version -eq $expected) {
                $details = @(foreach ($name in 'db', 'memoryMb') {
                        $value = Get-DomusField $health $name
                        if ($null -ne $value) { "$name $value" }
                    })
                Write-DomusStep "No ar: versão $version$(if ($details) { ', ' + ($details -join ', ') })"
                return $true
            }
            $last = "versão $version"
        }
        catch { $last = $_.Exception.Message }
        Start-Sleep -Seconds $IntervalSec
    } while ((Get-Date) -lt $deadline)
    Write-Warning "O health não respondeu com a versão $expected em $TimeoutSec s (último: $last)."
    return $false
}

# --- banco: conferência, primeira cópia, backup e restauração --------------------------------

function Invoke-DomusDbCheck {
    <#
      Confere um arquivo do banco com o próprio app da versão (`banco.verificar` do manifesto) e
      devolve as linhas que ele imprime; falha se o app disser que não está íntegro.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$File)
    $command = Get-DomusJavaCommand -Manifest $Manifest -Layout $Layout -Version $Version
    $check = @($Manifest.banco.verificar | ForEach-Object { Resolve-DomusTemplate $_ @{ arquivo = $File } })
    $arguments = @($command.JvmArgs) + @('-jar', $command.Jar) + $check
    return Invoke-DomusNative -FilePath $command.Java -Arguments $arguments -Quiet
}

function Get-DomusFirstInstallSource {
    <#
      De onde viriam os dados na primeira instalação: `primeiraInstalacao.origem` no perfil do usuário
      original (ou `$SourceDir`, a pasta escolhida no instalador), se o banco está lá e quanto ocupa.
    #>
    param([Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$UserProfile, [string]$SourceDir)
    $path = if ($SourceDir) { $SourceDir.TrimEnd('\') } else {
        Resolve-DomusTemplate $Manifest.primeiraInstalacao.origem @{ perfil = $UserProfile.TrimEnd('\') }
    }
    $database = Join-DomusPath $path @($Manifest.banco.arquivos)[0]
    $found = Test-Path -LiteralPath $database
    $bytes = 0
    if ($found) {
        foreach ($file in @($Manifest.primeiraInstalacao.arquivos)) {
            $item = Get-Item -LiteralPath (Join-DomusPath $path $file) -ErrorAction SilentlyContinue
            if ($item) { $bytes += $item.Length }
        }
    }
    return [pscustomobject]@{ Path = $path; Found = $found; SizeMB = [math]::Ceiling($bytes / 1MB) }
}

function Copy-DomusFirstInstallData {
    <#
      Primeira instalação (ADR-0025, item 3): copia os arquivos de `primeiraInstalacao` da pasta do
      usuário original (o instalador elevado pode estar em outro perfil), ou de `$SourceDir`, para
      `dados`, confere o banco (original e cópia dizendo o mesmo) e só então move os originais para
      `guardarEm`, sem apagar nada. Destino que já tem banco: não copia nada.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$UserProfile, [string]$SourceDir)
    $first = $Manifest.primeiraInstalacao
    $database = @($Manifest.banco.arquivos)[0]
    $source = (Get-DomusFirstInstallSource -Manifest $Manifest -UserProfile $UserProfile -SourceDir $SourceDir).Path
    $target = Join-DomusPath $Layout.Data $database
    if (Test-Path -LiteralPath $target) {
        return [pscustomobject]@{ Copied = $false; Reason = "o destino já tem banco ($target)"; Source = $source }
    }
    $sourceDb = Join-DomusPath $source $database
    if (-not (Test-Path -LiteralPath $sourceDb)) {
        # a pasta escolhida no instalador sem o banco é engano, não um pedido para começar vazio
        if ($SourceDir) { throw "A pasta escolhida ($source) não tem o $database." }
        return [pscustomobject]@{ Copied = $false; Reason = "nenhum banco em ${source}: começa vazio"; Source = $source }
    }
    $files = @($first.arquivos | Where-Object { Test-Path -LiteralPath (Join-DomusPath $source $_) })
    Write-DomusStep "Copiando de $source para $($Layout.Data): $($files -join ', ')"
    foreach ($file in $files) { Copy-Item -LiteralPath (Join-DomusPath $source $file) -Destination (Join-DomusPath $Layout.Data $file) }
    try {
        $original = @(Invoke-DomusDbCheck -Layout $Layout -Manifest $Manifest -Version $Version -File $sourceDb)
        $copy = @(Invoke-DomusDbCheck -Layout $Layout -Manifest $Manifest -Version $Version -File $target)
        if (($original -join "`n") -ne ($copy -join "`n")) {
            throw "A cópia do banco não confere com o original (original: $($original -join ', '); cópia: $($copy -join ', '))."
        }
    }
    catch {
        foreach ($file in @(@($files) + @($Manifest.banco.arquivos) | Select-Object -Unique)) {
            Remove-Item -LiteralPath (Join-DomusPath $Layout.Data $file) -Force -ErrorAction SilentlyContinue
        }
        throw
    }
    Write-DomusStep "Banco conferido: $($copy -join ', ')"
    $keep = Join-DomusPath $source $first.guardarEm
    if (Test-Path -LiteralPath $keep) {
        # nunca sobrescreve o que já foi guardado: uma pasta nova ao lado
        $keep = "$keep-$((Get-Date).ToString('yyyyMMdd-HHmmss'))"
    }
    New-Item -ItemType Directory -Force -Path $keep | Out-Null
    # relida agora: a conferência de um banco em WAL cria o -wal e o -shm, que vão junto com ele
    $toMove = @(@($first.arquivos) + @($Manifest.banco.arquivos) | Select-Object -Unique |
            Where-Object { Test-Path -LiteralPath (Join-DomusPath $source $_) })
    foreach ($file in $toMove) { Move-Item -LiteralPath (Join-DomusPath $source $file) -Destination (Join-DomusPath $keep $file) }
    Write-DomusStep "Originais guardados em $keep (podem ser apagados depois de conferir o app instalado)"
    return [pscustomobject]@{ Copied = $true; Reason = $null; Source = $source; Kept = $keep; Check = $copy }
}

function Backup-DomusDatabase {
    <#
      Cópia dos arquivos do banco (serviço parado) numa pasta `<horário>-v<versão>` em `$Root`
      (padrão: `backups\antes-de-atualizar`), guardando as 3 mais recentes dela.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$FromVersion,
        [string]$Root)
    if (-not $Root) { $Root = $Layout.Backups }
    $dir = Join-DomusPath $Root ("{0}-v{1}" -f (Get-Date).ToString('yyyyMMdd-HHmmss-fff'), $FromVersion)
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    foreach ($file in @($Manifest.banco.arquivos)) {
        $path = Join-DomusPath $Layout.Data $file
        if (Test-Path -LiteralPath $path) { Copy-Item -LiteralPath $path -Destination (Join-DomusPath $dir $file) }
    }
    $all = @(Get-ChildItem -LiteralPath $Root -Directory | Sort-Object Name -Descending)
    $all | Select-Object -Skip $script:BackupsToKeep | ForEach-Object { Remove-Item -LiteralPath $_.FullName -Recurse -Force }
    return $dir
}

function Restore-DomusDatabase {
    <# Volta os arquivos do banco do backup (os que não estavam no backup são apagados). #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$BackupDir)
    Write-DomusStep "Restaurando o banco de $BackupDir"
    foreach ($file in @($Manifest.banco.arquivos)) {
        $path = Join-DomusPath $Layout.Data $file
        $saved = Join-DomusPath $BackupDir $file
        if (Test-Path -LiteralPath $saved) { Copy-Item -LiteralPath $saved -Destination $path -Force }
        elseif (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Force }
    }
}

# --- Tailscale: o acesso pelo celular (ADR-0025, itens 6 e 11) ----------------------------------
# Todo instalador do Domus garante o Tailscale e publica o app no mesmo número da porta local
# (https://<pc>.<tailnet>.ts.net:<porta>), nunca por cima de outro app. Porte do Stemma.

function Get-DomusTailscaleExe {
    $default = if ($env:ProgramFiles) { Join-DomusPath $env:ProgramFiles 'Tailscale' 'tailscale.exe' }
    if ($default -and (Test-Path -LiteralPath $default)) { return $default }
    $command = Get-Command tailscale -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { return $command.Source }
    return $null
}

function Get-DomusTailscaleOutput([string[]]$Arguments) {
    <# A saída de um comando de leitura do Tailscale (vazia se ele não responde). #>
    $exe = Get-DomusTailscaleExe
    if (-not $exe) { return '' }
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { return (@(& $exe @Arguments 2>$null) -join "`n") }
    finally { $ErrorActionPreference = $previous }
}

function ConvertFrom-DomusTailscaleStatus {
    <#
      `tailscale status --json` → o estado para o instalador: needslogin | stopped | starting |
      nohttps (o tailnet sem certificados HTTPS) | ready, com o nome HTTPS do PC e o link de login.
    #>
    param([Parameter(Mandatory)][AllowEmptyString()][string]$Json)
    $status = $Json | ConvertFrom-Json
    $self = Get-DomusField $status 'Self'
    $dnsName = if ($self) { "$(Get-DomusField $self 'DNSName')".TrimEnd('.') } else { '' }
    $certDomains = @(Get-DomusField $status 'CertDomains' | Where-Object { $_ })
    $authUrl = "$(Get-DomusField $status 'AuthURL')"
    $state = switch ("$(Get-DomusField $status 'BackendState')") {
        'Running' { if ($certDomains.Count -gt 0) { 'ready' } else { 'nohttps' } }
        'NeedsLogin' { 'needslogin' }
        'NeedsMachineAuth' { 'needslogin' }
        'NoState' { 'needslogin' }
        'Stopped' { 'stopped' }
        default { 'starting' }
    }
    $hostName = if ($certDomains.Count -gt 0) { "$($certDomains[0])" } else { $dnsName }
    return [pscustomobject]@{ State = $state; Host = $hostName; AuthUrl = $authUrl }
}

function Get-DomusTailscaleState {
    if (-not (Get-DomusTailscaleExe)) { return [pscustomobject]@{ State = 'missing'; Host = ''; AuthUrl = '' } }
    $json = Get-DomusTailscaleOutput @('status', '--json')
    if (-not $json.Trim()) { return [pscustomobject]@{ State = 'starting'; Host = ''; AuthUrl = '' } }
    try { return ConvertFrom-DomusTailscaleStatus -Json $json }
    catch { return [pscustomobject]@{ State = 'starting'; Host = ''; AuthUrl = '' } }
}

function Test-DomusTailscaleUnattended {
    <#
      `tailscale debug prefs` → o Tailscale fica conectado sem ninguém logado (o Unattended Mode do
      Windows, ForceDaemon)? Sem isso, depois de um reinício o serviço do app sobe, mas o celular não
      o alcança até alguém fazer login.
    #>
    param([AllowEmptyString()][AllowNull()][string]$PrefsJson)
    if (-not $PrefsJson -or -not $PrefsJson.Trim()) { return $false }
    try { $prefs = $PrefsJson | ConvertFrom-Json }
    catch { return $false }
    return [bool](Get-DomusField $prefs 'ForceDaemon')
}

function Install-DomusTailscale {
    <# O MSI oficial (versão e SHA256 fixados acima), em silêncio; o MSI é apagado no fim, instalando ou não. #>
    param([string]$DownloadDir = (Join-DomusPath ([IO.Path]::GetTempPath()) 'domus-tailscale'))
    New-DomusFolder $DownloadDir
    $msi = Join-DomusPath $DownloadDir (($script:TailscaleMsiUrl -split '/')[-1])
    try {
        Write-DomusStep 'Baixando o Tailscale'
        Invoke-DomusDownload -Url $script:TailscaleMsiUrl -Dest $msi
        Assert-DomusSha256 -Path $msi -Expected $script:TailscaleMsiSha256
        Write-DomusStep 'Instalando o Tailscale'
        $process = Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', "`"$msi`"", '/qn', '/norestart') -Wait -PassThru
        if (@(0, 3010) -notcontains $process.ExitCode) { throw "A instalação do Tailscale falhou (código $($process.ExitCode))." }
    }
    finally { Remove-Item -LiteralPath $msi -Force -ErrorAction SilentlyContinue }
}

function Get-DomusServeTarget([int]$Port) { return "http://127.0.0.1:$Port" }

function ConvertFrom-DomusServeStatus {
    <#
      `tailscale serve status --json` → o que a porta HTTPS `$HttpsPort` publica: o proxy do "/",
      '(outro)' (site que não é um proxy simples), '(outro: TCP)' (encaminhamento TCP),
      '(desconhecido)' (saída que não é JSON) ou $null se está livre.
    #>
    param([AllowEmptyString()][AllowNull()][string]$Json, [Parameter(Mandatory)][int]$HttpsPort)
    if (-not $Json -or -not $Json.Trim()) { return $null }
    try { $status = $Json | ConvertFrom-Json }
    catch { return '(desconhecido)' }
    if (-not $status) { return $null }
    $web = Get-DomusField $status 'Web'
    if ($web) {
        foreach ($site in $web.PSObject.Properties) {
            if ($site.Name -notmatch ":$HttpsPort$") { continue }
            $handlers = Get-DomusField $site.Value 'Handlers'
            $root = if ($handlers) { Get-DomusField $handlers '/' } else { $null }
            $proxy = if ($root) { Get-DomusField $root 'Proxy' } else { $null }
            if ($proxy) { return "$proxy" }
            return '(outro)'
        }
    }
    $tcp = Get-DomusField $status 'TCP'
    if ($tcp -and (Get-DomusField $tcp "$HttpsPort")) { return '(outro: TCP)' }
    return $null
}

function Get-DomusServeJson { return Get-DomusTailscaleOutput @('serve', 'status', '--json') }

function Get-DomusServePortState {
    <# Regra única (instalar, atualizar, desinstalar): a porta no tailnet está 'free', é deste app ('ours') ou de outro ('other'). #>
    param([AllowEmptyString()][AllowNull()][string]$Target, [Parameter(Mandatory)][int]$Port)
    if (-not $Target) { return 'free' }
    if ($Target -eq (Get-DomusServeTarget $Port)) { return 'ours' }
    return 'other'
}

function Connect-DomusTailscale {
    <#
      Decide e liga o acesso pelo celular: com o Tailscale pronto, publica a porta do app no mesmo
      número do tailnet, se ela estiver livre ou já for dele. Nunca falha a instalação por causa do
      Tailscale: sem ele pronto, devolve o que `$Current` (o install.json) já tinha; com a porta de
      outro app, fica sem endereço. Devolve {Url, ByInstaller} (ByInstaller: foi o instalador que ligou).
    #>
    param([Parameter(Mandatory)][int]$Port, $Current, [switch]$Skip)
    $keep = [pscustomobject]@{ Url = $null; ByInstaller = $false }
    if ($Current) {
        $keep.Url = Get-DomusField $Current 'tailnet'
        $keep.ByInstaller = [bool](Get-DomusField $Current 'serveByInstaller')
    }
    if ($Skip) { return $keep }
    $state = Get-DomusTailscaleState
    if ($state.State -ne 'ready') {
        Write-Warning "O Tailscale não está pronto ($($state.State)): o acesso pelo celular fica como estava."
        return $keep
    }
    $url = "https://$($state.Host):$Port"
    $target = ConvertFrom-DomusServeStatus -Json (Get-DomusServeJson) -HttpsPort $Port
    switch (Get-DomusServePortState -Target $target -Port $Port) {
        'ours' {
            Write-DomusStep "Já publicado no Tailscale: $url"
            return [pscustomobject]@{ Url = $url; ByInstaller = $keep.ByInstaller }
        }
        'other' {
            Write-Warning "A porta $Port do Tailscale já publica '$target', de outro app: este fica sem o endereço do celular."
            return [pscustomobject]@{ Url = $null; ByInstaller = $false }
        }
    }
    try {
        Write-DomusStep "Publicando no Tailscale: $url"
        Invoke-DomusNative -FilePath (Get-DomusTailscaleExe) -Arguments @('serve', '--bg', "--https=$Port", (Get-DomusServeTarget $Port)) | Out-Null
        return [pscustomobject]@{ Url = $url; ByInstaller = $true }
    }
    catch {
        Write-Warning "Não foi possível publicar no Tailscale: $($_.Exception.Message)"
        return [pscustomobject]@{ Url = $null; ByInstaller = $false }
    }
}

function Disable-DomusTailscaleServe {
    <#
      Desliga a porta no tailnet só se foi o instalador que ligou (`$Info.serveByInstaller`), se ela
      ainda aponta para este app e se ninguém mais escuta a porta local (chame depois de remover o
      serviço: alguém escutando é outra instalação no mesmo endereço).
    #>
    param([Parameter(Mandatory)][int]$Port, $Info)
    if (-not $Info -or -not (Get-DomusField $Info 'serveByInstaller')) { return }
    $exe = Get-DomusTailscaleExe
    if (-not $exe) { return }
    $target = ConvertFrom-DomusServeStatus -Json (Get-DomusServeJson) -HttpsPort $Port
    switch (Get-DomusServePortState -Target $target -Port $Port) {
        'free' { return }
        'other' { Write-DomusStep "A porta $Port do Tailscale publica '$target', não este app: fica como está."; return }
    }
    if ((Get-DomusListeningPorts).ContainsKey($Port)) {
        Write-DomusStep "A porta $Port continua em uso: outra instalação usa o mesmo endereço no Tailscale, que fica como está."
        return
    }
    Write-DomusStep "Desligando o tailscale serve da $Port"
    Invoke-DomusNative -FilePath $exe -Arguments @('serve', "--https=$Port", 'off') | Out-Null
}

# --- instalador (Inno Setup) ---------------------------------------------------------------

function ConvertTo-DomusInnoString([string]$Value) { return '"' + $Value.Replace('"', '""') + '"' }

function New-DomusInnoDefines {
    <# O que o .iss sabe do app, como `#define` (o installer\build.ps1 grava num arquivo incluído pelo domus.iss). #>
    param([Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version)
    $defines = [ordered]@{
        AppGuid        = $Manifest.appId
        AppId          = $Manifest.id
        AppName        = $Manifest.nome
        AppDescription = "$(Get-DomusField $Manifest 'descricao')"
        AppVersion     = $Version.TrimStart('v')
        AppService     = $Manifest.servico
        AppPort        = $Manifest.porta
        AppTestPort    = $Manifest.portaEnsaio
        AppExe         = "$($Manifest.nome).exe"
        AppHealth      = $Manifest.health
        # vazio: o app não atualiza pelo app (sem a tela do token)
        AppRepository  = "$(Get-DomusField (Get-DomusField $Manifest 'atualizacao') 'repositorio')"
    }
    # o atalho extra do Menu Iniciar (o primeiro de atalhosExtras); vazio: o app não tem
    $shortcut = @(Get-DomusField $Manifest 'atalhosExtras' | Where-Object { $null -ne $_ }) | Select-Object -First 1
    $defines.AppShortcutName = $(if ($shortcut) { "$($Manifest.nome) · $($shortcut.nome)" } else { '' })
    $defines.AppShortcutScript = $(if ($shortcut) { "$($shortcut.script)" } else { '' })
    $lines = @('; Gerado pelo installer\build.ps1 a partir do deploy\app.json: não edite.')
    foreach ($key in $defines.Keys) { $lines += "#define $key $(ConvertTo-DomusInnoString "$($defines[$key])")" }
    return ($lines -join "`r`n") + "`r`n"
}

function Get-DomusFolderSizeKb {
    <# Tamanho de uma pasta em KB (o EstimatedSize de "Adicionar ou remover programas"); 0 se não existe. #>
    param([Parameter(Mandatory)][string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) { return 0 }
    $bytes = (Get-ChildItem -LiteralPath $Path -Recurse -File -Force -ErrorAction SilentlyContinue | Measure-Object -Property Length -Sum).Sum
    return [int64][math]::Ceiling([double]$bytes / 1KB)
}

# --- versões no disco, downloads e logs ------------------------------------------------------

function Install-DomusVersion {
    <# Copia o pacote para `versoes\vX.Y.Z` (por uma pasta temporária, para não deixar meia versão). #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][string]$PackageDir, [Parameter(Mandatory)][string]$Version)
    $dest = Get-DomusVersionDir $Layout $Version
    if (Test-Path -LiteralPath $dest) { throw "A versão $Version já existe em $dest." }
    $tmp = Join-DomusPath $Layout.Versions ".tmp-v$Version"
    if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Recurse -Force }
    Write-DomusStep "Copiando a versão $Version para $dest"
    Copy-Item -LiteralPath $PackageDir -Destination $tmp -Recurse
    Rename-Item -LiteralPath $tmp -NewName ([IO.Path]::GetFileName($dest))
    return $dest
}

function Remove-DomusOldVersions {
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][string]$Current, [string]$Previous)
    $names = @(Get-ChildItem -LiteralPath $Layout.Versions -Directory | ForEach-Object Name)
    foreach ($name in (Select-DomusVersionsToRemove -Names $names -Current $Current -Previous $Previous)) {
        Write-DomusStep "Removendo a versão antiga $name"
        Remove-Item -LiteralPath (Join-DomusPath $Layout.Versions $name) -Recurse -Force
    }
}

function Clear-DomusDownloads {
    param([Parameter(Mandatory)]$Layout)
    if (Test-Path -LiteralPath $Layout.Downloads) {
        Get-ChildItem -LiteralPath $Layout.Downloads -Force | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
    }
}

function Remove-DomusOldInstallerLogs {
    <# Guarda os `$Keep` logs do instalador mais recentes (`instalador-*.log`). #>
    param([Parameter(Mandatory)][string]$Dir, [int]$Keep = 10)
    if (-not (Test-Path -LiteralPath $Dir)) { return }
    Get-ChildItem -LiteralPath $Dir -File -Filter 'instalador-*.log' | Sort-Object LastWriteTime -Descending |
        Select-Object -Skip $Keep | Remove-Item -Force
}

# --- atualização pelo app (ADR-0025, item 8) ----------------------------------------------------
# O app grava o pedido (`atualizacao\pedido.json`, só a versão) e dispara a tarefa `Atualizar`
# (SYSTEM, sob demanda). A tarefa roda o `Invoke-DomusAppUpdate`: baixa o instalador dessa versão
# da release, confere o SHA256, roda em silêncio, grava `atualizacao\resultado.json` e apaga o
# download. O repositório vem do manifesto (em Program Files), nunca do pedido: o serviço escolhe só
# qual versão publicada, não o que o SYSTEM roda.

function Get-DomusAppUpdateArguments {
    <# A linha de comando da tarefa `Atualizar`: o setup.ps1 que o instalador deixou em `setup\`. #>
    param([Parameter(Mandatory)]$Layout)
    $setup = Join-DomusPath $Layout.Setup 'setup.ps1'
    return "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$setup`" -Mode AppUpdate -Root `"$($Layout.Root)`""
}

function Add-DomusTaskAce {
    <#
      A SDDL da tarefa com leitura e execução (GRGX) para o SID (a conta virtual do serviço), no fim
      do DACL e antes do SACL. Se o SID já lê e executa, devolve a mesma SDDL.
    #>
    param([Parameter(Mandatory)][string]$Sddl, [Parameter(Mandatory)][string]$Sid)
    foreach ($ace in [regex]::Matches($Sddl, '\(A;[^;]*;([^;]*);[^;]*;[^;]*;' + [regex]::Escape($Sid) + '\)')) {
        $rights = $ace.Groups[1].Value
        if ($rights -eq 'GA' -or ($rights -match 'GR' -and $rights -match 'GX') -or $rights -match '^0x') { return $Sddl }
    }
    $new = "(A;;GRGX;;;$Sid)"
    if ($Sddl -notmatch 'D:') { $Sddl = 'D:' + $Sddl }
    $sacl = $Sddl.IndexOf('S:')
    if ($sacl -lt 0) { return $Sddl + $new }
    return $Sddl.Substring(0, $sacl) + $new + $Sddl.Substring($sacl)
}

function Get-DomusScheduler {
    $scheduler = New-Object -ComObject 'Schedule.Service'
    $scheduler.Connect()
    return $scheduler
}

function Grant-DomusTaskRun {
    <#
      A conta do serviço pode disparar a tarefa (`schtasks /run`): ACE no descritor dela, pelo COM do
      Agendador (o PowerShell não tem cmdlet para isso). Verificado no ensaio da I2.
    #>
    param([Parameter(Mandatory)][string]$TaskPath, [Parameter(Mandatory)][string]$TaskName, [Parameter(Mandatory)][string]$Sid)
    $task = (Get-DomusScheduler).GetFolder($TaskPath.TrimEnd('\')).GetTask($TaskName)
    $current = $task.GetSecurityDescriptor(4)  # só o DACL
    $updated = Add-DomusTaskAce -Sddl $current -Sid $Sid
    if ($updated -ne $current) { $task.SetSecurityDescriptor($updated, 0) }
}

function Register-DomusTasks {
    <#
      Cria (ou recria) as tarefas da atualização pelo app: `Atualizar` (SYSTEM, sob demanda, até
      30 min, uma por vez), que a conta virtual do serviço pode disparar, e `Bandeja` (o grupo
      Usuários, na sessão de quem está logado), que reabre o ícone depois (como SYSTEM o instalador
      não abre nada na sessão do usuário). Sem `atualizacao` no manifesto, nada.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Account)
    if (-not $Layout.UpdateTask) { return }
    Write-DomusStep "Registrando as tarefas de atualização em $($Layout.TaskPath)"
    $update = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument (Get-DomusAppUpdateArguments -Layout $Layout)
    $system = New-ScheduledTaskPrincipal -UserId $script:SidSystem -LogonType ServiceAccount -RunLevel Highest
    $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
        -ExecutionTimeLimit (New-TimeSpan -Minutes 30) -MultipleInstances IgnoreNew
    Register-ScheduledTask -TaskPath $Layout.TaskPath -TaskName $Layout.UpdateTask -Action $update -Principal $system `
        -Settings $settings -Description "Atualiza o $($Manifest.nome) para a versão que o app mostrou." -Force | Out-Null
    if ($Account -eq 'virtual') {
        Grant-DomusTaskRun -TaskPath $Layout.TaskPath -TaskName $Layout.UpdateTask -Sid (Get-DomusServiceSid $Layout.ServiceId)
    }

    $tray = New-ScheduledTaskAction -Execute $Layout.TrayExe -Argument "--registro `"$($Layout.Registration)`""
    $users = New-ScheduledTaskPrincipal -GroupId $script:SidUsers -RunLevel Limited
    $traySettings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
        -ExecutionTimeLimit ([TimeSpan]::Zero) -MultipleInstances IgnoreNew
    Register-ScheduledTask -TaskPath $Layout.TaskPath -TaskName $Layout.TrayTask -Action $tray -Principal $users `
        -Settings $traySettings -Description "Abre o ícone do $($Manifest.nome) na bandeja depois de atualizar pelo app." -Force | Out-Null
}

function Test-DomusTaskOwned {
    <# A tarefa é desta instalação: a ação dela aponta para dentro desta raiz (a de um ensaio, não). #>
    param([Parameter(Mandatory)]$Task, [Parameter(Mandatory)]$Layout)
    foreach ($action in @($Task.Actions)) {
        $text = "$($action.Execute) $($action.Arguments)"
        if ($text.IndexOf($Layout.Root.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase) -ge 0) { return $true }
    }
    return $false
}

function Unregister-DomusTasks {
    <# Remove as tarefas desta instalação (as de outra, com o mesmo nome, ficam) e a pasta delas, se ficar vazia. #>
    param([Parameter(Mandatory)]$Layout)
    if (-not $Layout.UpdateTask) { return }
    foreach ($name in $Layout.UpdateTask, $Layout.TrayTask) {
        $task = Get-ScheduledTask -TaskPath $Layout.TaskPath -TaskName $name -ErrorAction SilentlyContinue
        if (-not $task) { continue }
        if (-not (Test-DomusTaskOwned -Task $task -Layout $Layout)) {
            Write-DomusStep "A tarefa $($Layout.TaskPath)$name é de outra instalação: fica como está."
            continue
        }
        Unregister-ScheduledTask -TaskPath $Layout.TaskPath -TaskName $name -Confirm:$false
    }
    try {
        $scheduler = Get-DomusScheduler
        $folder = $scheduler.GetFolder($Layout.TaskPath.TrimEnd('\'))
        if ($folder.GetTasks(1).Count -eq 0 -and $folder.GetFolders(0).Count -eq 0) {
            $scheduler.GetFolder([IO.Path]::GetDirectoryName($Layout.TaskPath.TrimEnd('\'))).DeleteFolder($folder.Name, 0)
        }
    }
    catch { Write-Verbose "Pasta das tarefas: $($_.Exception.Message)" }
}

function Assert-DomusNoReparsePoint {
    <#
      A pasta `atualizacao` é do serviço (ele grava o pedido nela), e a tarefa roda como SYSTEM: se ela
      (ou o arquivo) virou junção ou link, a tarefa poderia ler ou gravar outro arquivo do sistema.
      Recusa, em vez de seguir.
    #>
    param([Parameter(Mandatory)][string[]]$Path)
    foreach ($item in $Path) {
        $found = Get-Item -LiteralPath $item -Force -ErrorAction SilentlyContinue
        if ($found -and ($found.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "$item é um link ou uma junção: a atualização não segue links na pasta do serviço."
        }
    }
}

function Read-DomusUpdateRequest {
    <# O pedido que o app gravou: {Version, RequestedAt} (o instante volta igual no resultado). #>
    param([Parameter(Mandatory)]$Layout)
    Assert-DomusNoReparsePoint $Layout.Updates, $Layout.UpdateRequest
    if (-not (Test-Path -LiteralPath $Layout.UpdateRequest)) { throw 'o app não pediu nenhuma versão (sem o pedido.json).' }
    $request = Get-Content -LiteralPath $Layout.UpdateRequest -Raw -Encoding UTF8 | ConvertFrom-Json
    $version = "$(Get-DomusField $request 'versao')"
    if (-not (ConvertTo-DomusVersion $version)) { throw "o pedido traz uma versão inválida ('$version')." }
    return [pscustomobject]@{ Version = $version; RequestedAt = "$(Get-DomusField $request 'pedidoEm')" }
}

function Read-DomusUpdateToken {
    <# O token fino do GitHub (`githubToken=` no atualizacao.properties de `dados`). #>
    param([Parameter(Mandatory)]$Layout)
    if (-not (Test-Path -LiteralPath $Layout.TokenFile)) { throw "sem o token do GitHub ($($Layout.TokenFile))." }
    foreach ($line in (Get-Content -LiteralPath $Layout.TokenFile -Encoding UTF8)) {
        if ("$line".TrimStart([char]0xFEFF) -match '^\s*githubToken\s*[=:]\s*(\S+)\s*$') { return $Matches[1] }
    }
    throw "sem githubToken em $($Layout.TokenFile)."
}

function Get-DomusGitHubHeaders([string]$Token, [string]$Accept = 'application/vnd.github+json') {
    return @{ Authorization = "Bearer $Token"; Accept = $Accept; 'User-Agent' = 'Domus'; 'X-GitHub-Api-Version' = '2022-11-28' }
}

function Invoke-DomusGitHubApi {
    param([Parameter(Mandatory)][string]$Url, [Parameter(Mandatory)][string]$Token)
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    return Invoke-RestMethod -Uri $Url -Headers (Get-DomusGitHubHeaders $Token) -UseBasicParsing -TimeoutSec 30
}

function Get-DomusReleaseInstaller {
    <# Os assets do instalador e do SHA256 dele na release da versão: {Exe, Sha} (com `url` e `name`). #>
    param([Parameter(Mandatory)][string]$Repository, [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$Prefix, [Parameter(Mandatory)][string]$Token)
    $tag = 'v' + $Version.TrimStart('v')
    $release = Invoke-DomusGitHubApi -Url "https://api.github.com/repos/$Repository/releases/tags/$tag" -Token $Token
    $name = "$Prefix$tag.exe"
    $exe = @($release.assets) | Where-Object { $_.name -eq $name } | Select-Object -First 1
    $sha = @($release.assets) | Where-Object { $_.name -eq "$name.sha256" } | Select-Object -First 1
    if (-not $exe -or -not $sha) { throw "a release $tag não tem o $name e o $name.sha256 anexados." }
    return [pscustomobject]@{ Exe = $exe; Sha = $sha; Tag = $tag }
}

function Save-DomusGitHubAsset {
    <#
      Baixa um asset de repositório privado: a API responde com um redirecionamento para um endereço
      temporário já assinado (fora do GitHub). O token vai só na primeira requisição, sem seguir o
      redirecionamento, e o endereço assinado é baixado sem ele: o token não sai do GitHub, e o
      download não depende de o destino aceitar ou recusar o `Authorization` (o S3 antigo recusava).
    #>
    param([Parameter(Mandatory)][string]$Url, [Parameter(Mandatory)][string]$Token, [Parameter(Mandatory)][string]$Dest)
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $request = [Net.HttpWebRequest]::Create($Url)
    $request.AllowAutoRedirect = $false
    $request.UserAgent = 'Domus'
    $request.Accept = 'application/octet-stream'
    $request.Timeout = 30000
    $request.Headers.Add('Authorization', "Bearer $Token")
    $request.Headers.Add('X-GitHub-Api-Version', '2022-11-28')
    $response = $request.GetResponse()
    try {
        $status = [int]$response.StatusCode
        if ($status -ge 300 -and $status -lt 400) {
            $location = $response.Headers['Location']
            if (-not $location) { throw "o GitHub redirecionou $Url sem dizer para onde." }
            Invoke-DomusDownload -Url $location -Dest $Dest
            return
        }
        $out = [IO.File]::Create($Dest)
        try { $response.GetResponseStream().CopyTo($out) } finally { $out.Dispose() }
    }
    finally { $response.Dispose() }
}

function Get-DomusSha256FromFile {
    <# O hash de um `.sha256` (`<hash>  <arquivo>` ou só o hash). #>
    param([Parameter(Mandatory)][string]$Path)
    $hash = ((Get-Content -LiteralPath $Path -Raw -Encoding UTF8).Trim() -split '\s+')[0]
    if ($hash -notmatch '^[0-9a-fA-F]{64}$') { throw "$([IO.Path]::GetFileName($Path)) não traz um SHA256." }
    return $hash.ToLowerInvariant()
}

function Get-DomusAppInstaller {
    <#
      O instalador da versão pedida em `downloads` (esvaziada antes), conferido pelo SHA256 publicado
      ao lado. Com `-InstallerPath` (ensaio, sem publicar release), usa esse, conferido se houver o
      `.sha256` ao lado.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version,
        [string]$InstallerPath)
    if ($InstallerPath) {
        $exe = (Resolve-Path -LiteralPath $InstallerPath).Path
        if (Test-Path -LiteralPath "$exe.sha256") { Assert-DomusSha256 -Path $exe -Expected (Get-DomusSha256FromFile "$exe.sha256") }
        return $exe
    }
    $token = Read-DomusUpdateToken -Layout $Layout
    $asset = Get-DomusReleaseInstaller -Repository $Layout.Repository -Version $Version -Prefix "$($Manifest.nome)-Setup-" -Token $token
    New-DomusFolder $Layout.Downloads
    Clear-DomusDownloads -Layout $Layout
    $exe = Join-DomusPath $Layout.Downloads $asset.Exe.name
    Write-DomusStep "Baixando o instalador $($asset.Tag)"
    Save-DomusGitHubAsset -Url $asset.Sha.url -Token $token -Dest "$exe.sha256"
    Save-DomusGitHubAsset -Url $asset.Exe.url -Token $token -Dest $exe
    Assert-DomusSha256 -Path $exe -Expected (Get-DomusSha256FromFile "$exe.sha256")
    return $exe
}

function Invoke-DomusInstaller {
    <# Roda o instalador e devolve o código de saída. #>
    param([Parameter(Mandatory)][string]$Path, [Parameter(Mandatory)][string[]]$Arguments)
    $process = Start-Process -FilePath $Path -ArgumentList $Arguments -PassThru -WindowStyle Hidden
    # WaitForExit, e não -Wait: o -Wait do 5.1 espera também os processos que sobram (a bandeja, o serviço)
    $process.WaitForExit()
    return $process.ExitCode
}

function ConvertFrom-DomusInstallerResult {
    <# O arquivo do /RESULTFILE= do instalador: `ok|1.2.0` ou `erro|motivo`. #>
    param([AllowEmptyString()][string]$Text)
    $line = "$Text".Trim().TrimStart([char]0xFEFF)
    $bar = $line.IndexOf('|')
    if ($bar -lt 0) { return [pscustomobject]@{ Ok = $false; Text = $null } }
    $value = $line.Substring($bar + 1).Trim()
    return [pscustomobject]@{ Ok = ($line.Substring(0, $bar) -eq 'ok'); Text = $(if ($value) { $value } else { $null }) }
}

function Get-DomusAppUpdateInstallerArguments {
    <# Silencioso, sem bandeja (é SYSTEM), nesta instalação (raiz, dados, serviço e porta: um ensaio atualiza o ensaio). #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][string]$ResultFile, [Parameter(Mandatory)][string]$Log,
        [switch]$SimulateFailure)
    $arguments = @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/NOTRAY', "/ROOT=`"$($Layout.Root)`"",
        "/DATAROOT=`"$($Layout.DataRoot)`"", "/SERVICEID=$($Layout.ServiceId)", "/PORT=$($Layout.Port)",
        "/RESULTFILE=`"$ResultFile`"", "/LOG=`"$Log`"")
    if ($SimulateFailure) { $arguments += '/SIMULATEFAILURE' }
    return $arguments
}

function Write-DomusUpdateResult {
    <#
      O resultado para o app (`resultado.json`), com o instante do pedido que ele atende. A pasta é do
      serviço: nada de seguir link (o arquivo anterior é apagado antes, e um link nele some, sem tocar o
      destino).
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)][bool]$Ok, [string]$Version, [string]$Reason, [string]$RequestedAt)
    Assert-DomusNoReparsePoint $Layout.Updates
    if (Test-Path -LiteralPath $Layout.UpdateResult) { Remove-Item -LiteralPath $Layout.UpdateResult -Force }
    Write-DomusJson $Layout.UpdateResult ([pscustomobject][ordered]@{
            ok       = $Ok
            versao   = $(if ($Version) { $Version } else { $null })
            motivo   = $(if ($Reason) { $Reason } else { $null })
            pedidoEm = $(if ($RequestedAt) { $RequestedAt } else { $null })
            quando   = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ss.fffZ', [Globalization.CultureInfo]::InvariantCulture)
        })
}

function Invoke-DomusAppUpdate {
    <#
      A tarefa `Atualizar`: a versão do pedido → instalador dela (baixado e conferido) → instalação
      silenciosa (backup, versão nova e volta automática são do instalador) → `resultado.json` → apaga
      o download → reabre a bandeja. Não lança: o resultado vai para o arquivo, que o app lê.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [string]$InstallerPath, [switch]$SimulateFailure)
    $request = $null
    $ok = $false
    $reason = $null
    try {
        try {
            $request = Read-DomusUpdateRequest -Layout $Layout
            $exe = Get-DomusAppInstaller -Layout $Layout -Manifest $Manifest -Version $request.Version -InstallerPath $InstallerPath
            $tag = 'v' + $request.Version.TrimStart('v')
            # o resultado do instalador fica em `downloads` (só administradores escrevem), não na pasta do serviço
            New-DomusFolder $Layout.Downloads
            $installerResult = Join-DomusPath $Layout.Downloads 'instalador.txt'
            if (Test-Path -LiteralPath $installerResult) { Remove-Item -LiteralPath $installerResult -Force }
            New-DomusFolder $Layout.Logs
            $log = Join-DomusPath $Layout.Logs "update-$tag.log"
            Write-DomusStep "Rodando o instalador $tag"
            $code = Invoke-DomusInstaller -Path $exe -Arguments (Get-DomusAppUpdateInstallerArguments -Layout $Layout `
                    -ResultFile $installerResult -Log $log -SimulateFailure:$SimulateFailure)
            $text = if (Test-Path -LiteralPath $installerResult) { Get-Content -LiteralPath $installerResult -Raw -Encoding UTF8 } else { '' }
            if (Test-Path -LiteralPath $installerResult) { Remove-Item -LiteralPath $installerResult -Force }
            $result = ConvertFrom-DomusInstallerResult $text
            if ($code -eq 0 -and $result.Ok) { $ok = $true }
            elseif ($result.Text -and -not $result.Ok) { $reason = $result.Text }
            else { $reason = "O instalador da $tag parou com o código $code. Veja $log." }
        }
        catch { $reason = "A atualização não começou: $($_.Exception.Message.TrimEnd('.'))." }
    }
    finally { Clear-DomusDownloads -Layout $Layout }
    Write-DomusStep $(if ($ok) { "Atualizado para a $($request.Version)" } else { "Falhou: $reason" })
    $version = if ($request) { $request.Version } else { $null }
    $requestedAt = if ($request) { $request.RequestedAt } else { $null }
    try { Write-DomusUpdateResult -Layout $Layout -Ok $ok -Version $version -Reason $reason -RequestedAt $requestedAt }
    catch { Write-Warning "Não deu para gravar o resultado: $($_.Exception.Message)" }
    try { if ($Layout.TrayTask) { Start-ScheduledTask -TaskPath $Layout.TaskPath -TaskName $Layout.TrayTask } }
    catch { Write-Warning "Ícone da bandeja: $($_.Exception.Message)" }
    return [pscustomobject]@{ Ok = $ok; Version = $version; Reason = $reason }
}

# --- fluxos: instalar, atualizar, voltar, desinstalar --------------------------------------------

function Switch-DomusRunningVersion {
    <# Para o serviço, aponta a configuração para `$Version` e sobe; devolve se o health respondeu com ela. #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$Account, [string]$TailnetUrl)
    Stop-DomusService -ServiceId $Layout.ServiceId
    Write-DomusServiceXml -Manifest $Manifest -Layout $Layout -Version $Version -Account $Account -TailnetUrl $TailnetUrl
    Start-DomusService -ServiceId $Layout.ServiceId
    return Wait-DomusHealth -Port $Layout.Port -Path $Manifest.health -ExpectedVersion $Version
}

function Install-DomusApp {
    <#
      Instalação nova: porta, pastas, versão, primeira cópia dos dados, Tailscale, serviço (com o
      direito de iniciar e parar para os usuários), health, registro. `$UserProfile` é o perfil do
      usuário que pediu a instalação (de onde vêm os dados), `$SourceDir` a pasta que ele escolheu no
      lugar dela; `-SkipData` começa vazio e `-SkipTailscale` não mexe no Tailscale.
    #>
    param(
        [Parameter(Mandatory)]$Layout,
        [Parameter(Mandatory)]$Manifest,
        [Parameter(Mandatory)][string]$PackageDir,
        [Parameter(Mandatory)][string]$UserProfile,
        [ValidateSet('virtual', 'localsystem')][string]$Account = 'virtual',
        [string]$WinSWSource,
        [string]$SourceDir,
        [switch]$SkipData,
        [switch]$SkipTailscale
    )
    $version = Get-DomusVersionFromPackage -Manifest $Manifest -PackageDir $PackageDir
    if (Test-DomusService $Layout.ServiceId) { throw "O serviço $($Layout.ServiceId) já existe: use a atualização." }
    $total = 7
    Enter-DomusStage 1 $total "Conferindo a porta $($Layout.Port)"
    Test-DomusPort -Port $Layout.Port
    Enter-DomusStage 2 $total 'Criando as pastas'
    $sid = if ($Account -eq 'virtual') { Get-DomusServiceSid $Layout.ServiceId } else { $script:SidSystem }
    Initialize-DomusFolders -Layout $Layout -Manifest $Manifest -ServiceSid $sid
    Enter-DomusStage 3 $total "Copiando a versão $version"
    if (-not (Test-Path -LiteralPath (Get-DomusVersionDir $Layout $version))) {
        Install-DomusVersion -Layout $Layout -PackageDir $PackageDir -Version $version | Out-Null
    }
    Enter-DomusStage 4 $total 'Trazendo os dados'
    if ($SkipData) { $copy = [pscustomobject]@{ Copied = $false; Reason = 'começa vazio, como pedido' } }
    else { $copy = Copy-DomusFirstInstallData -Layout $Layout -Manifest $Manifest -Version $version -UserProfile $UserProfile -SourceDir $SourceDir }
    if (-not $copy.Copied) { Write-DomusStep "Dados não copiados: $($copy.Reason)" }
    # o endereço do celular entra no serviço: o serve é ligado antes de subir (sem o app, ele só espera)
    Enter-DomusStage 5 $total 'Acesso pelo celular (Tailscale)'
    $tailscale = Connect-DomusTailscale -Port $Layout.Port -Skip:$SkipTailscale
    try {
        Enter-DomusStage 6 $total 'Registrando o serviço'
        Install-DomusService -Layout $Layout -Manifest $Manifest -Version $version -Account $Account -WinSWSource $WinSWSource `
            -TailnetUrl $tailscale.Url
        Grant-DomusStartStop -ServiceId $Layout.ServiceId
        Register-DomusTasks -Layout $Layout -Manifest $Manifest -Account $Account
        Set-DomusInstallInfo -Layout $Layout -Values @{ versao = $version; anterior = $null; conta = $Account; instaladoEm = (Get-Date).ToString('o')
            tailnet = $tailscale.Url; serveByInstaller = $tailscale.ByInstaller
        }
        Enter-DomusStage 7 $total 'Subindo'
        Start-DomusService -ServiceId $Layout.ServiceId
        $ok = Wait-DomusHealth -Port $Layout.Port -Path $Manifest.health -ExpectedVersion $version
        $failure = $null
    }
    catch { $ok = $false; $failure = $_.Exception.Message }
    if (-not $ok) {
        # desfaz o serviço e o serve para a próxima tentativa começar do zero; os dados já copiados ficam
        try { Uninstall-DomusService -Layout $Layout } catch { Write-Warning "Não foi possível remover o serviço: $($_.Exception.Message)" }
        try { Unregister-DomusTasks -Layout $Layout } catch { Write-Warning "Não foi possível remover as tarefas: $($_.Exception.Message)" }
        try { Disable-DomusTailscaleServe -Port $Layout.Port -Info ([pscustomobject]@{ serveByInstaller = $tailscale.ByInstaller }) }
        catch { Write-Warning "Não foi possível desligar o tailscale serve: $($_.Exception.Message)" }
        if (Test-Path -LiteralPath $Layout.InstallInfo) { Remove-Item -LiteralPath $Layout.InstallInfo -Force }
        $kept = if ($copy.Copied) { " Os dados já estão em $($Layout.Data); os originais, em $(Get-DomusField $copy 'Kept')." } else { '' }
        $reason = if ($failure) { " ($failure)" } else { '' }
        throw "$($Manifest.nome) não respondeu depois de instalar$reason; o serviço foi removido. Veja os logs em $($Layout.Logs).$kept"
    }
    Register-DomusApp -Layout $Layout -Manifest $Manifest -Version $version -TailnetUrl $tailscale.Url
    Complete-DomusProgress
    return [pscustomobject]@{ Version = $version; Url = "http://localhost:$($Layout.Port)/"; TailnetUrl = $tailscale.Url
        DataCopied = $copy.Copied; DataKept = Get-DomusField $copy 'Kept'
    }
}

function Update-DomusVersion {
    <#
      Atualização (ADR-0025, item 6): versão nova em `versoes\` → para → backup do banco → aponta
      para a nova → sobe → espera o health com a versão nova. Na falha (ou com -SimulateFailure):
      restaura o banco, volta para a anterior, sobe, apaga a versão nova e falha. A mais velha sai
      só depois do sucesso; `downloads` é esvaziada no fim, com sucesso ou não. Antes de parar, confere
      o acesso pelo celular (liga o `serve` se ainda não existe; `-SkipTailscale` não mexe) e o direito
      de iniciar e parar dos usuários: é assim que uma instalação mais velha ganha os dois.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest, [Parameter(Mandatory)][string]$PackageDir,
        [switch]$SimulateFailure, [switch]$SkipTailscale)
    $info = Get-DomusInstallInfo -Layout $Layout
    if (-not $info) { throw "$($Manifest.nome) não está instalado em $($Layout.Root)." }
    $from = "$($info.versao)"
    $to = Get-DomusVersionFromPackage -Manifest $Manifest -PackageDir $PackageDir
    if ($to -eq $from) { throw "A versão $to já está no ar." }
    if ((ConvertTo-DomusVersion $to) -lt (ConvertTo-DomusVersion $from)) {
        throw "A versão $to é mais velha que a no ar ($from): uma migração da $from pode ter mudado o banco. Para voltar, use a volta de versão."
    }
    $account = "$($info.conta)"
    $total = 6
    $copied = $false
    $stopped = $false
    $backup = $null
    $ok = $false
    $failure = $null
    $tailnet = Get-DomusField $info 'tailnet'
    try {
        try {
            Enter-DomusStage 1 $total "Copiando a versão $to"
            $dir = Get-DomusVersionDir $Layout $to
            # sobra de uma volta de versão: copia de novo, do pacote
            if (Test-Path -LiteralPath $dir) { Remove-Item -LiteralPath $dir -Recurse -Force }
            Install-DomusVersion -Layout $Layout -PackageDir $PackageDir -Version $to | Out-Null
            $copied = $true
            Enter-DomusStage 2 $total 'Permissões, tarefas e acesso pelo celular (Tailscale)'
            # antes do Tailscale: se falhar, nada mudou (nem o serve, nem o install.json)
            Grant-DomusStartStop -ServiceId $Layout.ServiceId
            # é assim que uma instalação de antes da atualização pelo app ganha as tarefas
            Register-DomusTasks -Layout $Layout -Manifest $Manifest -Account $account
            $tailscale = Connect-DomusTailscale -Port $Layout.Port -Current $info -Skip:$SkipTailscale
            $tailnet = $tailscale.Url
            # gravado já: o serve independe da versão, e a volta usa o mesmo endereço
            Set-DomusInstallInfo -Layout $Layout -Values @{ tailnet = $tailnet; serveByInstaller = $tailscale.ByInstaller }
            Enter-DomusStage 3 $total 'Parando e guardando o banco'
            $stopped = $true
            Stop-DomusService -ServiceId $Layout.ServiceId
            $backup = Backup-DomusDatabase -Layout $Layout -Manifest $Manifest -FromVersion $from
            Enter-DomusStage 4 $total "Subindo a versão $to"
            $ok = Switch-DomusRunningVersion -Layout $Layout -Manifest $Manifest -Version $to -Account $account -TailnetUrl $tailnet
            if ($SimulateFailure) { Write-DomusStep 'Falha simulada (-SimulateFailure)'; $ok = $false }
        }
        catch { $ok = $false; $failure = $_.Exception.Message }
        if (-not $ok) {
            $back = $false
            if ($stopped) {
                Enter-DomusStage 5 $total "Voltando para a $from"
                try {
                    Stop-DomusService -ServiceId $Layout.ServiceId
                    if ($backup) { Restore-DomusDatabase -Layout $Layout -Manifest $Manifest -BackupDir $backup }
                    $back = Switch-DomusRunningVersion -Layout $Layout -Manifest $Manifest -Version $from -Account $account -TailnetUrl $tailnet
                    # o endereço do celular pode ter sido ligado agora: o registro acompanha
                    if ($back) { Register-DomusApp -Layout $Layout -Manifest $Manifest -Version $from -TailnetUrl $tailnet }
                }
                catch { Write-Warning "A volta para a $from falhou: $($_.Exception.Message)" }
            }
            if ($copied) { Remove-Item -LiteralPath (Get-DomusVersionDir $Layout $to) -Recurse -Force -ErrorAction SilentlyContinue }
            # nada foi parado (a cópia da versão falhou): a versão no ar continua como estava
            if (-not $stopped) { throw $failure }
            $reason = if ($failure) { " ($failure)" } else { '' }
            if (-not $back) {
                throw "A versão $to não subiu$reason, e a $from também não respondeu depois de voltar: veja os logs em $($Layout.Logs)."
            }
            throw "A versão $to não subiu$reason; voltou para a $from, com o banco de antes."
        }
        Enter-DomusStage 5 $total 'Registrando'
        Set-DomusInstallInfo -Layout $Layout -Values @{ versao = $to; anterior = $from; atualizadoEm = (Get-Date).ToString('o') }
        Register-DomusApp -Layout $Layout -Manifest $Manifest -Version $to -TailnetUrl $tailnet
        Enter-DomusStage 6 $total 'Limpando versões antigas'
        Remove-DomusOldVersions -Layout $Layout -Current $to -Previous $from
        Complete-DomusProgress
        return [pscustomobject]@{ From = $from; Version = $to; Url = "http://localhost:$($Layout.Port)/"; TailnetUrl = $tailnet }
    }
    finally { Clear-DomusDownloads -Layout $Layout }
}

function Invoke-DomusRollback {
    <#
      Volta para a versão anterior, com o banco do último backup de antes de atualizar feito na
      anterior (uma migração da nova pode ter mudado o banco de um jeito que a anterior não lê). O que
      foi feito na versão nova não vai junto: o banco de agora fica antes em `backups\antes-de-voltar`.
    #>
    param([Parameter(Mandatory)]$Layout, [Parameter(Mandatory)]$Manifest)
    $info = Get-DomusInstallInfo -Layout $Layout
    if (-not $info -or -not $info.anterior) { throw 'Não há versão anterior para voltar.' }
    $from = "$($info.versao)"
    $to = "$($info.anterior)"
    if (-not (Test-Path -LiteralPath (Get-DomusVersionDir $Layout $to))) { throw "A versão $to não está mais em $($Layout.Versions)." }
    $backup = @(Get-ChildItem -LiteralPath $Layout.Backups -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like "*-v$to" } | Sort-Object Name -Descending | Select-Object -First 1)
    if ($backup.Count -eq 0) { throw "Nenhum backup do banco feito na versão $to." }
    Stop-DomusService -ServiceId $Layout.ServiceId
    $saved = Backup-DomusDatabase -Layout $Layout -Manifest $Manifest -FromVersion $from -Root (Join-DomusPath $Layout.Data 'backups' 'antes-de-voltar')
    Write-DomusStep "O banco de agora (versão $from) foi guardado em $saved"
    Restore-DomusDatabase -Layout $Layout -Manifest $Manifest -BackupDir $backup[0].FullName
    $tailnet = Get-DomusField $info 'tailnet'
    if (-not (Switch-DomusRunningVersion -Layout $Layout -Manifest $Manifest -Version $to -Account "$($info.conta)" -TailnetUrl $tailnet)) {
        throw "A versão $to não respondeu depois de voltar: veja os logs em $($Layout.Logs)."
    }
    Set-DomusInstallInfo -Layout $Layout -Values @{ versao = $to; anterior = $null; voltouDe = $from; atualizadoEm = (Get-Date).ToString('o') }
    Register-DomusApp -Layout $Layout -Manifest $Manifest -Version $to -TailnetUrl $tailnet
    return [pscustomobject]@{ From = $from; Version = $to }
}

function Test-DomusUnderPath([string]$Path, [string]$Root) {
    <# O caminho está dentro da pasta (ou é ela)? Sem diferenciar maiúsculas; caminho inválido, não. #>
    if (-not $Path -or -not $Root) { return $false }
    try {
        $full = [IO.Path]::GetFullPath($Path.Trim().Trim('"'))
        $prefix = [IO.Path]::GetFullPath($Root).TrimEnd('\') + '\'
    }
    catch { return $false }
    return $full.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)
}

function Get-DomusCommandPath([string]$CommandLine) {
    <# O programa de uma linha de comando: o que vem entre aspas no começo ou a primeira palavra. #>
    $text = "$CommandLine".Trim()
    if ($text.StartsWith('"')) {
        $end = $text.IndexOf('"', 1)
        if ($end -gt 0) { return $text.Substring(1, $end - 1) }
    }
    # sem aspas, o caminho pode ter espaços (C:\Program Files\...): vai até a extensão do programa
    if ($text -match '^(.+?\.(?:exe|cmd|bat|ps1))(?:\s|$)') { return $Matches[1] }
    return ($text -split '\s+', 2)[0]
}

function Stop-DomusTray {
    <# Encerra a bandeja que roda da pasta desta instalação (só ela): aberta, ela trava a remoção da pasta. #>
    param([Parameter(Mandatory)]$Layout)
    foreach ($process in @(Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.Path -and (Test-DomusSamePath $_.Path $Layout.TrayExe) })) {
        Write-DomusStep "Encerrando a bandeja (PID $($process.Id))"
        try {
            Stop-Process -Id $process.Id -Force -ErrorAction Stop
            # o exe e a pasta só se soltam quando o processo termina de fato
            Wait-Process -Id $process.Id -Timeout 10 -ErrorAction SilentlyContinue
        }
        catch { Write-Warning "Não foi possível encerrar a bandeja (PID $($process.Id)): $($_.Exception.Message)" }
    }
}

function Remove-DomusShellEntries {
    <#
      O que o Inno cria fora da pasta do programa e só o desinstalador dele apaga: a bandeja no login
      (`Run`), a entrada de "Adicionar ou remover programas" (`Uninstall\...\_is1`) e os atalhos do Menu
      Iniciar. Quando a desinstalação é pelo motor (setup.ps1), eles ficariam apontando para a pasta apagada.
      Só o que leva à pasta DESTA instalação sai (o ensaio paralelo e o app real convivem).
    #>
    param(
        [Parameter(Mandatory)]$Layout,
        [string]$RunKey = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Run',
        [string[]]$UninstallKeys = @('HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall',
            'HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall'),
        [string]$ProgramsDir = [Environment]::GetFolderPath('CommonPrograms')
    )
    $root = $Layout.Root

    # cada item tem o seu try: um que falhe (chave negada, atalho ilegível) não pula os outros
    if (Test-Path -LiteralPath $RunKey) {
        $run = Get-Item -LiteralPath $RunKey
        foreach ($name in @($run.Property)) {
            try {
                if (Test-DomusUnderPath (Get-DomusCommandPath $run.GetValue($name)) $root) {
                    Write-DomusStep "Tirando '$name' do login"
                    Remove-ItemProperty -LiteralPath $RunKey -Name $name -ErrorAction Stop
                }
            }
            catch { Write-Warning "Não foi possível tirar '$name' do login: $($_.Exception.Message)" }
        }
    }

    foreach ($key in $UninstallKeys) {
        if (-not (Test-Path -LiteralPath $key)) { continue }
        foreach ($entry in @(Get-ChildItem -LiteralPath $key | Where-Object { $_.PSChildName -like '*_is1' })) {
            try {
                if (Test-DomusUnderPath (Get-DomusCommandPath $entry.GetValue('UninstallString')) $root) {
                    Write-DomusStep "Tirando '$($entry.PSChildName)' de Adicionar ou remover programas"
                    Remove-Item -LiteralPath $entry.PSPath -Recurse -Force -ErrorAction Stop
                }
            }
            catch { Write-Warning "Não foi possível tirar '$($entry.PSChildName)' de Adicionar ou remover programas: $($_.Exception.Message)" }
        }
    }

    if (Test-Path -LiteralPath $ProgramsDir) {
        $shell = New-Object -ComObject WScript.Shell
        # o Inno põe os atalhos direto em {autoprograms}; o do script extra roda de <pasta>\setup\
        $setup = $root.TrimEnd('\') + '\setup\'
        foreach ($file in @(Get-ChildItem -LiteralPath $ProgramsDir -Filter '*.lnk' -File -ErrorAction SilentlyContinue)) {
            try {
                $link = $shell.CreateShortcut($file.FullName)
                if ((Test-DomusUnderPath $link.TargetPath $root) -or "$($link.Arguments)".IndexOf($setup, [StringComparison]::OrdinalIgnoreCase) -ge 0) {
                    Write-DomusStep "Apagando o atalho $($file.Name)"
                    Remove-Item -LiteralPath $file.FullName -Force -ErrorAction Stop
                }
            }
            catch { Write-Warning "Não foi possível tratar o atalho $($file.Name): $($_.Exception.Message)" }
        }
    }
}

function Uninstall-DomusApp {
    <#
      Remove o serviço, o `serve` que o instalador ligou, o registro e o programa; com -RemoveData,
      também os dados. -KeepRoot deixa a pasta do programa para o desinstalador do instalador, que
      roda de dentro dela e apaga o resto no fim.
    #>
    param([Parameter(Mandatory)]$Layout, [switch]$RemoveData, [switch]$KeepRoot)
    $info = Get-DomusInstallInfo -Layout $Layout
    Uninstall-DomusService -Layout $Layout
    try { Unregister-DomusTasks -Layout $Layout } catch { Write-Warning "Não foi possível remover as tarefas: $($_.Exception.Message)" }
    try { Disable-DomusTailscaleServe -Port $Layout.Port -Info $info }
    catch { Write-Warning "Não foi possível desligar o tailscale serve: $($_.Exception.Message)" }
    Unregister-DomusApp -Layout $Layout
    if (-not $KeepRoot) {
        # o desinstalador do Inno (-KeepRoot) apaga os próprios itens; pelo setup.ps1 ninguém apagaria
        try {
            Stop-DomusTray -Layout $Layout
            Remove-DomusShellEntries -Layout $Layout
        }
        catch { Write-Warning "Não foi possível limpar os atalhos e as entradas do Windows: $($_.Exception.Message)" }
    }
    if (-not $KeepRoot -and (Test-Path -LiteralPath $Layout.Root)) {
        Write-DomusStep "Apagando $($Layout.Root)"
        Remove-Item -LiteralPath $Layout.Root -Recurse -Force
    }
    if ($RemoveData -and -not ($info -and (Test-DomusSamePath (Get-DomusField $info 'dados') $Layout.DataRoot))) {
        Write-Warning "Sem o install.json desta instalação, os dados em $($Layout.DataRoot) ficam (podem ser de outra)."
        $RemoveData = $false
    }
    if ($RemoveData -and (Test-Path -LiteralPath $Layout.DataRoot)) {
        Write-DomusStep "Apagando os dados em $($Layout.DataRoot)"
        Remove-Item -LiteralPath $Layout.DataRoot -Recurse -Force
    }
}

Export-ModuleMember -Function *-Domus*
