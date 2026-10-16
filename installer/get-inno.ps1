<#
.SYNOPSIS
  Devolve o caminho do ISCC.exe do Inno Setup na versão fixada abaixo, para o instalador sair igual em
  qualquer máquina. O Inno fica numa pasta própria, com a versão no nome; se ela não existe, a versão
  fixada é baixada da release oficial, conferida pelo SHA256 (é o que garante a versão: o ISCC.exe não
  traz o número no arquivo) e instalada só para o usuário atual. Outro Inno da máquina (o runner do CI
  traz o dele) não é usado nem mexido. É o que o build.ps1 usa, no CI e localmente. Compatível com o
  Windows PowerShell 5.1.
#>
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot '..\deploy\DomusDeploy.psm1') -Force

# Inno Setup 6.7.3 (assinado pela Pyrsys B.V.); o domus.iss precisa da 6.3+ (ExecAndLogOutput)
$version = '6.7.3'
$url = 'https://github.com/jrsoftware/issrc/releases/download/is-6_7_3/innosetup-6.7.3.exe'
$sha256 = '9c73c3bae7ed48d44112a0f48e66742c00090bdb5bef71d9d3c056c66e97b732'
$ownDir = Join-Path $env:LOCALAPPDATA "Programs\Inno Setup $version"
$iscc = Join-Path $ownDir 'ISCC.exe'

if (-not (Test-Path -LiteralPath $iscc)) {
    $setup = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetFileName($url))
    Write-DomusStep "Baixando o Inno Setup $version"
    Invoke-DomusDownload -Url $url -Dest $setup
    try {
        Assert-DomusSha256 -Path $setup -Expected $sha256
        Write-DomusStep "Instalando o Inno Setup $version em $ownDir (só para este usuário)"
        $arguments = '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/SP-', '/CURRENTUSER', '/NOICONS', "/DIR=`"$ownDir`""
        $process = Start-Process -FilePath $setup -ArgumentList $arguments -Wait -PassThru
        if ($process.ExitCode -ne 0) { throw "A instalação do Inno Setup falhou (código $($process.ExitCode))." }
    }
    finally { Remove-Item -LiteralPath $setup -Force -ErrorAction SilentlyContinue }
    if (-not (Test-Path -LiteralPath $iscc)) { throw "O Inno Setup foi instalado, mas o ISCC.exe não apareceu em $ownDir." }
}
Write-DomusStep "Inno Setup $version em $iscc"
Write-Output $iscc
