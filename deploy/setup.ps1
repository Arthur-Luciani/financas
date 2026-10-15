<#
.SYNOPSIS
  Motor do instalador do Domus (ADR-0025, item 6). Toda a lógica fica aqui e no DomusDeploy.psm1;
  o instalador (I2) só mostra as telas e repassa os parâmetros. O que é do app vem do app.json.

.DESCRIPTION
  Protocolo com o instalador, pela saída padrão (UTF-8):
    ==> texto        passo (vira o texto da tela de progresso)
    ##STAGE texto    etapa numerada ("Etapa 3 de 6: …")
    ##PROGRESS n     avanço total, de 0 a 1000
    ##RESULT k=v     resultado para o instalador
    ##ERROR texto    falha (com exit code 1)
  Modos:
    Check             estado: instalado, versão no ar, serviço, porta (portuse = por que não serve),
                      Tailscale (estado, host, a porta no tailnet), dados de origem, se o destino já tem banco
                      e se já há o token do GitHub (hastoken)
    Install           instalação nova: porta, pastas e ACLs, versão, dados do usuário, Tailscale, serviço, registro
    Update            -PackageDir com a versão nova; backup e volta automática (-SimulateFailure testa)
    Rollback          volta para a versão anterior, com o banco de antes da atualização
    Uninstall         remove serviço, serve, registro e programa (-RemoveData apaga também os dados;
                      -KeepRoot deixa a pasta do programa para o desinstalador do instalador)
    Start/Stop        inicia ou para o serviço
    Tailscale         só o Tailscale (rápido, para a tela dele): estado, host, a porta no tailnet,
                      o link de login, se fica conectado sem login (unattended) e o caminho do exe
    TailscaleInstall  baixa e instala o Tailscale (MSI fixado e conferido)
    AppUpdate         a tarefa agendada da atualização pelo app (SYSTEM): a versão do pedido.json, o
                      instalador dela baixado da release e conferido, instalação silenciosa e o
                      resultado.json; -InstallerPath usa um instalador local (ensaio sem release)
  O login e o Unattended Mode do Tailscale o instalador faz como o usuário que o abriu (não elevado).
  Primeira instalação: -UserProfile (o perfil do usuário que abriu o instalador), -SourceDir (outra
  pasta com os dados) ou -SkipData (começar vazio). -SkipTailscale não mexe no Tailscale.
  Ensaio paralelo, sem tocar na instalação real: -Root, -DataRoot, -ServiceId e -Port (a portaEnsaio).
  -Console troca o protocolo pelo texto de console (é o que o install.ps1 e o update.ps1 usam).
#>
param(
    [Parameter(Mandatory)]
    [ValidateSet('Check', 'Install', 'Update', 'Rollback', 'Uninstall', 'Start', 'Stop', 'Tailscale', 'TailscaleInstall',
        'AppUpdate')]
    [string]$Mode,
    [string]$Manifest,
    [string]$Root,
    [string]$DataRoot,
    [string]$ServiceId,
    [int]$Port,
    [string]$PackageDir,
    [string]$UserProfile = $env:USERPROFILE,
    [string]$SourceDir,
    [ValidateSet('virtual', 'localsystem')]
    [string]$Account = 'virtual',
    [string]$WinSWSource,
    [string]$InstallerPath,
    [switch]$SimulateFailure,
    [switch]$SkipData,
    [switch]$SkipTailscale,
    [switch]$RemoveData,
    [switch]$KeepRoot,
    [switch]$Console
)

$ErrorActionPreference = 'Stop'
# no 5.1, o $PSScriptRoot chega vazio no valor padrão de um parâmetro quando o script roda por -File
if (-not $Manifest) { $Manifest = Join-Path $PSScriptRoot 'app.json' }
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$OutputEncoding = [Text.UTF8Encoding]::new($false)
Import-Module (Join-Path $PSScriptRoot 'DomusDeploy.psm1') -Force

function Write-Result([string]$Key, [string]$Value) { Write-Host "##RESULT $Key=$Value" }

function Write-TailscaleResult {
    <# O estado do Tailscale para a tela dele (e para o Check). #>
    $tailscale = Get-DomusTailscaleState
    Write-Result 'tailscale' $tailscale.State
    Write-Result 'host' $tailscale.Host
    Write-Result 'authurl' $tailscale.AuthUrl
    Write-Result 'tailscaleexe' "$(Get-DomusTailscaleExe)"
    $serve = ''
    $unattended = ''
    if ($tailscale.State -eq 'ready') {
        $target = ConvertFrom-DomusServeStatus -Json (Get-DomusServeJson) -HttpsPort $layout.Port
        $serve = Get-DomusServePortState -Target $target -Port $layout.Port
        $unattended = if (Test-DomusTailscaleUnattended -PrefsJson (Get-DomusTailscaleOutput @('debug', 'prefs'))) { 'yes' } else { 'no' }
    }
    Write-Result 'serve' $serve
    Write-Result 'unattended' $unattended
}

function Copy-DomusEngine {
    <# O motor e o manifesto vão para `setup\` (desinstalar e voltar versão rodam dali depois). #>
    $from = [IO.Path]::GetFullPath($PSScriptRoot).TrimEnd([char]'\')
    if ($from -ieq $layout.Setup.TrimEnd([char]'\')) { return }
    Copy-Item -Path (Join-Path $PSScriptRoot '*') -Include '*.ps1', '*.psm1', '*.json' -Destination $layout.Setup -Force
}

$app = Read-DomusManifest -Path $Manifest
$layoutArgs = @{ Manifest = $app }
if ($Root) { $layoutArgs.Root = $Root }
if ($DataRoot) { $layoutArgs.DataRoot = $DataRoot }
if ($ServiceId) { $layoutArgs.ServiceId = $ServiceId }
if ($Port) { $layoutArgs.Port = $Port }
# uma instalação existente diz o próprio serviço, porta e dados (o desinstalador só sabe a raiz)
$layout = Get-DomusLayout @layoutArgs -FromInstallInfo:($Mode -ne 'Install')
Set-DomusProgressProtocol (-not $Console)

$transcript = Join-Path $env:TEMP ("instalador-{0}-{1}.log" -f (Get-Date).ToString('yyyyMMdd-HHmmss'), $Mode.ToLowerInvariant())
$logging = $Mode -in 'Install', 'Update', 'Rollback', 'AppUpdate'
if ($logging) { Start-Transcript -LiteralPath $transcript | Out-Null }
$code = 0
try {
    switch ($Mode) {
        'Check' {
            $info = Get-DomusInstallInfo -Layout $layout
            Write-Result 'installed' ([bool]$info)
            Write-Result 'version' $(if ($info) { $info.versao } else { '' })
            $service = Get-Service -Name $layout.ServiceId -ErrorAction SilentlyContinue
            Write-Result 'service' $(if ($service) { $service.Status } else { 'ausente' })
            Write-Result 'port' $layout.Port
            $problem = $null
            if (-not $service -or $service.Status -ne 'Running') {
                try { Test-DomusPort -Port $layout.Port } catch { $problem = $_.Exception.Message }
            }
            Write-Result 'portuse' "$problem"
            Write-Result 'root' $layout.Root
            Write-Result 'dataroot' $layout.DataRoot
            Write-Result 'registration' $layout.Registration
            Write-Result 'tailnet' $(if ($info) { "$(Get-DomusField $info 'tailnet')" } else { '' })
            if (-not $SkipTailscale) { Write-TailscaleResult }
            $source = Get-DomusFirstInstallSource -Manifest $app -UserProfile $UserProfile -SourceDir $SourceDir
            Write-Result 'datasource' $source.Path
            Write-Result 'datafound' $(if ($source.Found) { 'yes' } else { 'no' })
            Write-Result 'datamb' $source.SizeMB
            Write-Result 'datafile' @($app.banco.arquivos)[0]
            $database = Join-DomusPath $layout.Data @($app.banco.arquivos)[0]
            # sem administrador, `dados` não é legível (só o serviço e os administradores)
            $hasData = try { if (Test-Path -LiteralPath $database -ErrorAction Stop) { 'yes' } else { 'no' } } catch { 'unknown' }
            Write-Result 'hasdata' $hasData
            # o token do GitHub da atualização pelo app (mesma regra: só administradores leem `dados`)
            $hasToken = try { if (Test-Path -LiteralPath $layout.TokenFile -ErrorAction Stop) { 'yes' } else { 'no' } } catch { 'unknown' }
            Write-Result 'hastoken' $hasToken
        }
        'Install' {
            Assert-DomusAdmin
            if (-not $PackageDir) { throw 'Passe -PackageDir (a pasta da versão montada pelo installer\package.ps1).' }
            $result = Install-DomusApp -Layout $layout -Manifest $app -PackageDir $PackageDir -UserProfile $UserProfile `
                -Account $Account -WinSWSource $WinSWSource -SourceDir $SourceDir -SkipData:$SkipData -SkipTailscale:$SkipTailscale
            Copy-DomusEngine
            Write-Result 'version' $result.Version
            Write-Result 'url' $result.Url
            Write-Result 'tailnet' "$($result.TailnetUrl)"
            Write-Result 'datacopied' $result.DataCopied
            Write-Result 'datakept' "$($result.DataKept)"
            Write-Result 'sizekb' (Get-DomusFolderSizeKb $layout.Root)
        }
        'Update' {
            Assert-DomusAdmin
            if (-not $PackageDir) { throw 'Passe -PackageDir (a pasta da versão nova).' }
            $result = Update-DomusVersion -Layout $layout -Manifest $app -PackageDir $PackageDir -SimulateFailure:$SimulateFailure `
                -SkipTailscale:$SkipTailscale
            Copy-DomusEngine
            Write-Result 'from' $result.From
            Write-Result 'version' $result.Version
            Write-Result 'url' $result.Url
            Write-Result 'tailnet' "$($result.TailnetUrl)"
            Write-Result 'sizekb' (Get-DomusFolderSizeKb $layout.Root)
        }
        'Rollback' {
            Assert-DomusAdmin
            $result = Invoke-DomusRollback -Layout $layout -Manifest $app
            Write-Result 'from' $result.From
            Write-Result 'version' $result.Version
        }
        'Uninstall' {
            Assert-DomusAdmin
            Uninstall-DomusApp -Layout $layout -RemoveData:$RemoveData -KeepRoot:$KeepRoot
            Write-Result 'removed' 'true'
        }
        'Start' { Start-DomusService -ServiceId $layout.ServiceId }
        'Stop' { Stop-DomusService -ServiceId $layout.ServiceId }
        'TailscaleInstall' {
            Assert-DomusAdmin
            Install-DomusTailscale
            Write-Result 'tailscale' (Get-DomusTailscaleState).State
        }
        'Tailscale' { Write-TailscaleResult }
        'AppUpdate' {
            Assert-DomusAdmin
            $result = Invoke-DomusAppUpdate -Layout $layout -Manifest $app -InstallerPath $InstallerPath -SimulateFailure:$SimulateFailure
            Write-Result 'ok' $result.Ok
            Write-Result 'version' "$($result.Version)"
            if (-not $result.Ok) { throw $result.Reason }
        }
    }
}
catch {
    $code = 1
    if ($Console) { Write-Host "ERRO: $($_.Exception.Message)" -ForegroundColor Red }
    else { Write-Host "##ERROR $($_.Exception.Message)" }
}
finally {
    if ($logging) {
        Stop-Transcript | Out-Null
        if ((Test-Path -LiteralPath $layout.Logs) -and -not ($Mode -eq 'Uninstall' -and $RemoveData)) {
            New-Item -ItemType Directory -Force -Path $layout.InstallerLogs | Out-Null
            Move-Item -LiteralPath $transcript -Destination $layout.InstallerLogs -Force
            Remove-DomusOldInstallerLogs -Dir $layout.InstallerLogs -Keep 10
        }
    }
}
exit $code
