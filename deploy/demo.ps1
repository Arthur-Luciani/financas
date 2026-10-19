<#
.SYNOPSIS
  Abre a demonstração do Cofre (ADR-0024): o mesmo jar no perfil `demo`, na porta 7321, com dados
  fictícios e nenhum caminho até os dados reais. Roda como o usuário, nunca como o serviço.

.DESCRIPTION
  - Usa o java.exe do runtime da versão no ar (lida do registro do Domus, apps\cofre.json) ou, com -Jar,
    o jar de back\target e o java do JAVA_HOME ou do PATH (desenvolvimento).
  - Tira do ambiente do processo as variáveis que levariam aos dados reais (PLUGGY_*, COFRE_*): o processo
    filho não as herda. O app também as ignora no perfil demo; esta é a primeira camada.
  - Confere que a 7321 está livre (senão, diz quem a usa), sobe, espera o /api/health com demo: true e
    abre o Edge em janela InPrivate (sem histórico, preenchimento automático nem abas do Cofre real).
  - Fechar esta janela (ou Ctrl+C) encerra a demonstração; ela não guarda nada.

.EXAMPLE
  .\deploy\demo.ps1 -Jar back\target\financas.jar
#>
param(
    [string]$Jar,
    [int]$Port = 7321,
    [string]$Registro,
    [string]$DemoDir,
    [switch]$SemNavegador,
    [switch]$NaoEsperar
)

$ErrorActionPreference = 'Stop'

function Resolve-DemoRuntime {
    <# O java.exe e o jar: os da versão no ar (pelo registro do Domus) ou, com -Jar, o de desenvolvimento. #>
    param([string]$Jar, [Parameter(Mandatory)][string]$Registro)
    if ($Jar) {
        if (-not (Test-Path -LiteralPath $Jar)) { throw "O jar $Jar não existe. Monte com 'mvn install' em back\ ou use o Cofre instalado." }
        $java = $null
        if ($env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin\java.exe' }
        if (-not $java -or -not (Test-Path -LiteralPath $java)) {
            $command = Get-Command java.exe -ErrorAction SilentlyContinue
            if (-not $command) { throw "Java não encontrado: defina o JAVA_HOME (JDK 25) ou ponha o java no PATH." }
            $java = $command.Source
        }
        return [pscustomobject]@{ Java = $java; Jar = (Resolve-Path -LiteralPath $Jar).Path }
    }
    if (-not (Test-Path -LiteralPath $Registro)) {
        throw "O Cofre não está instalado (sem $Registro). Instale com o Cofre-Setup-vX.Y.Z.exe ou use -Jar <caminho do jar>."
    }
    $app = Get-Content -LiteralPath $Registro -Raw -Encoding UTF8 | ConvertFrom-Json
    $dir = Join-Path (Join-Path $app.programa 'versoes') "v$($app.versao)"
    $java = Join-Path $dir 'runtime\bin\java.exe'
    $jarPath = Join-Path $dir 'cofre.jar'
    foreach ($file in $java, $jarPath) {
        if (-not (Test-Path -LiteralPath $file)) { throw "A versão $($app.versao) instalada não tem $file." }
    }
    return [pscustomobject]@{ Java = $java; Jar = $jarPath }
}

function Get-DemoRegistry {
    <#
      O registro do Domus (apps\<servico>.json) da instalação a que este script pertence: o install.json fica
      ao lado de setup\ e diz o serviço e a pasta de dados. Sem ele (rodando do repositório), o do Cofre real.
    #>
    param([Parameter(Mandatory)][string]$ScriptDir, [string]$ProgramData)
    $install = Join-Path (Split-Path -Parent $ScriptDir) 'install.json'
    if (Test-Path -LiteralPath $install) {
        $info = Get-Content -LiteralPath $install -Raw -Encoding UTF8 | ConvertFrom-Json
        if ($info.servico -and $info.dados) {
            return Join-Path (Join-Path (Split-Path -Parent $info.dados) 'apps') "$($info.servico).json"
        }
    }
    $base = $(if ($ProgramData) { $ProgramData } else { 'C:\ProgramData' })
    return Join-Path $base 'Domus\apps\cofre.json'
}

function Get-DemoNotDemoMessage {
    <# A porta respondeu, mas não é o modo demonstração: quase sempre é a versão instalada, anterior a ele. #>
    param([Parameter(Mandatory)][int]$Port, $Health)
    $version = $(if ($Health -and $Health.version) { " (versão $($Health.version))" } else { '' })
    return "A porta $Port respondeu, mas não é a demonstração$version. A versão instalada do Cofre é anterior ao modo demonstração: " +
        "atualize o Cofre (Cofre-Setup da versão mais nova) e abra de novo. Nada foi aberto nem alterado."
}

function Get-DemoPortOwner {
    <# Quem escuta a porta (nome e PID), ou $null se está livre. #>
    param([Parameter(Mandatory)][int]$Port)
    $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $connection) { return $null }
    $process = Get-Process -Id $connection.OwningProcess -ErrorAction SilentlyContinue
    return [pscustomobject]@{ Pid = $connection.OwningProcess; Name = $(if ($process) { $process.ProcessName } else { '?' }) }
}

function Clear-DemoEnvironment {
    <# Tira do ambiente deste processo (e dos filhos) o que levaria aos dados reais. #>
    foreach ($item in Get-ChildItem Env: | Where-Object { $_.Name -like 'PLUGGY_*' -or $_.Name -like 'COFRE_*' }) {
        Remove-Item -LiteralPath "Env:$($item.Name)"
    }
}

function Find-DemoBrowser {
    <# O Edge (vem no Windows 11), ou $null. #>
    $key = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\msedge.exe'
    if (Test-Path -LiteralPath $key) {
        $path = (Get-ItemProperty -LiteralPath $key).'(default)'
        if ($path -and (Test-Path -LiteralPath $path)) { return $path }
    }
    return $null
}

function Wait-DemoHealth {
    param([Parameter(Mandatory)][int]$Port, [Parameter(Mandatory)]$Process, [int]$TimeoutSeconds = 120)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if ($Process.HasExited) { throw "A demonstração encerrou na subida (código $($Process.ExitCode)). Veja as mensagens acima." }
        $health = $null
        try { $health = Invoke-RestMethod -Uri "http://127.0.0.1:$Port/api/health" -TimeoutSec 3 }
        catch { Start-Sleep -Milliseconds 500; continue }   # ainda subindo
        if ($health.demo -eq $true) { return }
        throw (Get-DemoNotDemoMessage -Port $Port -Health $health)
    }
    throw "A demonstração não respondeu em $TimeoutSeconds s."
}

function Get-DemoArguments {
    <#
      Os argumentos do app. Além do perfil e da porta, leva propriedades que QUALQUER versão do Cofre entende
      (banco na pasta da demo, sem sincronização, credenciais vazias, Pluggy num endereço fechado): se o jar for
      anterior ao perfil demo (o registro do Domus aponta para a versão instalada), ele sobe isolado do mesmo
      jeito e o health reprova depois, em vez de abrir os dados reais.
    #>
    param([Parameter(Mandatory)][string]$Jar, [Parameter(Mandatory)][int]$Port, [string]$DemoDir)
    # sem a barra final: "\" antes da aspa de fechamento escaparia a aspa
    $dir = $(if ($DemoDir) { $DemoDir.TrimEnd('\') } else { Join-Path $env:TEMP 'cofre-demo' })
    return @(
        '--spring.profiles.active=demo',
        "--server.port=$Port",
        "--cofre.demo.dir=$dir",
        "--cofre.data.db-path=$dir\sem-perfil-demo.db",
        '--cofre.pluggy.sync.enabled=false',
        '--cofre.pluggy.client-id=',
        '--cofre.pluggy.client-secret=',
        "--cofre.pluggy.credentials-file=$dir\sem-credenciais\pluggy.properties",
        '--cofre.pluggy.base-url=http://127.0.0.1:9',
        '--cofre.update.enabled=false',
        '--cofre.backup.daily.enabled=false'
    )
}

function Start-Demo {
    if (-not $Registro) { $Registro = Get-DemoRegistry -ScriptDir $PSScriptRoot -ProgramData $env:ProgramData }
    $runtime = Resolve-DemoRuntime -Jar $Jar -Registro $Registro
    $owner = Get-DemoPortOwner -Port $Port
    if ($owner) {
        throw "A porta $Port já está em uso por '$($owner.Name)' (PID $($owner.Pid)). Feche a demonstração anterior ou aquele programa."
    }
    Clear-DemoEnvironment
    $app = Get-DemoArguments -Jar $runtime.Jar -Port $Port -DemoDir $DemoDir |
        ForEach-Object { if ($_ -match '\s') { "`"$_`"" } else { $_ } }
    $arguments = @('-Xmx192m', '-XX:+UseSerialGC', '-Duser.language=pt', '-Duser.country=BR',
        '--enable-native-access=ALL-UNNAMED', '-jar', "`"$($runtime.Jar)`"") + $app

    Write-Host "Cofre · Demonstração: dados fictícios, só neste PC (http://localhost:$Port/)."
    Write-Host "Feche esta janela para encerrar a demonstração."
    $process = Start-Process -FilePath $runtime.Java -ArgumentList $arguments -NoNewWindow -PassThru
    try {
        Wait-DemoHealth -Port $Port -Process $process
        if (-not $SemNavegador) {
            $url = "http://localhost:$Port/"
            $edge = Find-DemoBrowser
            if ($edge) { Start-Process -FilePath $edge -ArgumentList @('--inprivate', $url) }
            else {
                Write-Warning "Edge não encontrado: abrindo o navegador padrão. Use uma janela anônima, para não misturar com o Cofre real."
                Start-Process $url
            }
        }
        $process.WaitForExit()
    }
    finally {
        if (-not $process.HasExited) { Stop-Process -Id $process.Id -Force }
    }
}

# Dot-sourced (pelo Pester), só define as funções.
if ($MyInvocation.InvocationName -ne '.') {
    try { Start-Demo }
    catch {
        # o atalho abre uma janela própria: sem esta espera ela fecharia antes de dar para ler o motivo
        Write-Host ''
        Write-Host 'Não foi possível abrir a demonstração:' -ForegroundColor Red
        Write-Host $_.Exception.Message
        if (-not $NaoEsperar) { [void](Read-Host 'Pressione Enter para fechar') }
        exit 1
    }
}
