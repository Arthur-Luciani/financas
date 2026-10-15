<#
.SYNOPSIS
  Instala o app como serviço do Windows pela linha de comando (administrador). Atalho sobre o
  setup.ps1 -Mode Install; a I2 troca isto pelo instalador .exe.

.EXAMPLE
  # instalação real, com a versão montada por installer\build-runtime.ps1 + installer\package.ps1
  .\deploy\install.ps1

.EXAMPLE
  # ensaio paralelo, que não toca na instalação real
  .\deploy\install.ps1 -Root C:\DomusEnsaio\Programa -DataRoot C:\DomusEnsaio\Dados\App -ServiceId app-ensaio -Port 7329 -UserProfile C:\DomusEnsaio\perfil
#>
param(
    [string]$PackageDir,
    [string]$Root,
    [string]$DataRoot,
    [string]$ServiceId,
    [int]$Port,
    [string]$UserProfile = $env:USERPROFILE,
    [ValidateSet('virtual', 'localsystem')]
    [string]$Account = 'virtual'
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot
Import-Module (Join-Path $PSScriptRoot 'DomusDeploy.psm1') -Force
$manifest = Read-DomusManifest -Path (Join-Path $PSScriptRoot 'app.json')
if (-not $PackageDir) {
    # a versão mais nova montada em build\<id>-vX.Y.Z
    $PackageDir = Get-ChildItem -LiteralPath (Join-Path $repo 'build') -Directory -Filter "$($manifest.id)-v*" -ErrorAction SilentlyContinue |
        Sort-Object { [version]($_.Name -replace '^.*-v', '') } -Descending | Select-Object -First 1 -ExpandProperty FullName
    if (-not $PackageDir) { throw 'Nenhuma versão em build\: rode installer\build-runtime.ps1 e installer\package.ps1.' }
}
$winsw = Join-Path $repo 'build\WinSW-x64.exe'

$params = @{ Mode = 'Install'; PackageDir = $PackageDir; UserProfile = $UserProfile; Account = $Account; Console = $true; WinSWSource = $winsw }
foreach ($name in 'Root', 'DataRoot', 'ServiceId') { if ($PSBoundParameters.ContainsKey($name)) { $params[$name] = $PSBoundParameters[$name] } }
if ($Port) { $params.Port = $Port }
& (Join-Path $PSScriptRoot 'setup.ps1') @params
exit $LASTEXITCODE
