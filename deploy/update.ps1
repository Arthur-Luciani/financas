<#
.SYNOPSIS
  Atualiza o app instalado para a versão de -PackageDir (administrador), com backup do banco e
  volta automática na falha. Atalho sobre o setup.ps1 -Mode Update. -Rollback volta para a anterior.

.EXAMPLE
  .\deploy\update.ps1 -PackageDir build\app-v1.1.0
.EXAMPLE
  .\deploy\update.ps1 -PackageDir build\app-v1.1.0 -SimulateFailure   # testa a volta
.EXAMPLE
  .\deploy\update.ps1 -Rollback
#>
param(
    [string]$PackageDir,
    [string]$Root,
    [string]$DataRoot,
    [string]$ServiceId,
    [int]$Port,
    [switch]$SimulateFailure,
    [switch]$Rollback
)

$ErrorActionPreference = 'Stop'
$params = @{ Console = $true }
if ($Rollback) { $params.Mode = 'Rollback' }
else {
    if (-not $PackageDir) { throw 'Passe -PackageDir (a pasta da versão nova, de installer\package.ps1).' }
    $params.Mode = 'Update'
    $params.PackageDir = (Resolve-Path -LiteralPath $PackageDir).Path
    $params.SimulateFailure = $SimulateFailure
}
foreach ($name in 'Root', 'DataRoot', 'ServiceId') { if ($PSBoundParameters.ContainsKey($name)) { $params[$name] = $PSBoundParameters[$name] } }
if ($Port) { $params.Port = $Port }
& (Join-Path $PSScriptRoot 'setup.ps1') @params
exit $LASTEXITCODE
