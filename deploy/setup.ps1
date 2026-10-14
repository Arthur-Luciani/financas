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
    Check      estado: instalado, versão no ar, serviço, porta (portuse = por que não serve)
    Install    instalação nova: porta, pastas e ACLs, versão, dados do usuário, serviço, registro
    Update     -PackageDir com a versão nova; backup e volta automática (-SimulateFailure testa)
    Rollback   volta para a versão anterior, com o banco de antes da atualização
    Uninstall  remove serviço, registro e programa (-RemoveData apaga também os dados)
    Start/Stop inicia ou para o serviço
  Ensaio paralelo, sem tocar na instalação real: -Root, -DataRoot, -ServiceId e -Port (a portaEnsaio).
  -Console troca o protocolo pelo texto de console (é o que o install.ps1 e o update.ps1 usam).
#>
param(
    [Parameter(Mandatory)]
    [ValidateSet('Check', 'Install', 'Update', 'Rollback', 'Uninstall', 'Start', 'Stop')]
    [string]$Mode,
    [string]$Manifest = (Join-Path $PSScriptRoot 'app.json'),
    [string]$Root,
    [string]$DataRoot,
    [string]$ServiceId,
    [int]$Port,
    [string]$PackageDir,
    [string]$UserProfile = $env:USERPROFILE,
    [ValidateSet('virtual', 'localsystem')]
    [string]$Account = 'virtual',
    [string]$WinSWSource,
    [switch]$SimulateFailure,
    [switch]$RemoveData,
    [switch]$Console
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$OutputEncoding = [Text.UTF8Encoding]::new($false)
Import-Module (Join-Path $PSScriptRoot 'DomusDeploy.psm1') -Force

function Write-Result([string]$Key, [string]$Value) { Write-Host "##RESULT $Key=$Value" }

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
$layout = Get-DomusLayout @layoutArgs
Set-DomusProgressProtocol (-not $Console)

$transcript = Join-Path $env:TEMP ("instalador-{0}-{1}.log" -f (Get-Date).ToString('yyyyMMdd-HHmmss'), $Mode.ToLowerInvariant())
$logging = $Mode -in 'Install', 'Update', 'Rollback'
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
        }
        'Install' {
            Assert-DomusAdmin
            if (-not $PackageDir) { throw 'Passe -PackageDir (a pasta da versão montada pelo installer\package.ps1).' }
            $result = Install-DomusApp -Layout $layout -Manifest $app -PackageDir $PackageDir -UserProfile $UserProfile `
                -Account $Account -WinSWSource $WinSWSource
            Copy-DomusEngine
            Write-Result 'version' $result.Version
            Write-Result 'url' $result.Url
            Write-Result 'datacopied' $result.DataCopied
        }
        'Update' {
            Assert-DomusAdmin
            if (-not $PackageDir) { throw 'Passe -PackageDir (a pasta da versão nova).' }
            $result = Update-DomusVersion -Layout $layout -Manifest $app -PackageDir $PackageDir -SimulateFailure:$SimulateFailure
            Copy-DomusEngine
            Write-Result 'from' $result.From
            Write-Result 'version' $result.Version
        }
        'Rollback' {
            Assert-DomusAdmin
            $result = Invoke-DomusRollback -Layout $layout -Manifest $app
            Write-Result 'from' $result.From
            Write-Result 'version' $result.Version
        }
        'Uninstall' {
            Assert-DomusAdmin
            Uninstall-DomusApp -Layout $layout -RemoveData:$RemoveData
            Write-Result 'removed' 'true'
        }
        'Start' { Start-DomusService -ServiceId $layout.ServiceId }
        'Stop' { Stop-DomusService -ServiceId $layout.ServiceId }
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
