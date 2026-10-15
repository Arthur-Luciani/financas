<#
.SYNOPSIS
  Devolve o caminho do ISCC.exe (Inno Setup 6): o instalado ou, se faltar, a versão fixada abaixo,
  baixada da release oficial, conferida pelo SHA256 e instalada só para o usuário atual. É o que o
  build.ps1 usa, no CI (o runner pode não ter o Inno) e localmente. Compatível com o Windows
  PowerShell 5.1.
#>
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot '..\deploy\DomusDeploy.psm1') -Force

# Inno Setup 6.7.3 (assinado pela Pyrsys B.V.); o domus.iss precisa da 6.3+ (ExecAndLogOutput)
$url = 'https://github.com/jrsoftware/issrc/releases/download/is-6_7_3/innosetup-6.7.3.exe'
$sha256 = '9c73c3bae7ed48d44112a0f48e66742c00090bdb5bef71d9d3c056c66e97b732'

function Find-Iscc {
    $candidates = @()
    $command = Get-Command iscc -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { $candidates += $command.Source }
    foreach ($base in ${env:ProgramFiles(x86)}, $env:ProgramFiles, (Join-Path $env:LOCALAPPDATA 'Programs')) {
        if ($base) { $candidates += Join-Path $base 'Inno Setup 6\ISCC.exe' }
    }
    foreach ($path in $candidates) { if (Test-Path -LiteralPath $path) { return $path } }
    return $null
}

$iscc = Find-Iscc
if ($iscc) { Write-Output $iscc; return }

$setup = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetFileName($url))
Write-DomusStep 'Baixando o Inno Setup 6.7.3'
Invoke-DomusDownload -Url $url -Dest $setup
try {
    Assert-DomusSha256 -Path $setup -Expected $sha256
    Write-DomusStep 'Instalando o Inno Setup (só para este usuário)'
    $process = Start-Process -FilePath $setup -ArgumentList '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/SP-', '/CURRENTUSER' -Wait -PassThru
    if ($process.ExitCode -ne 0) { throw "A instalação do Inno Setup falhou (código $($process.ExitCode))." }
}
finally { Remove-Item -LiteralPath $setup -Force -ErrorAction SilentlyContinue }

$iscc = Find-Iscc
if (-not $iscc) { throw 'O Inno Setup foi instalado, mas o ISCC.exe não apareceu.' }
Write-Output $iscc
