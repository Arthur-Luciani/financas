<#
.SYNOPSIS
  Teste de fumaça de uma versão montada pelo package.ps1 (ADR-0025, item 4): o jar sobe com o
  runtime jlink e os argumentos do deploy\app.json, numa instalação temporária na porta de ensaio,
  e o health responde com a versão; a conferência do banco roda com o mesmo runtime; e a pasta da
  versão cabe no orçamento de disco. Um módulo que falte no runtime quebra aqui, não na instalação.
  Não instala serviço nem precisa de administrador. Compatível com o Windows PowerShell 5.1.

.PARAMETER BudgetMB
  Teto da pasta da versão: o medido na I1 (89 MB) + 20%.
#>
param(
    [string]$PackageDir,
    [int]$BudgetMB = 107,
    [string]$WorkDir = (Join-Path ([IO.Path]::GetTempPath()) ('domus-smoke-' + [guid]::NewGuid().ToString('N').Substring(0, 8)))
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot
Import-Module (Join-Path $repo 'deploy\DomusDeploy.psm1') -Force
$manifest = Read-DomusManifest -Path (Join-Path $repo 'deploy\app.json')
[xml]$pom = Get-Content -LiteralPath (Join-Path $repo 'back\pom.xml') -Raw -Encoding UTF8
$version = $pom.project.version
if (-not $PackageDir) { $PackageDir = Join-Path $repo "build\$($manifest.id)-v$version" }

$bytes = (Get-ChildItem -LiteralPath $PackageDir -Recurse -File | Measure-Object -Property Length -Sum).Sum
$sizeMB = [math]::Round($bytes / 1MB, 1)
Write-Host "==> Versão $version em ${sizeMB} MB (teto $BudgetMB MB)"
if ($sizeMB -gt $BudgetMB) { throw "A versão tem $sizeMB MB, acima do orçamento de $BudgetMB MB (ADR-0025, item 5)." }

$layout = Get-DomusLayout -Manifest $manifest -Root (Join-Path $WorkDir 'Programa') -DataRoot (Join-Path $WorkDir 'Dados\App') `
    -ServiceId "$($manifest.servico)-smoke" -Port $manifest.portaEnsaio
foreach ($path in $layout.Versions, $layout.Data, $layout.Logs, $layout.Tmp) { New-Item -ItemType Directory -Force -Path $path | Out-Null }
Install-DomusVersion -Layout $layout -PackageDir $PackageDir -Version $version | Out-Null
Test-DomusPort -Port $layout.Port

$command = Get-DomusJavaCommand -Manifest $manifest -Layout $layout -Version $version
$arguments = @($command.JvmArgs) + @('-jar', $command.Jar) + @($command.AppArgs) | ForEach-Object { ConvertTo-DomusArgument $_ }
Write-Host "==> Subindo $($command.Java)"
$watch = [Diagnostics.Stopwatch]::StartNew()
$process = Start-Process -FilePath $command.Java -ArgumentList $arguments -WorkingDirectory $command.Dir -PassThru -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $layout.Logs 'stdout.txt') -RedirectStandardError (Join-Path $layout.Logs 'stderr.txt')
try {
    if (-not (Wait-DomusHealth -Port $layout.Port -Path $manifest.health -ExpectedVersion $version -TimeoutSec 120 -IntervalSec 1)) {
        foreach ($log in Get-ChildItem -LiteralPath $layout.Logs -File) { Write-Host "--- $($log.Name)"; Get-Content -LiteralPath $log.FullName -Tail 60 }
        throw "A versão $version não respondeu no health com o runtime jlink."
    }
    Write-Host ("==> Subiu em {0:N1} s" -f $watch.Elapsed.TotalSeconds)
    $health = Invoke-RestMethod -Uri "http://127.0.0.1:$($layout.Port)$($manifest.health)"
    if (-not ($health.memoryMb -gt 0)) { throw 'O health não traz a memória em uso (memoryMb).' }
}
finally {
    if (-not $process.HasExited) { Stop-Process -Id $process.Id -Force; $process.WaitForExit(10000) | Out-Null }
}

$database = Join-Path $layout.Data @($manifest.banco.arquivos)[0]
$check = @(Invoke-DomusDbCheck -Layout $layout -Manifest $manifest -Version $version -File $database)
Write-Host "==> Conferência do banco: $($check -join ', ')"
if ($check[0] -ne 'integrity=ok') { throw "A conferência do banco falhou: $($check -join ', ')" }

Remove-Item -LiteralPath $WorkDir -Recurse -Force -ErrorAction SilentlyContinue
Write-Host '==> Fumaça ok'
