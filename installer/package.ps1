<#
.SYNOPSIS
  Monta a pasta de uma versão (o que vai para `versoes\vX.Y.Z`): o jar do app e o runtime do
  build-runtime.ps1. Lê o nome do jar do deploy\app.json. Compatível com o Windows PowerShell 5.1.

.PARAMETER Version
  X.Y.Z. Padrão: a versão do back\pom.xml.
#>
param(
    [string]$Version,
    [string]$Jar = (Join-Path $PSScriptRoot '..\back\target\financas.jar'),
    [string]$Runtime = (Join-Path $PSScriptRoot '..\build\runtime'),
    [string]$OutputRoot = (Join-Path $PSScriptRoot '..\build')
)

$ErrorActionPreference = 'Stop'

Import-Module (Join-Path $PSScriptRoot '..\deploy\DomusDeploy.psm1') -Force
$manifest = Read-DomusManifest -Path (Join-Path $PSScriptRoot '..\deploy\app.json')
if (-not $Version) {
    [xml]$pom = Get-Content -LiteralPath (Join-Path $PSScriptRoot '..\back\pom.xml') -Raw -Encoding UTF8
    $Version = $pom.project.version
}
if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "Versão inválida: $Version (use X.Y.Z)." }
foreach ($path in $Jar, (Join-Path $Runtime 'bin\java.exe')) {
    if (-not (Test-Path -LiteralPath $path)) { throw "Não encontrado: $path (rode o mvn package e o build-runtime.ps1)." }
}

$dest = [IO.Path]::GetFullPath((Join-Path $OutputRoot "$($manifest.id)-v$Version"))
if (Test-Path -LiteralPath $dest) { Remove-Item -LiteralPath $dest -Recurse -Force }
New-Item -ItemType Directory -Force -Path $dest | Out-Null
Copy-Item -LiteralPath $Jar -Destination (Join-Path $dest $manifest.artefato)
Copy-Item -LiteralPath $Runtime -Destination (Join-Path $dest 'runtime') -Recurse

$bytes = (Get-ChildItem -LiteralPath $dest -Recurse -File | Measure-Object -Property Length -Sum).Sum
Write-Host ("==> versão em {0}: {1:N1} MB" -f $dest, ($bytes / 1MB))
Write-Output $dest
