<#
.SYNOPSIS
  Monta o instalador de um app do Domus (<Nome>-Setup-vX.Y.Z.exe + .sha256) a partir da pasta da
  versão (installer\package.ps1). Usado pelo release.yml, pelo CI e localmente. Compatível com o
  Windows PowerShell 5.1.

.DESCRIPTION
  Gera os #define do app a partir do deploy\app.json, compila a bandeja (installer\tray, com o csc do
  .NET Framework 4 que vem em todo Windows) com o nome e o ícone do app, baixa o WinSW (versão e
  SHA256 fixados no motor) e roda o ISCC (Inno Setup 6.3+) sobre o installer\domus.iss. Reprova se o
  instalador passar de -MaxMB (orçamento do ADR-0025, item 5).

.EXAMPLE
  .\installer\build.ps1 -PackageDir build\<id>-v1.1.0
#>
param(
    [Parameter(Mandatory)][string]$PackageDir,
    [string]$OutDir = (Join-Path $PSScriptRoot '..\build\instalador'),
    [string]$Iscc,
    [int]$MaxMB = 120
)

$ErrorActionPreference = 'Stop'
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
Import-Module (Join-Path $repo 'deploy\DomusDeploy.psm1') -Force
$manifestPath = Join-Path $repo 'deploy\app.json'
$manifest = Read-DomusManifest -Path $manifestPath

function Find-Iscc {
    $candidates = @()
    $command = Get-Command iscc -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { $candidates += $command.Source }
    foreach ($base in ${env:ProgramFiles(x86)}, $env:ProgramFiles, (Join-Path $env:LOCALAPPDATA 'Programs')) {
        if ($base) { $candidates += Join-Path $base 'Inno Setup 6\ISCC.exe' }
    }
    foreach ($path in $candidates) { if (Test-Path -LiteralPath $path) { return $path } }
    throw 'ISCC.exe (Inno Setup 6) não encontrado. Instale com: winget install JRSoftware.InnoSetup'
}

$PackageDir = (Resolve-Path -LiteralPath $PackageDir).Path
$version = Get-DomusVersionFromPackage -Manifest $manifest -PackageDir $PackageDir
$icon = Join-Path $repo "deploy\$($manifest.icone)"
if (-not (Test-Path -LiteralPath $icon)) { throw "Ícone não encontrado: $icon (gere com installer\gen-icon.mjs)." }
if (-not $Iscc) { $Iscc = Find-Iscc }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$OutDir = (Resolve-Path -LiteralPath $OutDir).Path

$payload = Join-Path $OutDir "payload-v$version"
if (Test-Path -LiteralPath $payload) { Remove-Item -LiteralPath $payload -Recurse -Force }
New-Item -ItemType Directory -Force -Path $payload | Out-Null

Write-DomusStep "Compilando a bandeja ($($manifest.nome).exe)"
$csc = Join-Path $env:windir 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$exe = Join-Path $payload "$($manifest.nome).exe"
Invoke-DomusNative -FilePath $csc -Arguments @(
    '/nologo', '/target:winexe', '/optimize+', '/warnaserror+', "/win32icon:$icon",
    "/win32manifest:$(Join-Path $PSScriptRoot 'tray\Domus.manifest')",
    '/r:System.Windows.Forms.dll', '/r:System.Drawing.dll', '/r:System.ServiceProcess.dll', '/r:System.Web.Extensions.dll',
    "/out:$exe", (Join-Path $PSScriptRoot 'tray\DomusTray.cs')
) | Out-Null

# o WinSW vai junto: a instalação não depende da rede (só o Tailscale, se faltar)
Get-DomusWinSW -Dest (Join-Path $payload 'WinSW-x64.exe') -Source (Join-Path $repo 'build\WinSW-x64.exe')

$packageMB = [math]::Ceiling((Get-DomusFolderSizeKb $PackageDir) / 1024)
$defines = Join-Path $payload 'app.iss.inc'
$text = (New-DomusInnoDefines -Manifest $manifest -Version $version) + (@(
        "#define PackageDir `"$PackageDir`"",
        "#define PayloadDir `"$payload`"",
        "#define AppIcon `"$icon`"",
        "#define PackageMB `"$packageMB`""
    ) -join "`r`n") + "`r`n"
[IO.File]::WriteAllText($defines, $text, [Text.UTF8Encoding]::new($true))

Write-DomusStep "Compilando o instalador $($manifest.nome) $version"
Invoke-DomusNative -FilePath $Iscc -Arguments @('/Qp', "/DDefines=$defines", "/O$OutDir", (Join-Path $PSScriptRoot 'domus.iss')) | Out-Null
$setup = Join-Path $OutDir "$($manifest.nome)-Setup-v$version.exe"
$hash = (Get-FileHash -LiteralPath $setup -Algorithm SHA256).Hash.ToLowerInvariant()
[IO.File]::WriteAllText("$setup.sha256", "$hash  $([IO.Path]::GetFileName($setup))`n", [Text.UTF8Encoding]::new($false))
Remove-Item -LiteralPath $payload -Recurse -Force

$sizeMB = [math]::Round((Get-Item -LiteralPath $setup).Length / 1MB, 1)
Write-DomusStep "Pronto: $setup ($sizeMB MB, teto $MaxMB MB)"
if ($sizeMB -gt $MaxMB) { throw "O instalador tem $sizeMB MB, acima do teto de $MaxMB MB (ADR-0025, item 5)." }
Write-Output $setup
