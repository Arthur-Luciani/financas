<#
.SYNOPSIS
  Devolve o caminho do ISCC.exe do Inno Setup na versão fixada abaixo, para o instalador sair igual em
  qualquer máquina: usa um Inno já instalado só se for essa versão (o runner do CI traz outra); se não
  houver, baixa a versão fixada da release oficial, confere o SHA256 e a instala só para o usuário
  atual, numa pasta própria com a versão no nome, sem mexer em outro Inno instalado. É o que o
  build.ps1 usa, no CI e localmente. Compatível com o Windows PowerShell 5.1.
#>
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSScriptRoot '..\deploy\DomusDeploy.psm1') -Force

# Inno Setup 6.7.3 (assinado pela Pyrsys B.V.); o domus.iss precisa da 6.3+ (ExecAndLogOutput)
$version = '6.7.3'
$url = 'https://github.com/jrsoftware/issrc/releases/download/is-6_7_3/innosetup-6.7.3.exe'
$sha256 = '9c73c3bae7ed48d44112a0f48e66742c00090bdb5bef71d9d3c056c66e97b732'
$ownDir = Join-Path $env:LOCALAPPDATA "Programs\Inno Setup $version"

# a versão do arquivo ("6.7.3"), sem a revisão
function Get-IsccVersion([string]$Path) {
    $info = (Get-Item -LiteralPath $Path).VersionInfo
    return '{0}.{1}.{2}' -f $info.FileMajorPart, $info.FileMinorPart, $info.FileBuildPart
}

function Find-Iscc {
    $candidates = @(Join-Path $ownDir 'ISCC.exe')
    $command = Get-Command iscc -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { $candidates += $command.Source }
    foreach ($base in ${env:ProgramFiles(x86)}, $env:ProgramFiles, (Join-Path $env:LOCALAPPDATA 'Programs')) {
        if ($base) { $candidates += Join-Path $base 'Inno Setup 6\ISCC.exe' }
    }
    foreach ($path in $candidates) {
        if (-not (Test-Path -LiteralPath $path)) { continue }
        $found = Get-IsccVersion $path
        if ($found -eq $version) { return $path }
        Write-DomusStep "Ignorando o Inno Setup $found em $path (o build usa o $version)"
    }
    return $null
}

$iscc = Find-Iscc
if (-not $iscc) {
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
    $iscc = Join-Path $ownDir 'ISCC.exe'
    if (-not (Test-Path -LiteralPath $iscc)) { throw "O Inno Setup foi instalado, mas o ISCC.exe não apareceu em $ownDir." }
    $installed = Get-IsccVersion $iscc
    if ($installed -ne $version) { throw "O ISCC.exe em $ownDir é do Inno Setup $installed, não do $version." }
}
Write-DomusStep "Inno Setup $version em $iscc"
Write-Output $iscc
