<#
.SYNOPSIS
  Gera o Java próprio do app (ADR-0025, item 4): um runtime `jlink` só com os módulos de
  runtime-modules.txt, em build\runtime. Compatível com o Windows PowerShell 5.1.

.PARAMETER JdkHome
  O JDK que fornece o jlink e os módulos (o Temurin 25). Padrão: JAVA_HOME.
#>
param(
    [string]$JdkHome = $env:JAVA_HOME,
    [string]$Output = (Join-Path $PSScriptRoot '..\build\runtime')
)

$ErrorActionPreference = 'Stop'

if (-not $JdkHome) { throw 'Defina JAVA_HOME (o JDK 25) ou passe -JdkHome.' }
$jlink = Join-Path $JdkHome 'bin\jlink.exe'
if (-not (Test-Path -LiteralPath $jlink)) { throw "jlink não encontrado em $jlink." }

$modules = @(Get-Content -LiteralPath (Join-Path $PSScriptRoot 'runtime-modules.txt') -Encoding UTF8 |
    ForEach-Object { ($_ -replace '#.*$', '').Trim() } | Where-Object { $_ })
if ($modules.Count -eq 0) { throw 'runtime-modules.txt sem módulos.' }

$Output = [IO.Path]::GetFullPath($Output)
if (Test-Path -LiteralPath $Output) { Remove-Item -LiteralPath $Output -Recurse -Force }
New-Item -ItemType Directory -Force -Path (Split-Path $Output) | Out-Null

Write-Host "==> jlink: $($modules -join ',')"
# --include-locales: do jdk.localedata, só o português e o inglês (o resto pesa ~30 MB).
& $jlink --add-modules ($modules -join ',') --include-locales=en,pt --strip-debug --no-man-pages `
    --no-header-files --compress=zip-9 --output $Output
if ($LASTEXITCODE -ne 0) { throw "jlink falhou (código $LASTEXITCODE)." }

$bytes = (Get-ChildItem -LiteralPath $Output -Recurse -File | Measure-Object -Property Length -Sum).Sum
Write-Host ("==> runtime em {0}: {1:N1} MB" -f $Output, ($bytes / 1MB))
