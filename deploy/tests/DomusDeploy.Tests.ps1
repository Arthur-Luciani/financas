# Pester 5: Invoke-Pester deploy/tests (no CI, no Windows PowerShell 5.1, job `windows`).
# Os testes não instalam serviço, não chamam a rede e não mexem fora do TestDrive: o que fala com o
# Windows (serviço, health, Java) é substituído por Mock dentro do módulo.

BeforeDiscovery {
    # As ACLs protegidas só funcionam (e o TestDrive só é apagável) com o token elevado.
    $principal = New-Object Security.Principal.WindowsPrincipal ([Security.Principal.WindowsIdentity]::GetCurrent())
    $NotAdmin = -not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

BeforeAll {
    Import-Module (Join-Path $PSScriptRoot '..\DomusDeploy.psm1') -Force
    $script:ManifestPath = Join-Path $PSScriptRoot '..\app.json'

    function New-TestManifest {
        <# Um manifesto de outro app, para provar que o motor não depende do Cofre. #>
        param([hashtable]$Override = @{})
        $manifest = [ordered]@{
            id                 = 'exemplo'
            appId              = '0B5E4C1A-7F2D-4E8B-9A31-6C2D8E4F1A70'
            nome               = 'Exemplo'
            icone              = 'app.ico'
            descricao          = 'App de exemplo'
            servico            = 'exemplo'
            porta              = 7330
            portaEnsaio        = 7339
            runtime            = 'java'
            artefato           = 'exemplo.jar'
            health             = '/api/health'
            argumentosJvm      = @('-Xmx64m', '-Djava.io.tmpdir={tmp}')
            argumentosApp      = @('--server.port={porta}', '--db={dados}\exemplo.db', '--log={logs}\exemplo.log')
            pastasDoServico    = @('dados', 'logs', 'tmp', 'atualizacao')
            pastasPrivadas     = @('dados', 'logs')
            banco              = [ordered]@{ arquivos = @('exemplo.db', 'exemplo.db-wal'); verificar = @('verificar', '{arquivo}') }
            primeiraInstalacao = [ordered]@{ origem = '{perfil}\.exemplo'; arquivos = @('exemplo.db', 'segredo.properties'); guardarEm = 'antes' }
        }
        foreach ($key in $Override.Keys) { $manifest[$key] = $Override[$key] }
        return ($manifest | ConvertTo-Json -Depth 5 | ConvertFrom-Json)
    }

    function New-TestLayout {
        param($Manifest = (New-TestManifest), [int]$Port = 0)
        $root = Join-Path $TestDrive ("p-" + [guid]::NewGuid().ToString('N').Substring(0, 6))
        $params = @{ Manifest = $Manifest; Root = (Join-Path $root 'Programa'); DataRoot = (Join-Path $root 'Dados\Exemplo') }
        if ($Port) { $params.Port = $Port }
        return Get-DomusLayout @params
    }

    function New-TestPackage {
        <# Uma pasta de versão falsa: o "jar" guarda a versão, para conferir qual está no ar. #>
        param([Parameter(Mandatory)][string]$Version, $Manifest = (New-TestManifest))
        $dir = Join-Path $TestDrive "pacotes\$($Manifest.id)-v$Version"
        New-Item -ItemType Directory -Force -Path (Join-Path $dir 'runtime\bin') | Out-Null
        Set-Content -LiteralPath (Join-Path $dir $Manifest.artefato) -Value "jar $Version"
        Set-Content -LiteralPath (Join-Path $dir 'runtime\bin\java.exe') -Value 'java'
        return $dir
    }

    function Get-Fixture([string]$Name) {
        <# Saídas gravadas do `tailscale status --json` e do `tailscale serve status --json` (anonimizadas). #>
        return Get-Content -LiteralPath (Join-Path $PSScriptRoot "fixtures\tailscale\$Name") -Raw -Encoding UTF8
    }

    # SDDL padrão de um serviço novo (sc sdshow), com o SACL.
    $script:DefaultSddl = 'D:(A;;CCLCSWRPWPDTLOCRRC;;;SY)(A;;CCDCLCSWRPWPDTLOCRSDRCWDWO;;;BA)(A;;CCLCSWLOCRRC;;;IU)' +
        '(A;;CCLCSWLOCRRC;;;SU)S:(AU;FA;CCDCLCSWRPWPDTLOCRSDRCWDWO;;;WD)'
}

Describe 'Manifesto' {
    It 'o app.json do repositório é válido' {
        $manifest = Read-DomusManifest -Path $script:ManifestPath
        $manifest.id | Should -Not -BeNullOrEmpty
        $manifest.porta | Should -BeGreaterOrEqual 7300
        $manifest.porta | Should -BeLessOrEqual 7399
    }

    It 'o atalho extra do repositório aponta para um script que existe ao lado do manifesto' {
        $manifest = Read-DomusManifest -Path $script:ManifestPath
        foreach ($atalho in @($manifest.atalhosExtras)) {
            Test-Path -LiteralPath (Join-Path (Split-Path $script:ManifestPath) $atalho.script) | Should -BeTrue -Because $atalho.script
        }
    }

    It 'aceita um manifesto completo' {
        { Assert-DomusManifest (New-TestManifest) } | Should -Not -Throw
    }

    It 'recusa campo obrigatório ausente' {
        $manifest = New-TestManifest
        $manifest.PSObject.Properties.Remove('artefato')
        { Assert-DomusManifest $manifest } | Should -Throw '*artefato*'
    }

    It 'recusa porta fora da faixa do Domus' {
        { Assert-DomusManifest (New-TestManifest @{ porta = 8081 }) } | Should -Throw '*7300*'
        { Assert-DomusManifest (New-TestManifest @{ portaEnsaio = 7400 }) } | Should -Throw '*7300*'
    }

    It 'o companheiro do repositório (o Ollama) declara a api da bandeja e onde achar o programa' {
        $manifest = Read-DomusManifest -Path $script:ManifestPath
        $manifest.companheiro.nome | Should -Be 'Ollama'
        $manifest.companheiro.api | Should -Be '/api/orders/ollama/tray'
        @($manifest.companheiro.executaveis).Count | Should -BeGreaterThan 0
        $manifest.companheiro.argumentos | Should -Be 'serve'
        $manifest.companheiro.ambiente | Should -Be 'OLLAMA_HOST'
    }

    It 'companheiro: nome, api com "/" e ao menos um caminho, sem itens vazios' {
        $ok = [ordered]@{ nome = 'Ollama'; api = '/api/tray'; executaveis = @('%LOCALAPPDATA%\Programs\Ollama\ollama.exe'); argumentos = 'serve' }
        { Assert-DomusManifest (New-TestManifest @{ companheiro = $ok }) } | Should -Not -Throw
        { Assert-DomusManifest (New-TestManifest @{ companheiro = [ordered]@{ api = '/api/tray'; executaveis = @('a.exe') } }) } | Should -Throw '*companheiro*nome*'
        { Assert-DomusManifest (New-TestManifest @{ companheiro = [ordered]@{ nome = 'X'; api = 'api/tray'; executaveis = @('a.exe') } }) } | Should -Throw '*companheiro.api*'
        { Assert-DomusManifest (New-TestManifest @{ companheiro = [ordered]@{ nome = 'X'; api = '/api/tray'; executaveis = @() } }) } | Should -Throw '*companheiro.executaveis*'
        { Assert-DomusManifest (New-TestManifest @{ companheiro = [ordered]@{ nome = 'X'; api = '/api/tray' } }) } | Should -Throw '*companheiro.executaveis*'
        { Assert-DomusManifest (New-TestManifest @{ companheiro = [ordered]@{ nome = 'X'; api = '/api/tray'; executaveis = @('a.exe', ' ') } }) } | Should -Throw '*companheiro.executaveis*'
    }

    It 'companheiro: o ambiente, se declarado, é o nome de uma variável de ambiente' {
        $base = [ordered]@{ nome = 'X'; api = '/api/tray'; executaveis = @('a.exe') }
        { Assert-DomusManifest (New-TestManifest @{ companheiro = $base }) } | Should -Not -Throw
        foreach ($name in 'OLLAMA_HOST', '_X1', 'Host') {
            $withName = [ordered]@{ nome = 'X'; api = '/api/tray'; executaveis = @('a.exe'); ambiente = $name }
            { Assert-DomusManifest (New-TestManifest @{ companheiro = $withName }) } | Should -Not -Throw -Because $name
        }
        foreach ($name in '', ' ', '1X', 'A=B', 'A B', 'A;B', 'Á', "OLLAMA_HOST`n") {
            $bad = [ordered]@{ nome = 'X'; api = '/api/tray'; executaveis = @('a.exe'); ambiente = $name }
            { Assert-DomusManifest (New-TestManifest @{ companheiro = $bad }) } | Should -Throw '*companheiro.ambiente*' -Because "'$($name.Trim())'"
        }
    }

    It 'recusa id que não serve de nome de serviço' {
        { Assert-DomusManifest (New-TestManifest @{ id = 'Meu App' }) } | Should -Throw '*id*'
    }

    It 'recusa marcador desconhecido nos argumentos' {
        { Assert-DomusManifest (New-TestManifest @{ argumentosApp = @('--x={desconhecido}') }) } | Should -Throw '*desconhecido*'
    }

    It 'recusa pasta do serviço fora das conhecidas e pasta privada que o serviço não usa' {
        { Assert-DomusManifest (New-TestManifest @{ pastasDoServico = @('dados', 'windows') }) } | Should -Throw '*windows*'
        { Assert-DomusManifest (New-TestManifest @{ pastasDoServico = @('dados'); pastasPrivadas = @('logs') }) } | Should -Throw '*logs*'
    }

    It 'o appId do instalador é um GUID fixo' {
        { Assert-DomusManifest (New-TestManifest @{ appId = 'exemplo' }) } | Should -Throw '*appId*'
        { Assert-DomusManifest (New-TestManifest @{ appId = '{0B5E4C1A-7F2D-4E8B-9A31-6C2D8E4F1A70}' }) } | Should -Throw '*appId*'
    }

    It 'o ícone é um .ico' {
        { Assert-DomusManifest (New-TestManifest @{ icone = 'app.png' }) } | Should -Throw '*icone*'
    }

    It 'portasExtras: dentro da faixa do Domus e sem repetir a porta do app nem a de ensaio' {
        { Assert-DomusManifest (New-TestManifest @{ portasExtras = @(7331) }) } | Should -Not -Throw
        { Assert-DomusManifest (New-TestManifest @{ portasExtras = @(8081) }) } | Should -Throw '*portasExtras*7300*'
        { Assert-DomusManifest (New-TestManifest @{ portasExtras = @(7330) }) } | Should -Throw '*portasExtras*7330*'
        { Assert-DomusManifest (New-TestManifest @{ portasExtras = @(7339) }) } | Should -Throw '*portasExtras*7339*'
    }

    It 'atalhosExtras: nome e um script .ps1 que fica ao lado do manifesto' {
        $ok = [ordered]@{ nome = 'Demonstração'; script = 'demo.ps1' }
        { Assert-DomusManifest (New-TestManifest @{ atalhosExtras = @($ok) }) } | Should -Not -Throw
        { Assert-DomusManifest (New-TestManifest @{ atalhosExtras = @([ordered]@{ script = 'demo.ps1' }) }) } | Should -Throw '*atalhosExtras*nome*'
        { Assert-DomusManifest (New-TestManifest @{ atalhosExtras = @([ordered]@{ nome = 'X'; script = 'demo.bat' }) }) } | Should -Throw '*atalhosExtras*.ps1*'
        { Assert-DomusManifest (New-TestManifest @{ atalhosExtras = @([ordered]@{ nome = 'X'; script = '..\fora.ps1' }) }) } | Should -Throw '*atalhosExtras*.ps1*'
    }

    It 'aceita o marcador {tailnet} (o endereço do celular)' {
        { Assert-DomusManifest (New-TestManifest @{ argumentosApp = @('--acesso={tailnet}') }) } | Should -Not -Throw
    }
}

Describe 'Get-DomusLayout' {
    It 'usa Program Files\Domus\<Nome> e ProgramData\Domus\<Nome> por padrão' {
        $layout = Get-DomusLayout -Manifest (New-TestManifest)
        $layout.Root | Should -Be (Join-Path $env:ProgramFiles 'Domus\Exemplo')
        $layout.DataRoot | Should -Be (Join-Path $env:ProgramData 'Domus\Exemplo')
        $layout.ServiceId | Should -Be 'exemplo'
        $layout.Port | Should -Be 7330
        $layout.Registration | Should -Be (Join-Path $env:ProgramData 'Domus\apps\exemplo.json')
    }

    It 'o ensaio muda raízes, serviço e porta, e o registro fica ao lado dos dados do ensaio' {
        $layout = Get-DomusLayout -Manifest (New-TestManifest) -Root 'D:\e\Programa' -DataRoot 'D:\e\Dados\Exemplo' `
            -ServiceId 'exemplo-ensaio' -Port 7339
        $layout.Versions | Should -Be 'D:\e\Programa\versoes'
        $layout.Setup | Should -Be 'D:\e\Programa\setup'
        $layout.InstallInfo | Should -Be 'D:\e\Programa\install.json'
        $layout.Data | Should -Be 'D:\e\Dados\Exemplo\dados'
        $layout.Logs | Should -Be 'D:\e\Dados\Exemplo\logs'
        $layout.Tmp | Should -Be 'D:\e\Dados\Exemplo\tmp'
        $layout.Downloads | Should -Be 'D:\e\Dados\Exemplo\downloads'
        $layout.Registration | Should -Be 'D:\e\Dados\apps\exemplo-ensaio.json'
        $layout.ServiceId | Should -Be 'exemplo-ensaio'
        $layout.Port | Should -Be 7339
    }

    It 'o layout de uma instalação existente sai do install.json dela (o desinstalador só sabe a raiz)' {
        $ensaio = Get-DomusLayout -Manifest (New-TestManifest) -Root (Join-Path $TestDrive 'ens\Programa') `
            -DataRoot (Join-Path $TestDrive 'ens\Dados\Exemplo') -ServiceId 'exemplo-ensaio' -Port 7339
        Set-DomusInstallInfo -Layout $ensaio -Values @{ versao = '1.0.0' }

        $found = Get-DomusLayout -Manifest (New-TestManifest) -Root (Join-Path $TestDrive 'ens\Programa') -FromInstallInfo

        $found.ServiceId | Should -Be 'exemplo-ensaio'
        $found.Port | Should -Be 7339
        $found.DataRoot | Should -Be $ensaio.DataRoot
        $found.Registration | Should -Be $ensaio.Registration
    }

    It 'grava e lê o install.json' {
        $layout = New-TestLayout
        Get-DomusInstallInfo -Layout $layout | Should -BeNullOrEmpty
        Set-DomusInstallInfo -Layout $layout -Values @{ versao = '1.2.3'; anterior = $null; conta = 'virtual' }
        $info = Get-DomusInstallInfo -Layout $layout
        $info.versao | Should -Be '1.2.3'
        $info.conta | Should -Be 'virtual'
        $info.porta | Should -Be 7330
        $info.servico | Should -Be 'exemplo'
    }
}

Describe 'Versões' {
    It 'aceita vX.Y.Z e X.Y.Z e recusa o resto' {
        ConvertTo-DomusVersion 'v1.10.2' | Should -Be ([version]'1.10.2')
        ConvertTo-DomusVersion '1.2.3' | Should -Be ([version]'1.2.3')
        ConvertTo-DomusVersion 'v1.2' | Should -BeNullOrEmpty
        ConvertTo-DomusVersion '.tmp-v1.2.3' | Should -BeNullOrEmpty
    }

    It 'guarda a no ar e a anterior e apaga o resto' {
        Select-DomusVersionsToRemove -Names @('v1.0.0', 'v1.1.0', 'v1.2.0', 'v1.3.0') -Current '1.3.0' |
            Should -Be @('v1.1.0', 'v1.0.0')
    }

    It 'a anterior é a mais nova abaixo da no ar, mesmo depois de voltar versão' {
        # voltou da 1.3.0 para a 1.2.0: a 1.3.0 sai, fica a 1.1.0 para voltar
        Select-DomusVersionsToRemove -Names @('v1.1.0', 'v1.2.0', 'v1.3.0') -Current 'v1.2.0' | Should -Be @('v1.3.0')
    }

    It 'com a anterior informada (a de onde a atualização veio), guarda ela, mesmo que não seja a mais nova abaixo' {
        # 1.0.0 → 1.1.0 → voltou para 1.0.0 → 1.2.0: a anterior é a 1.0.0, não a 1.1.0
        Select-DomusVersionsToRemove -Names @('v1.0.0', 'v1.1.0', 'v1.2.0') -Current '1.2.0' -Previous '1.0.0' |
            Should -Be @('v1.1.0')
    }

    It 'nunca apaga a no ar e ignora pastas que não são versão' {
        Select-DomusVersionsToRemove -Names @('v1.0.0') -Current '1.0.0' | Should -BeNullOrEmpty
        Select-DomusVersionsToRemove -Names @('v1.0.0', 'v0.9.0', '.tmp-v2.0.0', 'lixo') -Current '1.0.0' | Should -BeNullOrEmpty
    }
}

Describe 'Wait-DomusHealth' {
    It 'aceita um health só com a versão (outro app do Domus pode não ter db nem memoryMb)' {
        Mock -ModuleName DomusDeploy Invoke-RestMethod { [pscustomobject]@{ version = '2.0.0' } }
        Wait-DomusHealth -Port 7330 -Path '/health' -ExpectedVersion 'v2.0.0' -TimeoutSec 5 -IntervalSec 1 | Should -BeTrue
    }

    It 'outra versão não serve' {
        Mock -ModuleName DomusDeploy Invoke-RestMethod { [pscustomobject]@{ version = '1.9.0' } }
        Mock -ModuleName DomusDeploy Start-Sleep { }
        Wait-DomusHealth -Port 7330 -Path '/health' -ExpectedVersion '2.0.0' -TimeoutSec 1 -IntervalSec 1 3>$null | Should -BeFalse
    }
}

Describe 'Get-DomusServiceSid' {
    It 'é o SID que o Windows dá ao serviço (conferido com sc showsid)' {
        Get-DomusServiceSid 'cofre-ensaio' | Should -Be 'S-1-5-80-4036529454-1512077124-3715517050-1083056954-2108558468'
        Get-DomusServiceSid 'COFRE-ENSAIO' | Should -Be (Get-DomusServiceSid 'cofre-ensaio')
    }
}

Describe 'New-DomusServiceXml' {
    BeforeAll {
        $manifest = New-TestManifest
        $layout = Get-DomusLayout -Manifest $manifest -Root 'C:\Program Files\Domus\Exemplo' -DataRoot 'C:\ProgramData\Domus\Exemplo'
        $xmlText = New-DomusServiceXml -Manifest $manifest -Layout $layout -Version '1.2.3' -Account virtual
        $xml = [xml]$xmlText
    }

    It 'roda o java.exe do runtime da versão' {
        $xml.service.id | Should -Be 'exemplo'
        $xml.service.name | Should -Be 'Exemplo'
        $xml.service.executable | Should -Be 'C:\Program Files\Domus\Exemplo\versoes\v1.2.3\runtime\bin\java.exe'
        $xml.service.workingdirectory | Should -Be 'C:\Program Files\Domus\Exemplo\versoes\v1.2.3'
    }

    It 'resolve os marcadores e põe entre aspas o que tem espaço' {
        $xml.service.arguments | Should -Be ('-Xmx64m -Djava.io.tmpdir=C:\ProgramData\Domus\Exemplo\tmp ' +
            '-jar "C:\Program Files\Domus\Exemplo\versoes\v1.2.3\exemplo.jar" --server.port=7330 ' +
            '--db=C:\ProgramData\Domus\Exemplo\dados\exemplo.db --log=C:\ProgramData\Domus\Exemplo\logs\exemplo.log')
    }

    It 'a porta é a do layout (o ensaio usa a sua)' {
        $ensaio = Get-DomusLayout -Manifest $manifest -Root 'C:\e\P' -DataRoot 'C:\e\D' -ServiceId 'exemplo-ensaio' -Port 7339
        $other = [xml](New-DomusServiceXml -Manifest $manifest -Layout $ensaio -Version '1.2.3' -Account virtual)
        $other.service.id | Should -Be 'exemplo-ensaio'
        $other.service.arguments | Should -Match '--server.port=7339'
    }

    It 'o ensaio tem nome de exibição próprio (o Windows recusa dois serviços com o mesmo nome)' {
        $ensaio = Get-DomusLayout -Manifest $manifest -Root 'C:\e\P' -DataRoot 'C:\e\D' -ServiceId 'exemplo-ensaio' -Port 7339
        $other = [xml](New-DomusServiceXml -Manifest $manifest -Layout $ensaio -Version '1.2.3' -Account virtual)
        $other.service.name | Should -Be 'Exemplo (exemplo-ensaio)'
        $xml.service.name | Should -Be 'Exemplo'
    }

    It 'conta virtual do próprio serviço, sem senha' {
        $xml.service.serviceaccount.domain | Should -Be 'NT SERVICE'
        $xml.service.serviceaccount.user | Should -Be 'exemplo'
        $xml.service.serviceaccount.SelectSingleNode('password') | Should -BeNullOrEmpty
    }

    It 'LocalSystem não declara conta' {
        $local = [xml](New-DomusServiceXml -Manifest $manifest -Layout $layout -Version '1.2.3' -Account localsystem)
        $local.service.SelectSingleNode('serviceaccount') | Should -BeNullOrEmpty
    }

    It 'sobe sozinho, atrasado, reinicia se cair e para com Ctrl+C e prazo' {
        $xml.service.startmode | Should -Be 'Automatic'
        $xml.service.delayedAutoStart | Should -Be 'true'
        $xml.service.stopparentprocessfirst | Should -Be 'true'
        $xml.service.stoptimeout | Should -Be '30 sec'
        @($xml.service.onfailure | ForEach-Object { $_.delay }) | Should -Be @('10 sec', '30 sec', '60 sec')
        $xml.service.resetfailure | Should -Be '1 hour'
    }

    It 'log do WinSW nos logs do app, por tamanho, 3 arquivos' {
        $xml.service.logpath | Should -Be 'C:\ProgramData\Domus\Exemplo\logs'
        $xml.service.log.mode | Should -Be 'roll-by-size'
        $xml.service.log.keepFiles | Should -Be '3'
    }

    It 'o endereço do tailnet entra pelo marcador {tailnet}; sem ele, vazio' {
        $withTailnet = New-TestManifest @{ argumentosApp = @('--server.port={porta}', '--acesso={tailnet}') }
        $on = [xml](New-DomusServiceXml -Manifest $withTailnet -Layout $layout -Version '1.2.3' -Account virtual -TailnetUrl 'https://pc.tailnet.ts.net:7330')
        $on.service.arguments | Should -Match '--acesso=https://pc.tailnet.ts.net:7330$'
        $off = [xml](New-DomusServiceXml -Manifest $withTailnet -Layout $layout -Version '1.2.3' -Account virtual)
        $off.service.arguments | Should -Match '--acesso=$'
    }

    It 'escapa o que o XML não aceita' {
        $special = New-TestManifest @{ argumentosApp = @('--nome=A&B<C>') }
        $text = New-DomusServiceXml -Manifest $special -Layout $layout -Version '1.2.3' -Account virtual
        ([xml]$text).service.arguments | Should -Match '--nome=A&B<C>'
    }
}

Describe 'Portas' {
    BeforeAll {
        $excluded = @([pscustomobject]@{ Start = 7300; End = 7310 })
        $dynamic = [pscustomobject]@{ Start = 49152; End = 65535 }
    }

    It 'livre: nenhum problema' {
        Get-DomusPortProblem -Port 7320 -ExcludedRanges $excluded -Listening @{} -DynamicRange $dynamic | Should -BeNullOrEmpty
    }

    It 'em uso: diz quem ocupa' {
        $problem = Get-DomusPortProblem -Port 7320 -ExcludedRanges @() -Listening @{ 7320 = $PID } -DynamicRange $dynamic
        $problem | Should -Match "PID $PID"
        $problem | Should -Match ((Get-Process -Id $PID).ProcessName)
    }

    It 'numa faixa excluída pelo Windows ou na faixa dinâmica' {
        Get-DomusPortProblem -Port 7305 -ExcludedRanges $excluded -Listening @{} -DynamicRange $dynamic | Should -Match 'reservada'
        Get-DomusPortProblem -Port 50000 -ExcludedRanges @() -Listening @{} -DynamicRange $dynamic | Should -Match 'dinâmica'
    }

    It 'Test-DomusPort para e explica, e nunca escolhe outra porta' {
        Mock -ModuleName DomusDeploy Get-DomusExcludedPortRanges { @() }
        Mock -ModuleName DomusDeploy Get-DomusDynamicPortRange { [pscustomobject]@{ Start = 49152; End = 65535 } }
        Mock -ModuleName DomusDeploy Get-DomusListeningPorts { @{ 7320 = $PID } }
        { Test-DomusPort -Port 7320 } | Should -Throw '*7320*PID*'
        Test-DomusPort -Port 7321 | Should -BeNullOrEmpty
    }

    It 'só conta quem escuta onde o app escuta (127.0.0.1): o tailscaled no IP do tailnet não ocupa a porta' {
        $connections = @(
            [pscustomobject]@{ LocalAddress = '100.101.102.103'; LocalPort = 7329; OwningProcess = 10 },
            [pscustomobject]@{ LocalAddress = 'fd7a:115c:a1e0::1'; LocalPort = 7329; OwningProcess = 10 },
            [pscustomobject]@{ LocalAddress = '192.168.0.10'; LocalPort = 7331; OwningProcess = 11 },
            [pscustomobject]@{ LocalAddress = '127.0.0.1'; LocalPort = 7320; OwningProcess = 20 },
            [pscustomobject]@{ LocalAddress = '0.0.0.0'; LocalPort = 8001; OwningProcess = 21 },
            [pscustomobject]@{ LocalAddress = '::'; LocalPort = 5183; OwningProcess = 22 },
            [pscustomobject]@{ LocalAddress = '::1'; LocalPort = 7330; OwningProcess = 23 })
        $map = ConvertFrom-DomusListeners -Connections $connections
        $map.ContainsKey(7329) | Should -BeFalse
        $map.ContainsKey(7331) | Should -BeFalse
        $map[7320] | Should -Be 20
        $map[8001] | Should -Be 21
        $map[5183] | Should -Be 22
        $map[7330] | Should -Be 23
    }

    It 'lê a saída do netsh' {
        $ranges = ConvertFrom-DomusExcludedPortRanges @('Start Port    End Port', '----------    --------',
            '      5357        5357', '     50000       50059     *', '', '* - Administered port exclusions.')
        $ranges.Count | Should -Be 2
        $ranges[1].Start | Should -Be 50000
        $ranges[1].End | Should -Be 50059
        $dynamic = ConvertFrom-DomusDynamicPortRange @('Protocol tcp Dynamic Port Range', '---', 'Start Port      : 49152',
            'Number of Ports : 16384')
        $dynamic.Start | Should -Be 49152
        $dynamic.End | Should -Be 65535
    }
}

Describe 'Registro do app no Domus' {
    It 'grava id, nome, serviço, porta, versão, pastas e o endereço do tailnet, e apaga' {
        $layout = New-TestLayout
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest) -Version '1.2.3' -TailnetUrl 'https://pc.tail.ts.net:7330'
        $app = Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json
        $app.id | Should -Be 'exemplo'
        $app.nome | Should -Be 'Exemplo'
        $app.servico | Should -Be 'exemplo'
        $app.porta | Should -Be 7330
        $app.versao | Should -Be '1.2.3'
        $app.programa | Should -Be $layout.Root
        $app.dados | Should -Be $layout.DataRoot
        $app.health | Should -Be 'http://127.0.0.1:7330/api/health'
        $app.url | Should -Be 'http://localhost:7330/'
        $app.tailnet | Should -Be 'https://pc.tail.ts.net:7330'

        Unregister-DomusApp -Layout $layout
        Test-Path -LiteralPath $layout.Registration | Should -BeFalse
    }

    It 'sem atalhos extras, o registro não tem o campo; com eles, a bandeja recebe nome e script' {
        $layout = New-TestLayout
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest) -Version '1.2.3'
        (Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json).atalhos | Should -BeNullOrEmpty

        $manifest = New-TestManifest @{ atalhosExtras = @([ordered]@{ nome = 'Demonstração'; script = 'demo.ps1' }) }
        Register-DomusApp -Layout $layout -Manifest $manifest -Version '1.2.3'
        $json = Get-Content -LiteralPath $layout.Registration -Raw -Encoding UTF8
        $json | Should -Match '"atalhos":\s*\['
        $atalhos = (ConvertFrom-Json $json).atalhos
        $atalhos.Count | Should -Be 1
        $atalhos[0].nome | Should -Be 'Exemplo · Demonstração'
        $atalhos[0].script | Should -Be (Join-Path $layout.Setup 'demo.ps1')
    }

    It 'sem companheiro, o registro não tem o campo; com ele, a bandeja recebe nome, api (na porta do app), programas e argumentos' {
        $layout = New-TestLayout
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest) -Version '1.2.3'
        (Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json).companheiro | Should -BeNullOrEmpty

        $companion = [ordered]@{
            nome        = 'Ollama'
            api         = '/api/tray'
            executaveis = @('%LOCALAPPDATA%\Programs\Ollama\ollama.exe', '%ProgramFiles%\Ollama\ollama.exe')
            argumentos  = 'serve'
            ambiente    = 'OLLAMA_HOST'
        }
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest @{ companheiro = $companion }) -Version '1.2.3'
        $json = Get-Content -LiteralPath $layout.Registration -Raw -Encoding UTF8
        $json | Should -Match '"executaveis":\s*\['
        $registered = (ConvertFrom-Json $json).companheiro
        $registered.nome | Should -Be 'Ollama'
        $registered.api | Should -Be 'http://127.0.0.1:7330/api/tray'
        @($registered.executaveis).Count | Should -Be 2
        $registered.executaveis[0] | Should -Be '%LOCALAPPDATA%\Programs\Ollama\ollama.exe'
        $registered.argumentos | Should -Be 'serve'
        $registered.ambiente | Should -Be 'OLLAMA_HOST'
    }

    It 'o companheiro sem ambiente fica com o campo vazio no registro: a bandeja não passa variável nenhuma' {
        $layout = New-TestLayout
        $companion = [ordered]@{ nome = 'Ollama'; api = '/api/tray'; executaveis = @('a.exe'); argumentos = 'serve' }
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest @{ companheiro = $companion }) -Version '1.2.3'

        $registered = (Get-Content -LiteralPath $layout.Registration -Raw -Encoding UTF8 | ConvertFrom-Json).companheiro
        $registered.ambiente | Should -BeNullOrEmpty
        $registered.argumentos | Should -Be 'serve'
    }

    It 'o companheiro com um caminho só continua uma lista no registro' {
        $layout = New-TestLayout
        $companion = [ordered]@{ nome = 'Ollama'; api = '/api/tray'; executaveis = @('a.exe'); argumentos = 'serve' }
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest @{ companheiro = $companion }) -Version '1.2.3'

        (Get-Content -LiteralPath $layout.Registration -Raw -Encoding UTF8) | Should -Match '"executaveis":\s*\['
    }

    It 'não apaga o registro de outra instalação com o mesmo serviço' {
        $layout = New-TestLayout
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest) -Version '1.2.3'
        $other = Get-DomusLayout -Manifest (New-TestManifest) -Root (Join-Path $TestDrive 'outra\Programa') -DataRoot $layout.DataRoot
        $other.Registration | Should -Be $layout.Registration

        Unregister-DomusApp -Layout $other
        Test-Path -LiteralPath $layout.Registration | Should -BeTrue
    }
}

Describe 'Initialize-DomusFolders' -Skip:$NotAdmin {
    BeforeAll {
        $sid = Get-DomusServiceSid 'exemplo-teste'
        $layout = New-TestLayout
        Initialize-DomusFolders -Layout $layout -Manifest (New-TestManifest) -ServiceSid $sid
        function Get-Aces([string]$Path) {
            return @((Get-Acl -LiteralPath $Path).Access | ForEach-Object {
                    [pscustomobject]@{ Sid = $_.IdentityReference.Translate([Security.Principal.SecurityIdentifier]).Value; Rights = $_.FileSystemRights }
                })
        }
    }

    It 'cria todas as pastas' {
        foreach ($path in $layout.Root, $layout.Versions, $layout.Setup, $layout.Data, $layout.Logs, $layout.Tmp, $layout.Updates, $layout.Downloads) {
            Test-Path -LiteralPath $path | Should -BeTrue
        }
    }

    It 'a pasta de dados do app não herda de cima' {
        (Get-Acl -LiteralPath $layout.DataRoot).AreAccessRulesProtected | Should -BeTrue
    }

    It 'o serviço modifica onde escreve e não onde não escreve' {
        (Get-Aces $layout.Data | Where-Object Sid -eq $sid).Rights | Should -Match 'Modify'
        (Get-Aces $layout.Tmp | Where-Object Sid -eq $sid).Rights | Should -Match 'Modify'
        (Get-Aces $layout.Updates | Where-Object Sid -eq $sid).Rights | Should -Match 'Modify'
        Get-Aces $layout.Downloads | Where-Object { $_.Sid -eq $sid -and "$($_.Rights)" -match 'Modify' } | Should -BeNullOrEmpty
    }

    It 'Usuários não leem dados nem logs, e leem o resto' {
        Get-Aces $layout.Data | Where-Object Sid -eq 'S-1-5-32-545' | Should -BeNullOrEmpty
        Get-Aces $layout.Logs | Where-Object Sid -eq 'S-1-5-32-545' | Should -BeNullOrEmpty
        Get-Aces $layout.Tmp | Where-Object Sid -eq 'S-1-5-32-545' | Should -Not -BeNullOrEmpty
    }

    It 'nenhuma pasta privada deixa Usuários autenticados ou Todos' {
        foreach ($path in $layout.Data, $layout.Logs) {
            Get-Aces $path | Where-Object { $_.Sid -in 'S-1-5-11', 'S-1-1-0' } | Should -BeNullOrEmpty
        }
    }
}

Describe 'Copy-DomusFirstInstallData' {
    BeforeEach {
        $manifest = New-TestManifest
        $layout = New-TestLayout
        New-Item -ItemType Directory -Force -Path $layout.Data | Out-Null
        $profileDir = Join-Path $TestDrive ("perfil-" + [guid]::NewGuid().ToString('N').Substring(0, 6))
        $source = Join-Path $profileDir '.exemplo'
        New-Item -ItemType Directory -Force -Path $source | Out-Null
        Set-Content -LiteralPath (Join-Path $source 'exemplo.db') -Value 'banco real'
        Set-Content -LiteralPath (Join-Path $source 'segredo.properties') -Value 'clientId=x'
        Mock -ModuleName DomusDeploy Invoke-DomusDbCheck { @('integrity=ok', 'transactions=42') }
    }

    It 'copia, confere e move os originais, sem apagar' {
        $result = Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir

        $result.Copied | Should -BeTrue
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be 'banco real'
        Get-Content -LiteralPath (Join-Path $layout.Data 'segredo.properties') | Should -Be 'clientId=x'
        Test-Path -LiteralPath (Join-Path $source 'exemplo.db') | Should -BeFalse
        Get-Content -LiteralPath (Join-Path $source 'antes\exemplo.db') | Should -Be 'banco real'
        Get-Content -LiteralPath (Join-Path $source 'antes\segredo.properties') | Should -Be 'clientId=x'
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusDbCheck -Times 2 -Exactly
    }

    It 'o que a conferência cria na origem (o -wal de um banco em WAL) vai junto com o original' {
        Mock -ModuleName DomusDeploy Invoke-DomusDbCheck {
            Set-Content -LiteralPath ([IO.Path]::ChangeExtension($File, '.db-wal')) -Value ''
            @('integrity=ok', 'transactions=42')
        }

        Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir | Out-Null

        Test-Path -LiteralPath (Join-Path $source 'exemplo.db-wal') | Should -BeFalse
        Test-Path -LiteralPath (Join-Path $source 'antes\exemplo.db-wal') | Should -BeTrue
        @(Get-ChildItem -LiteralPath $source -File).Count | Should -Be 0
    }

    It 'destino que já tem banco: não copia nada nem mexe no original' {
        Set-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') -Value 'banco instalado'

        $result = Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir

        $result.Copied | Should -BeFalse
        $result.Reason | Should -Match 'já tem'
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be 'banco instalado'
        Test-Path -LiteralPath (Join-Path $source 'exemplo.db') | Should -BeTrue
        Test-Path -LiteralPath (Join-Path $layout.Data 'segredo.properties') | Should -BeFalse
    }

    It 'sem banco na origem: instalação vazia, nada a mover' {
        Remove-Item -LiteralPath (Join-Path $source 'exemplo.db')

        $result = Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir

        $result.Copied | Should -BeFalse
        Test-Path -LiteralPath (Join-Path $source 'segredo.properties') | Should -BeTrue
    }

    It 'a cópia não confere: apaga a cópia, não move o original e falha' {
        $state = @{ checks = 0 }
        Mock -ModuleName DomusDeploy Invoke-DomusDbCheck {
            $state.checks++
            if ($state.checks -eq 1) { @('integrity=ok', 'transactions=42') } else { @('integrity=ok', 'transactions=41') }
        }

        Mock -ModuleName DomusDeploy Invoke-DomusDbCheck {
            # a conferência de um banco em WAL cria o -wal ao lado de cada arquivo conferido
            Set-Content -LiteralPath ([IO.Path]::ChangeExtension($File, '.db-wal')) -Value ''
            $state.checks++
            if ($state.checks -eq 1) { @('integrity=ok', 'transactions=42') } else { @('integrity=ok', 'transactions=41') }
        }

        { Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir } |
            Should -Throw '*não confere*'
        @(Get-ChildItem -LiteralPath $layout.Data -File).Count | Should -Be 0
        Test-Path -LiteralPath (Join-Path $source 'exemplo.db') | Should -BeTrue
        Test-Path -LiteralPath (Join-Path $source 'antes') | Should -BeFalse
    }

    It 'a pasta escolhida no instalador vale no lugar da do perfil' {
        $chosen = Join-Path $TestDrive ("escolhida-" + [guid]::NewGuid().ToString('N').Substring(0, 6))
        New-Item -ItemType Directory -Force -Path $chosen | Out-Null
        Set-Content -LiteralPath (Join-Path $chosen 'exemplo.db') -Value 'banco escolhido'

        $result = Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir -SourceDir $chosen

        $result.Copied | Should -BeTrue
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be 'banco escolhido'
        Test-Path -LiteralPath (Join-Path $source 'exemplo.db') | Should -BeTrue
    }

    It 'a pasta escolhida sem o banco é um erro, não uma instalação vazia' {
        $chosen = Join-Path $TestDrive ("vazia-" + [guid]::NewGuid().ToString('N').Substring(0, 6))
        New-Item -ItemType Directory -Force -Path $chosen | Out-Null

        { Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir -SourceDir $chosen } |
            Should -Throw '*exemplo.db*'
        @(Get-ChildItem -LiteralPath $layout.Data -File).Count | Should -Be 0
    }

    It 'diz de onde viriam os dados e quanto ocupam (a tela do instalador)' {
        $found = Get-DomusFirstInstallSource -Manifest $manifest -UserProfile $profileDir
        $found.Path | Should -Be $source
        $found.Found | Should -BeTrue
        $found.SizeMB | Should -BeGreaterOrEqual 0
        (Get-DomusFirstInstallSource -Manifest $manifest -UserProfile (Join-Path $TestDrive 'ninguem')).Found | Should -BeFalse
    }

    It 'nunca sobrescreve o que já foi guardado antes' {
        New-Item -ItemType Directory -Force -Path (Join-Path $source 'antes') | Out-Null
        Set-Content -LiteralPath (Join-Path $source 'antes\exemplo.db') -Value 'guardado antes'

        Copy-DomusFirstInstallData -Layout $layout -Manifest $manifest -Version '1.0.0' -UserProfile $profileDir | Out-Null

        Get-Content -LiteralPath (Join-Path $source 'antes\exemplo.db') | Should -Be 'guardado antes'
        $moved = @(Get-ChildItem -LiteralPath $source -Directory -Filter 'antes-*')
        $moved.Count | Should -Be 1
        Get-Content -LiteralPath (Join-Path $moved[0].FullName 'exemplo.db') | Should -Be 'banco real'
    }
}

Describe 'Update-DomusVersion' {
    BeforeEach {
        $manifest = New-TestManifest
        $layout = New-TestLayout
        New-Item -ItemType Directory -Force -Path $layout.Versions, $layout.Setup, $layout.Data, $layout.Downloads | Out-Null
        Copy-Item -LiteralPath (New-TestPackage '1.0.0') -Destination (Join-Path $layout.Versions 'v1.0.0') -Recurse
        Set-DomusInstallInfo -Layout $layout -Values @{ versao = '1.0.0'; anterior = $null; conta = 'virtual' }
        Write-DomusServiceXml -Manifest $manifest -Layout $layout -Version '1.0.0' -Account virtual
        Set-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') -Value 'banco da 1.0.0'
        Set-Content -LiteralPath (Join-Path $layout.Downloads 'instalador.exe') -Value 'baixado'

        # o "serviço": cada subida grava no banco qual versão subiu, como uma migração
        Mock -ModuleName DomusDeploy Stop-DomusService { }
        Mock -ModuleName DomusDeploy Start-DomusService {
            $running = Get-DomusServiceXmlVersion -Layout $layout
            Add-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') -Value "subiu $running"
        }
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }
        Mock -ModuleName DomusDeploy Grant-DomusStartStop { }
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = $null; ByInstaller = $false } }
        function Get-RunningVersion { Get-DomusServiceXmlVersion -Layout $layout }
    }

    It 'mantém o endereço do tailnet no XML e dá aos usuários o direito de iniciar e parar' {
        $manifest = New-TestManifest @{ argumentosApp = @('--server.port={porta}', '--acesso={tailnet}') }
        Set-DomusInstallInfo -Layout $layout -Values @{ tailnet = 'https://pc.tailnet.ts.net:7330'; serveByInstaller = $true }
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = $Current.tailnet; ByInstaller = $Current.serveByInstaller } }

        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null

        ([xml](Get-Content -LiteralPath (Get-DomusServiceXmlPath $layout) -Raw)).service.arguments |
            Should -Match '--acesso=https://pc.tailnet.ts.net:7330$'
        Should -Invoke -ModuleName DomusDeploy Grant-DomusStartStop -Times 1 -Exactly
        (Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json).tailnet | Should -Be 'https://pc.tailnet.ts.net:7330'
    }

    It 'liga o celular numa instalação que ainda não tinha (a da I1)' {
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = 'https://pc.tailnet.ts.net:7330'; ByInstaller = $true } }

        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null

        $info = Get-DomusInstallInfo -Layout $layout
        $info.tailnet | Should -Be 'https://pc.tailnet.ts.net:7330'
        $info.serveByInstaller | Should -BeTrue
    }

    It 'se não dá para conceder o direito de iniciar e parar, nada muda: nem o serve, nem o install.json, nem o serviço' {
        Mock -ModuleName DomusDeploy Grant-DomusStartStop { throw 'sc sdset: acesso negado' }

        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') } | Should -Throw '*acesso negado*'

        Should -Invoke -ModuleName DomusDeploy Connect-DomusTailscale -Times 0 -Exactly
        Should -Invoke -ModuleName DomusDeploy Stop-DomusService -Times 0 -Exactly
        Get-DomusField (Get-DomusInstallInfo -Layout $layout) 'tailnet' | Should -BeNullOrEmpty
    }

    It 'a volta depois de ligar o celular registra a versão anterior com o endereço novo' {
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = 'https://pc.tailnet.ts.net:7330'; ByInstaller = $true } }

        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') -SimulateFailure } | Should -Throw

        $app = Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json
        $app.versao | Should -Be '1.0.0'
        $app.tailnet | Should -Be 'https://pc.tailnet.ts.net:7330'
    }

    It 'a atualização sem o Tailscale (-SkipTailscale) não mexe nele' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') -SkipTailscale | Out-Null

        Should -Invoke -ModuleName DomusDeploy Connect-DomusTailscale -ParameterFilter { $Skip } -Times 1 -Exactly
    }

    It 'três atualizações seguidas: 2 versões, downloads vazia, 3 backups' {
        foreach ($version in '1.0.1', '1.0.2', '1.0.3') {
            Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage $version) | Out-Null
        }

        @(Get-ChildItem -LiteralPath $layout.Versions -Directory | ForEach-Object Name | Sort-Object) | Should -Be @('v1.0.2', 'v1.0.3')
        @(Get-ChildItem -LiteralPath $layout.Downloads -Force).Count | Should -Be 0
        @(Get-ChildItem -LiteralPath (Join-Path $layout.Data 'backups\antes-de-atualizar') -Directory).Count | Should -Be 3
        Get-RunningVersion | Should -Be '1.0.3'
        $info = Get-DomusInstallInfo -Layout $layout
        $info.versao | Should -Be '1.0.3'
        $info.anterior | Should -Be '1.0.2'
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') |
            Should -Be @('banco da 1.0.0', 'subiu 1.0.1', 'subiu 1.0.2', 'subiu 1.0.3')
    }

    It 'o backup é do banco de antes, com o serviço parado' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null

        $backup = @(Get-ChildItem -LiteralPath (Join-Path $layout.Data 'backups\antes-de-atualizar') -Directory)[0]
        $backup.Name | Should -Match 'v1\.0\.0$'
        Get-Content -LiteralPath (Join-Path $backup.FullName 'exemplo.db') | Should -Be 'banco da 1.0.0'
        Should -Invoke -ModuleName DomusDeploy Stop-DomusService -Times 1
    }

    It 'na falha simulada volta sozinho: banco restaurado, XML na anterior, versão nova removida' {
        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') -SimulateFailure } |
            Should -Throw '*voltou para a 1.0.0*'

        Get-RunningVersion | Should -Be '1.0.0'
        # o que a 1.0.1 gravou some: o banco é o de antes, e só a 1.0.0 subiu sobre ele
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be @('banco da 1.0.0', 'subiu 1.0.0')
        Test-Path -LiteralPath (Join-Path $layout.Versions 'v1.0.1') | Should -BeFalse
        (Get-DomusInstallInfo -Layout $layout).versao | Should -Be '1.0.0'
        @(Get-ChildItem -LiteralPath $layout.Downloads -Force).Count | Should -Be 0
    }

    It 'o health que não responde com a versão nova também volta' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { param($Port, $Path, $ExpectedVersion) $ExpectedVersion -eq '1.0.0' }

        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') } | Should -Throw '*1.0.1*'

        Get-RunningVersion | Should -Be '1.0.0'
    }

    It 'uma exceção no meio (o serviço não sobe) também volta: banco, XML e versão nova removida' {
        Mock -ModuleName DomusDeploy Start-DomusService {
            $running = Get-DomusServiceXmlVersion -Layout $layout
            if ($running -eq '1.0.1') { throw 'O serviço não pôde ser iniciado' }
            Add-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') -Value "subiu $running"
        }

        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') } |
            Should -Throw '*voltou para a 1.0.0*'

        Get-RunningVersion | Should -Be '1.0.0'
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be @('banco da 1.0.0', 'subiu 1.0.0')
        Test-Path -LiteralPath (Join-Path $layout.Versions 'v1.0.1') | Should -BeFalse
        (Get-DomusInstallInfo -Layout $layout).versao | Should -Be '1.0.0'
    }

    It 'uma falha ao copiar a versão nova não para o serviço nem mexe no banco' {
        Mock -ModuleName DomusDeploy Install-DomusVersion { throw 'disco cheio' }

        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') } | Should -Throw '*disco cheio*'

        Should -Invoke -ModuleName DomusDeploy Stop-DomusService -Times 0 -Exactly
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be 'banco da 1.0.0'
    }

    It 'depois de voltar, dá para tentar de novo a mesma versão' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null
        Invoke-DomusRollback -Layout $layout -Manifest $manifest | Out-Null

        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null

        Get-RunningVersion | Should -Be '1.0.1'
    }

    It 'atualizar depois de voltar guarda a versão de onde veio, não a mais nova abaixo' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null
        Invoke-DomusRollback -Layout $layout -Manifest $manifest | Out-Null

        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.2') | Out-Null

        @(Get-ChildItem -LiteralPath $layout.Versions -Directory | ForEach-Object Name | Sort-Object) | Should -Be @('v1.0.0', 'v1.0.2')
        Invoke-DomusRollback -Layout $layout -Manifest $manifest | Out-Null
        Get-RunningVersion | Should -Be '1.0.0'
    }

    It 'voltar versão guarda antes o banco de agora (o que foi feito na versão nova)' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null
        Add-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') -Value 'feito na 1.0.1'

        Invoke-DomusRollback -Layout $layout -Manifest $manifest | Out-Null

        $saved = @(Get-ChildItem -LiteralPath (Join-Path $layout.Data 'backups\antes-de-voltar') -Directory)
        $saved.Count | Should -Be 1
        $saved[0].Name | Should -Match 'v1\.0\.1$'
        Get-Content -LiteralPath (Join-Path $saved[0].FullName 'exemplo.db') | Should -Contain 'feito na 1.0.1'
    }

    It 'recusa a versão que já está no ar' {
        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') } | Should -Throw '*já está*'
    }

    It 'recusa uma versão mais velha que a no ar (uma migração da no ar pode ter mudado o banco)' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.2') | Out-Null

        { Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') } | Should -Throw '*mais velha*'
        Get-RunningVersion | Should -Be '1.0.2'
    }

    It 'voltar versão: a anterior com o banco de antes da atualização' {
        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null

        Invoke-DomusRollback -Layout $layout -Manifest $manifest | Out-Null

        Get-RunningVersion | Should -Be '1.0.0'
        Get-Content -LiteralPath (Join-Path $layout.Data 'exemplo.db') | Should -Be @('banco da 1.0.0', 'subiu 1.0.0')
        (Get-DomusInstallInfo -Layout $layout).versao | Should -Be '1.0.0'
    }
}

Describe 'Install-DomusApp' {
    BeforeEach {
        $manifest = New-TestManifest
        $layout = New-TestLayout
        Mock -ModuleName DomusDeploy Test-DomusService { $false }
        Mock -ModuleName DomusDeploy Test-DomusPort { }
        Mock -ModuleName DomusDeploy Initialize-DomusFolders {
            foreach ($path in $Layout.Root, $Layout.Versions, $Layout.Setup, $Layout.Data, $Layout.Logs) {
                New-Item -ItemType Directory -Force -Path $path | Out-Null
            }
        }
        Mock -ModuleName DomusDeploy Copy-DomusFirstInstallData { [pscustomobject]@{ Copied = $true; Reason = $null } }
        Mock -ModuleName DomusDeploy Install-DomusService { }
        Mock -ModuleName DomusDeploy Start-DomusService { }
        Mock -ModuleName DomusDeploy Uninstall-DomusService { }
        Mock -ModuleName DomusDeploy Register-DomusApp { }
        Mock -ModuleName DomusDeploy Grant-DomusStartStop { }
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = $null; ByInstaller = $false } }
        Mock -ModuleName DomusDeploy Disable-DomusTailscaleServe { }
    }

    It 'instala, sobe e registra' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }

        $result = Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive

        $result.Version | Should -Be '1.0.0'
        (Get-DomusInstallInfo -Layout $layout).versao | Should -Be '1.0.0'
        Should -Invoke -ModuleName DomusDeploy Register-DomusApp -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Grant-DomusStartStop -Times 1 -Exactly
    }

    It 'com o Tailscale pronto, publica antes de subir e grava o endereço no serviço, no install.json e no registro' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = 'https://pc.tailnet.ts.net:7330'; ByInstaller = $true } }

        $result = Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive

        $result.TailnetUrl | Should -Be 'https://pc.tailnet.ts.net:7330'
        Should -Invoke -ModuleName DomusDeploy Install-DomusService -ParameterFilter { $TailnetUrl -eq 'https://pc.tailnet.ts.net:7330' } -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Register-DomusApp -ParameterFilter { $TailnetUrl -eq 'https://pc.tailnet.ts.net:7330' } -Times 1 -Exactly
        $info = Get-DomusInstallInfo -Layout $layout
        $info.tailnet | Should -Be 'https://pc.tailnet.ts.net:7330'
        $info.serveByInstaller | Should -BeTrue
    }

    It '-SkipTailscale e -SkipData: sem celular e sem trazer dados' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }

        Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive `
            -SkipTailscale -SkipData | Out-Null

        Should -Invoke -ModuleName DomusDeploy Connect-DomusTailscale -ParameterFilter { $Skip } -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Copy-DomusFirstInstallData -Times 0 -Exactly
    }

    It 'a pasta de dados escolhida vai para a cópia' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }

        Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive `
            -SourceDir 'D:\backup\.exemplo' | Out-Null

        Should -Invoke -ModuleName DomusDeploy Copy-DomusFirstInstallData -ParameterFilter { $SourceDir -eq 'D:\backup\.exemplo' } -Times 1 -Exactly
    }

    It 'se não sobe, desliga o serve que acabou de ligar' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $false }
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = 'https://pc.tailnet.ts.net:7330'; ByInstaller = $true } }

        { Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive } |
            Should -Throw '*não respondeu*'

        Should -Invoke -ModuleName DomusDeploy Disable-DomusTailscaleServe -ParameterFilter { $Info.serveByInstaller } -Times 1 -Exactly
    }

    It 'se não responde depois de instalar, desfaz o serviço e o install.json, para dar para tentar de novo' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $false }

        { Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive } |
            Should -Throw '*não respondeu*'

        Should -Invoke -ModuleName DomusDeploy Uninstall-DomusService -Times 1 -Exactly
        Test-Path -LiteralPath $layout.InstallInfo | Should -BeFalse
        Should -Invoke -ModuleName DomusDeploy Register-DomusApp -Times 0 -Exactly
    }
}

Describe 'Get-DomusVersionFromPackage' {
    It 'tira a versão do nome da pasta do pacote' {
        Get-DomusVersionFromPackage -Manifest (New-TestManifest) -PackageDir 'C:\x\exemplo-v1.3.0' | Should -Be '1.3.0'
        { Get-DomusVersionFromPackage -Manifest (New-TestManifest) -PackageDir 'C:\x\outro-v1.3.0' } | Should -Throw
    }
}

Describe 'Logs do instalador' {
    It 'guarda os 10 mais recentes' {
        $dir = Join-Path $TestDrive 'logs-instalador'
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
        foreach ($i in 1..13) {
            $file = Join-Path $dir ("instalador-{0:D2}.log" -f $i)
            Set-Content -LiteralPath $file -Value $i
            (Get-Item -LiteralPath $file).LastWriteTime = (Get-Date).AddMinutes($i)
        }
        Set-Content -LiteralPath (Join-Path $dir 'app.log') -Value 'não é do instalador'

        Remove-DomusOldInstallerLogs -Dir $dir -Keep 10

        @(Get-ChildItem -LiteralPath $dir -Filter 'instalador-*.log').Count | Should -Be 10
        Test-Path -LiteralPath (Join-Path $dir 'instalador-01.log') | Should -BeFalse
        Test-Path -LiteralPath (Join-Path $dir 'app.log') | Should -BeTrue
    }
}

Describe 'Uninstall-DomusApp' {
    BeforeEach {
        $layout = New-TestLayout
        New-Item -ItemType Directory -Force -Path $layout.Setup, $layout.Data | Out-Null
        Set-DomusInstallInfo -Layout $layout -Values @{ versao = '1.0.0'; serveByInstaller = $true; tailnet = 'https://pc.tailnet.ts.net:7330' }
        Mock -ModuleName DomusDeploy Uninstall-DomusService { }
        Mock -ModuleName DomusDeploy Disable-DomusTailscaleServe { }
    }

    It 'desliga o serve com o que o install.json diz, depois de remover o serviço' {
        Uninstall-DomusApp -Layout $layout

        Should -Invoke -ModuleName DomusDeploy Disable-DomusTailscaleServe -ParameterFilter { $Port -eq 7330 -and $Info.serveByInstaller } -Times 1 -Exactly
        Test-Path -LiteralPath $layout.Root | Should -BeFalse
        Test-Path -LiteralPath $layout.Data | Should -BeTrue
    }

    It '-KeepRoot deixa a raiz para o desinstalador do instalador apagar' {
        Uninstall-DomusApp -Layout $layout -KeepRoot

        Test-Path -LiteralPath $layout.Root | Should -BeTrue
    }

    It '-RemoveData apaga os dados que o install.json aponta' {
        Uninstall-DomusApp -Layout $layout -RemoveData

        Test-Path -LiteralPath $layout.DataRoot | Should -BeFalse
    }

    It 'sem o install.json, -RemoveData não apaga nada (os dados podem ser de outra instalação)' {
        Remove-Item -LiteralPath $layout.InstallInfo
        Uninstall-DomusApp -Layout $layout -RemoveData -KeepRoot -WarningAction SilentlyContinue

        Test-Path -LiteralPath $layout.Data | Should -BeTrue
    }
}

Describe 'Limpeza do que o instalador deixa fora da pasta do programa' {
    BeforeEach {
        $layout = New-TestLayout
        $outraRaiz = Join-Path $TestDrive 'outra\Programa'
        $base = "HKCU:\Software\DomusTestes\$([guid]::NewGuid().ToString('N'))"
        $runKey = "$base\Run"
        $uninstallKey = "$base\Uninstall"
        New-Item -Path $runKey, $uninstallKey -Force | Out-Null
        $programs = Join-Path $TestDrive 'Programas'
        New-Item -ItemType Directory -Force -Path $programs | Out-Null
    }

    AfterEach {
        Remove-Item -Path "HKCU:\Software\DomusTestes" -Recurse -Force -ErrorAction SilentlyContinue
    }

    BeforeAll {
        function New-TestShortcut([string]$Path, [string]$Target, [string]$Arguments) {
            $link = (New-Object -ComObject WScript.Shell).CreateShortcut($Path)
            $link.TargetPath = $Target
            $link.Arguments = $Arguments
            $link.Save()
        }
    }

    It 'tira do login só a bandeja desta instalação' {
        Set-ItemProperty -Path $runKey -Name 'Exemplo' -Value "`"$($layout.TrayExe)`" --registro x"
        Set-ItemProperty -Path $runKey -Name 'Exemplo (ensaio)' -Value "`"$outraRaiz\Exemplo.exe`" --registro y"

        Remove-DomusShellEntries -Layout $layout -RunKey $runKey -UninstallKeys @($uninstallKey) -ProgramsDir $programs

        $left = (Get-Item -Path $runKey).Property
        $left | Should -Not -Contain 'Exemplo'
        $left | Should -Contain 'Exemplo (ensaio)'
    }

    It 'tira de "Adicionar ou remover programas" só a entrada desta instalação' {
        New-Item -Path "$uninstallKey\{GUID}_is1" -Force | Out-Null
        Set-ItemProperty -Path "$uninstallKey\{GUID}_is1" -Name 'UninstallString' -Value "`"$($layout.Root)\unins000.exe`""
        New-Item -Path "$uninstallKey\{GUID}-ensaio_is1" -Force | Out-Null
        Set-ItemProperty -Path "$uninstallKey\{GUID}-ensaio_is1" -Name 'UninstallString' -Value "`"$outraRaiz\unins000.exe`""
        New-Item -Path "$uninstallKey\OutroPrograma" -Force | Out-Null

        Remove-DomusShellEntries -Layout $layout -RunKey $runKey -UninstallKeys @($uninstallKey) -ProgramsDir $programs

        Test-Path "$uninstallKey\{GUID}_is1" | Should -BeFalse
        Test-Path "$uninstallKey\{GUID}-ensaio_is1" | Should -BeTrue
        Test-Path "$uninstallKey\OutroPrograma" | Should -BeTrue
    }

    It 'tira do Menu Iniciar os atalhos que levam a esta instalação, e só eles' {
        New-TestShortcut (Join-Path $programs 'Exemplo.lnk') $layout.TrayExe '--registro "x" --open'
        New-TestShortcut (Join-Path $programs 'Exemplo · Demo.lnk') 'C:\Windows\System32\WindowsPowerShell\v1.0\powershell.exe' "-NoProfile -File `"$($layout.Setup)\demo.ps1`""
        New-TestShortcut (Join-Path $programs 'Exemplo (ensaio).lnk') "$outraRaiz\Exemplo.exe" '--registro "y" --open'
        New-TestShortcut (Join-Path $programs 'Bloco de Notas.lnk') 'C:\Windows\notepad.exe' ''

        Remove-DomusShellEntries -Layout $layout -RunKey $runKey -UninstallKeys @($uninstallKey) -ProgramsDir $programs

        (Get-ChildItem $programs -Filter *.lnk).Name | Should -Be @('Bloco de Notas.lnk', 'Exemplo (ensaio).lnk')
    }

    It 'entende a linha de comando com o caminho sem aspas e com espaços' {
        $runValue = 'C:\Program Files\Domus\Exemplo\Exemplo.exe --registro "x"'
        InModuleScope DomusDeploy -Parameters @{ Value = $runValue } {
            Get-DomusCommandPath $Value | Should -Be 'C:\Program Files\Domus\Exemplo\Exemplo.exe'
            Get-DomusCommandPath '"C:\Program Files\X\unins000.exe"' | Should -Be 'C:\Program Files\X\unins000.exe'
            Get-DomusCommandPath 'notepad.exe arquivo.txt' | Should -Be 'notepad.exe'
        }
    }

    It 'sem nada para limpar, não falha' {
        { Remove-DomusShellEntries -Layout $layout -RunKey "$base\SemRun" -UninstallKeys @("$base\SemUninstall") -ProgramsDir (Join-Path $TestDrive 'nao-existe') } |
            Should -Not -Throw
    }

    It 'Stop-DomusTray encerra só o processo que roda da pasta desta instalação' {
        $trayExe = $layout.TrayExe.Replace("'", "''")
        $processes = "@([pscustomobject]@{ Id = 11; Path = '$trayExe' }, [pscustomobject]@{ Id = 12; Path = 'C:\Outra\Programa\Exemplo.exe' })"
        Mock -ModuleName DomusDeploy Get-Process -MockWith ([scriptblock]::Create($processes))
        Mock -ModuleName DomusDeploy Stop-Process { }
        Mock -ModuleName DomusDeploy Wait-Process { }

        Stop-DomusTray -Layout $layout

        Should -Invoke -ModuleName DomusDeploy Wait-Process -Times 1 -Exactly -ParameterFilter { $Id -eq 11 }
        Should -Invoke -ModuleName DomusDeploy Stop-Process -Times 1 -Exactly -ParameterFilter { $Id -eq 11 }
    }
}

Describe 'Uninstall-DomusApp limpa o que o Inno deixa' {
    BeforeEach {
        $layout = New-TestLayout
        New-Item -ItemType Directory -Force -Path $layout.Setup, $layout.Data | Out-Null
        Set-DomusInstallInfo -Layout $layout -Values @{ versao = '1.0.0' }
        Mock -ModuleName DomusDeploy Uninstall-DomusService { }
        Mock -ModuleName DomusDeploy Disable-DomusTailscaleServe { }
        Mock -ModuleName DomusDeploy Stop-DomusTray { }
        Mock -ModuleName DomusDeploy Remove-DomusShellEntries { }
    }

    It 'encerra a bandeja e limpa atalhos, login e "Adicionar ou remover programas" antes de apagar a pasta' {
        Uninstall-DomusApp -Layout $layout

        Should -Invoke -ModuleName DomusDeploy Stop-DomusTray -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Remove-DomusShellEntries -Times 1 -Exactly
        Test-Path -LiteralPath $layout.Root | Should -BeFalse
    }

    It '-KeepRoot (o desinstalador do Inno cuida dos próprios itens) não mexe nisso' {
        Uninstall-DomusApp -Layout $layout -KeepRoot

        Should -Invoke -ModuleName DomusDeploy Stop-DomusTray -Times 0 -Exactly
        Should -Invoke -ModuleName DomusDeploy Remove-DomusShellEntries -Times 0 -Exactly
    }
}

Describe 'Uninstall-DomusService' {
    BeforeEach {
        $layout = New-TestLayout
        Mock -ModuleName DomusDeploy Test-DomusService { $true }
        Mock -ModuleName DomusDeploy Stop-DomusService { }
        Mock -ModuleName DomusDeploy Invoke-DomusNative { }
    }

    It 'remove o serviço desta instalação' {
        $exe = Join-Path $layout.Setup 'exemplo.exe'
        Mock -ModuleName DomusDeploy Get-DomusServiceBinary { "`"$exe`"" }

        Uninstall-DomusService -Layout $layout

        Should -Invoke -ModuleName DomusDeploy Stop-DomusService -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 1 -Exactly
    }

    It 'não toca no serviço de mesmo nome de outra instalação' {
        Mock -ModuleName DomusDeploy Get-DomusServiceBinary { '"C:\Program Files\Domus\Exemplo\setup\exemplo.exe"' }

        Uninstall-DomusService -Layout $layout

        Should -Invoke -ModuleName DomusDeploy Stop-DomusService -Times 0 -Exactly
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }

    It 'compara o caminho do serviço sem aspas e sem diferenciar maiúsculas' {
        Test-DomusServiceBinary -ImagePath '"C:\Program Files\Domus\X\setup\x.exe"' -Expected 'c:\program files\domus\x\setup\X.EXE' | Should -BeTrue
        Test-DomusServiceBinary -ImagePath 'C:\Program Files\Domus\X\setup\x.exe' -Expected 'C:\Program Files\Domus\X\setup\x.exe' | Should -BeTrue
        Test-DomusServiceBinary -ImagePath '"C:\Outra\setup\x.exe"' -Expected 'C:\Program Files\Domus\X\setup\x.exe' | Should -BeFalse
        Test-DomusServiceBinary -ImagePath '' -Expected 'C:\Program Files\Domus\X\setup\x.exe' | Should -BeFalse
    }
}

Describe 'Tailscale' {
    It 'lê o estado do tailscale status --json' {
        $ready = ConvertFrom-DomusTailscaleStatus -Json (Get-Fixture 'status-ready.json')
        $ready.State | Should -Be 'ready'
        $ready.Host | Should -Be 'pc.tailnet.ts.net'
        (ConvertFrom-DomusTailscaleStatus -Json (Get-Fixture 'status-nohttps.json')).State | Should -Be 'nohttps'
        $login = ConvertFrom-DomusTailscaleStatus -Json (Get-Fixture 'status-needslogin.json')
        $login.State | Should -Be 'needslogin'
        $login.AuthUrl | Should -Be 'https://login.tailscale.com/a/abc123'
        (ConvertFrom-DomusTailscaleStatus -Json (Get-Fixture 'status-stopped.json')).State | Should -Be 'stopped'
        (ConvertFrom-DomusTailscaleStatus -Json '{"BackendState":"Starting"}').State | Should -Be 'starting'
    }

    It 'sabe se o Tailscale fica conectado sem login (Unattended Mode, o ForceDaemon das preferências)' {
        Test-DomusTailscaleUnattended -PrefsJson (Get-Fixture 'prefs-unattended.json') | Should -BeTrue
        Test-DomusTailscaleUnattended -PrefsJson (Get-Fixture 'prefs-com-login.json') | Should -BeFalse
        Test-DomusTailscaleUnattended -PrefsJson 'não é json' | Should -BeFalse
        Test-DomusTailscaleUnattended -PrefsJson '' | Should -BeFalse
    }

    It 'sem o Tailscale instalado, oferece instalar' {
        Mock -ModuleName DomusDeploy Get-DomusTailscaleExe { $null }
        (Get-DomusTailscaleState).State | Should -Be 'missing'
    }

    It 'lê o que cada porta HTTPS publica no serve status --json' {
        ConvertFrom-DomusServeStatus -Json (Get-Fixture 'serve-outros-apps.json') -HttpsPort 7330 | Should -BeNullOrEmpty
        ConvertFrom-DomusServeStatus -Json (Get-Fixture 'serve-outros-apps.json') -HttpsPort 443 | Should -Be 'http://127.0.0.1:8001'
        ConvertFrom-DomusServeStatus -Json (Get-Fixture 'serve-app-na-7330.json') -HttpsPort 7330 | Should -Be 'http://127.0.0.1:7330'
        ConvertFrom-DomusServeStatus -Json (Get-Fixture 'serve-outro-na-7330.json') -HttpsPort 7330 | Should -Be 'http://127.0.0.1:9000'
        ConvertFrom-DomusServeStatus -Json (Get-Fixture 'serve-tcp-na-7330.json') -HttpsPort 7330 | Should -Be '(outro: TCP)'
        ConvertFrom-DomusServeStatus -Json 'No serve config' -HttpsPort 7330 | Should -Be '(desconhecido)'
        ConvertFrom-DomusServeStatus -Json '' -HttpsPort 7330 | Should -BeNullOrEmpty
    }

    It 'a porta no tailnet está livre, já é deste app ou é de outro' {
        Get-DomusServePortState -Target $null -Port 7330 | Should -Be 'free'
        Get-DomusServePortState -Target 'http://127.0.0.1:7330' -Port 7330 | Should -Be 'ours'
        Get-DomusServePortState -Target 'http://127.0.0.1:9000' -Port 7330 | Should -Be 'other'
        Get-DomusServePortState -Target '(desconhecido)' -Port 7330 | Should -Be 'other'
    }
}

Describe 'Connect-DomusTailscale' {
    BeforeEach {
        Mock -ModuleName DomusDeploy Get-DomusTailscaleExe { 'C:\tailscale.exe' }
        Mock -ModuleName DomusDeploy Get-DomusTailscaleState { ConvertFrom-DomusTailscaleStatus -Json (Get-Fixture 'status-ready.json') }
        Mock -ModuleName DomusDeploy Get-DomusServeJson { Get-Fixture 'serve-outros-apps.json' }
        Mock -ModuleName DomusDeploy Invoke-DomusNative { }
    }

    It 'pronto e a porta livre no tailnet: publica no mesmo número, sem tocar na 443' {
        $result = Connect-DomusTailscale -Port 7330

        $result.Url | Should -Be 'https://pc.tailnet.ts.net:7330'
        $result.ByInstaller | Should -BeTrue
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -ParameterFilter {
            ($Arguments -join ' ') -eq 'serve --bg --https=7330 http://127.0.0.1:7330'
        } -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -ParameterFilter { ($Arguments -join ' ') -match '443' } -Times 0 -Exactly
    }

    It 'já publicado para este app: não liga de novo e guarda quem ligou' {
        Mock -ModuleName DomusDeploy Get-DomusServeJson { Get-Fixture 'serve-app-na-7330.json' }

        $result = Connect-DomusTailscale -Port 7330 -Current ([pscustomobject]@{ tailnet = $null; serveByInstaller = $true })

        $result.Url | Should -Be 'https://pc.tailnet.ts.net:7330'
        $result.ByInstaller | Should -BeTrue
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
        (Connect-DomusTailscale -Port 7330).ByInstaller | Should -BeFalse
    }

    It 'a porta no tailnet é de outro app: não toca, avisa e fica sem endereço' {
        Mock -ModuleName DomusDeploy Get-DomusServeJson { Get-Fixture 'serve-outro-na-7330.json' }

        $result = Connect-DomusTailscale -Port 7330 3>$null

        $result.Url | Should -BeNullOrEmpty
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }

    It 'o Tailscale não está pronto: nada muda (a atualização silenciosa não perde o endereço)' {
        Mock -ModuleName DomusDeploy Get-DomusTailscaleState { ConvertFrom-DomusTailscaleStatus -Json (Get-Fixture 'status-nohttps.json') }
        $current = [pscustomobject]@{ tailnet = 'https://pc.tailnet.ts.net:7330'; serveByInstaller = $true }

        $result = Connect-DomusTailscale -Port 7330 -Current $current 3>$null

        $result.Url | Should -Be 'https://pc.tailnet.ts.net:7330'
        $result.ByInstaller | Should -BeTrue
        (Connect-DomusTailscale -Port 7330 3>$null).Url | Should -BeNullOrEmpty
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }

    It '-Skip: nem consulta o Tailscale' {
        $result = Connect-DomusTailscale -Port 7330 -Skip

        $result.Url | Should -BeNullOrEmpty
        Should -Invoke -ModuleName DomusDeploy Get-DomusTailscaleState -Times 0 -Exactly
    }

    It 'o serve falhou: avisa e segue sem endereço, sem derrubar a instalação' {
        Mock -ModuleName DomusDeploy Invoke-DomusNative { throw 'serve: acesso negado' }

        $result = Connect-DomusTailscale -Port 7330 3>$null

        $result.Url | Should -BeNullOrEmpty
        $result.ByInstaller | Should -BeFalse
    }
}

Describe 'Install-DomusTailscale' {
    BeforeEach {
        # a tela do Tailscale vem antes da instalação: o MSI vai para uma pasta temporária
        $downloads = Join-Path $TestDrive ("dl-" + [guid]::NewGuid().ToString('N').Substring(0, 6))
        Mock -ModuleName DomusDeploy Invoke-DomusDownload { Set-Content -LiteralPath $Dest -Value 'msi' }
        Mock -ModuleName DomusDeploy Start-Process { [pscustomobject]@{ ExitCode = 0 } }
    }

    It 'o MSI com o SHA256 errado não instala nada e é apagado' {
        { Install-DomusTailscale -DownloadDir $downloads } | Should -Throw '*SHA256*'

        Should -Invoke -ModuleName DomusDeploy Start-Process -Times 0 -Exactly
        @(Get-ChildItem -LiteralPath $downloads -Force).Count | Should -Be 0
    }

    It 'confere, instala em silêncio e apaga o MSI' {
        Mock -ModuleName DomusDeploy Assert-DomusSha256 { }

        Install-DomusTailscale -DownloadDir $downloads

        Should -Invoke -ModuleName DomusDeploy Start-Process -ParameterFilter { $FilePath -eq 'msiexec.exe' -and ($ArgumentList -contains '/qn') } -Times 1 -Exactly
        @(Get-ChildItem -LiteralPath $downloads -Force).Count | Should -Be 0
    }
}

Describe 'Disable-DomusTailscaleServe' {
    BeforeEach {
        Mock -ModuleName DomusDeploy Get-DomusTailscaleExe { 'C:\tailscale.exe' }
        Mock -ModuleName DomusDeploy Get-DomusServeJson { Get-Fixture 'serve-app-na-7330.json' }
        Mock -ModuleName DomusDeploy Get-DomusListeningPorts { @{} }
        Mock -ModuleName DomusDeploy Invoke-DomusNative { }
        $ours = [pscustomobject]@{ serveByInstaller = $true }
    }

    It 'desliga só a porta deste app, quando foi o instalador que ligou' {
        Disable-DomusTailscaleServe -Port 7330 -Info $ours

        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -ParameterFilter { ($Arguments -join ' ') -eq 'serve --https=7330 off' } -Times 1 -Exactly
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -ParameterFilter { ($Arguments -join ' ') -match '443' } -Times 0 -Exactly
    }

    It 'não desliga o que o instalador não ligou' {
        Disable-DomusTailscaleServe -Port 7330 -Info ([pscustomobject]@{ serveByInstaller = $false })
        Disable-DomusTailscaleServe -Port 7330 -Info $null
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }

    It 'não desliga se a porta no tailnet aponta para outro app' {
        Mock -ModuleName DomusDeploy Get-DomusServeJson { Get-Fixture 'serve-outro-na-7330.json' }
        Disable-DomusTailscaleServe -Port 7330 -Info $ours
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }

    It 'não desliga se alguém ainda escuta a porta local (outra instalação no mesmo endereço)' {
        Mock -ModuleName DomusDeploy Get-DomusListeningPorts { @{ 7330 = 1234 } }
        Disable-DomusTailscaleServe -Port 7330 -Info $ours
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }

    It 'sem o Tailscale, não faz nada' {
        Mock -ModuleName DomusDeploy Get-DomusTailscaleExe { $null }
        { Disable-DomusTailscaleServe -Port 7330 -Info $ours } | Should -Not -Throw
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -Times 0 -Exactly
    }
}

Describe 'Direito de iniciar e parar o serviço' {
    It 'a SDDL ganha só RP e WP para os usuários interativos, no DACL, e o SACL fica' {
        $sddl = Add-DomusStartStopAce $script:DefaultSddl

        $sddl | Should -Be ('D:(A;;CCLCSWRPWPDTLOCRRC;;;SY)(A;;CCDCLCSWRPWPDTLOCRSDRCWDWO;;;BA)(A;;CCLCSWLOCRRC;;;IU)' +
            '(A;;CCLCSWLOCRRC;;;SU)(A;;RPWP;;;IU)S:(AU;FA;CCDCLCSWRPWPDTLOCRSDRCWDWO;;;WD)')
    }

    It 'aplicar duas vezes dá o mesmo que uma' {
        $once = Add-DomusStartStopAce $script:DefaultSddl
        Add-DomusStartStopAce $once | Should -Be $once
    }

    It 'nunca dá DC (mudar a configuração)' {
        $before = ([regex]::Matches($script:DefaultSddl, 'DC')).Count
        $after = ([regex]::Matches((Add-DomusStartStopAce $script:DefaultSddl), 'DC')).Count
        $after | Should -Be $before
    }

    It 'sem SACL, a ACE vai no fim' {
        Add-DomusStartStopAce 'D:(A;;CCLCSWLOCRRC;;;IU)' | Should -Be 'D:(A;;CCLCSWLOCRRC;;;IU)(A;;RPWP;;;IU)'
    }

    It 'aplica pelo sc só quando muda' {
        $state = @{ sddl = $script:DefaultSddl }
        Mock -ModuleName DomusDeploy Invoke-DomusNative {
            if ($Arguments[0] -eq 'sdshow') { return @('', $state.sddl) }
            $state.sddl = $Arguments[2]
        }

        Grant-DomusStartStop -ServiceId 'exemplo'
        Grant-DomusStartStop -ServiceId 'exemplo'

        Should -Invoke -ModuleName DomusDeploy Invoke-DomusNative -ParameterFilter { $Arguments[0] -eq 'sdset' -and $Arguments[1] -eq 'exemplo' } -Times 1 -Exactly
        $state.sddl | Should -Match '\(A;;RPWP;;;IU\)S:'
    }
}

Describe 'New-DomusInnoDefines' {
    It 'tudo o que o .iss sabe do app vem do manifesto' {
        $manifest = New-TestManifest @{ descricao = 'App "de" exemplo' }
        $text = (New-DomusInnoDefines -Manifest $manifest -Version '1.2.3') -replace "`r", ''

        $text | Should -Match '(?m)^#define AppGuid "0B5E4C1A-7F2D-4E8B-9A31-6C2D8E4F1A70"$'
        $text | Should -Match '(?m)^#define AppName "Exemplo"$'
        $text | Should -Match '(?m)^#define AppVersion "1\.2\.3"$'
        $text | Should -Match '(?m)^#define AppService "exemplo"$'
        $text | Should -Match '(?m)^#define AppPort "7330"$'
        $text | Should -Match '(?m)^#define AppTestPort "7339"$'
        $text | Should -Match '(?m)^#define AppExe "Exemplo\.exe"$'
        $text | Should -Match '(?m)^#define AppId "exemplo"$'
        $text | Should -Match '(?m)^#define AppHealth "/api/health"$'
        $text | Should -Match '(?m)^#define AppDescription "App ""de"" exemplo"$'
        $text | Should -Match '(?m)^#define AppRepository ""$'
    }

    It 'o atalho extra do Menu Iniciar: vazio sem atalhosExtras, o nome e o script com eles' {
        (New-DomusInnoDefines -Manifest (New-TestManifest) -Version '1.2.3') -replace "`r", '' |
            Should -Match '(?m)^#define AppShortcutName ""$'

        $manifest = New-TestManifest @{ atalhosExtras = @([ordered]@{ nome = 'Demonstração'; script = 'demo.ps1' }) }
        $text = (New-DomusInnoDefines -Manifest $manifest -Version '1.2.3') -replace "`r", ''
        $text | Should -Match '(?m)^#define AppShortcutName "Exemplo · Demonstração"$'
        $text | Should -Match '(?m)^#define AppShortcutScript "demo\.ps1"$'
    }

    It 'o repositório das releases, quando o app atualiza pelo app' {
        $manifest = New-TestManifest @{ atualizacao = [ordered]@{ repositorio = 'dono/exemplo'; api = '/v'; tela = '/' } }
        (New-DomusInnoDefines -Manifest $manifest -Version '1.2.3') -replace "`r", '' |
            Should -Match '(?m)^#define AppRepository "dono/exemplo"$'
    }
}

Describe 'Get-DomusFolderSizeKb' {
    It 'soma os arquivos da pasta, em KB' {
        $dir = Join-Path $TestDrive 'tamanho'
        New-Item -ItemType Directory -Force -Path (Join-Path $dir 'sub') | Out-Null
        [IO.File]::WriteAllBytes((Join-Path $dir 'a.bin'), (New-Object byte[] 2048))
        [IO.File]::WriteAllBytes((Join-Path $dir 'sub\b.bin'), (New-Object byte[] 1024))
        Get-DomusFolderSizeKb $dir | Should -Be 3
        Get-DomusFolderSizeKb (Join-Path $TestDrive 'nada') | Should -Be 0
    }
}

Describe 'Atualização pelo app: manifesto, layout e registro' {
    BeforeAll {
        $script:Update = [ordered]@{ repositorio = 'dono/exemplo'; api = '/api/versao'; tela = '/?versao=1' }
    }

    It 'o manifesto do Cofre tem a atualização e os marcadores dela' {
        $manifest = Read-DomusManifest -Path $script:ManifestPath
        $layout = Get-DomusLayout -Manifest $manifest -Root (Join-Path $TestDrive 'Programa') -DataRoot (Join-Path $TestDrive 'Dados')
        $arguments = (Get-DomusJavaCommand -Manifest $manifest -Layout $layout -Version '1.0.0').AppArgs

        $arguments | Should -Contain "--cofre.update.state-dir=$($layout.Updates)"
        $arguments | Should -Contain "--cofre.update.task=$($layout.UpdateTaskFull)"
        $arguments | Should -Contain "--cofre.update.token-file=$($layout.TokenFile)"
        $arguments | Should -Contain "--cofre.update.repository=$($layout.Repository)"
        # o mesmo nome que o build dá ao instalador e que a tarefa procura na release
        $arguments | Should -Contain "--cofre.update.installer-prefix=$($manifest.nome)-Setup-"
    }

    It 'o manifesto do Cofre lê as credenciais da pasta de dados, ao lado do banco' {
        $manifest = Read-DomusManifest -Path $script:ManifestPath
        $layout = Get-DomusLayout -Manifest $manifest -Root (Join-Path $TestDrive 'Programa') -DataRoot (Join-Path $TestDrive 'Dados')
        $arguments = (Get-DomusJavaCommand -Manifest $manifest -Layout $layout -Version '1.0.0').AppArgs

        $arguments | Should -Contain "--cofre.data.db-path=$($layout.Data)\cofre.db"
        $arguments | Should -Contain "--cofre.pluggy.credentials-file=$($layout.Data)\pluggy.properties"
        $arguments | Should -Contain "--cofre.email.credentials-file=$($layout.Data)\email.properties"
    }

    It 'repositório, api e tela são conferidos' {
        { Assert-DomusManifest (New-TestManifest @{ atualizacao = @{ repositorio = 'sem-barra'; api = '/a'; tela = '/' } }) } |
            Should -Throw '*dono/repositorio*'
        { Assert-DomusManifest (New-TestManifest @{ atualizacao = @{ repositorio = 'a/b'; api = 'api'; tela = '/' } }) } |
            Should -Throw '*atualizacao.api*'
        { Assert-DomusManifest (New-TestManifest @{ atualizacao = $script:Update; pastasDoServico = @('dados', 'logs'); pastasPrivadas = @('dados') }) } |
            Should -Throw "*pasta 'atualizacao'*"
        { Assert-DomusManifest (New-TestManifest @{ atualizacao = $script:Update }) } | Should -Not -Throw
    }

    It 'as tarefas ficam numa pasta do app; um ensaio leva o serviço no nome' {
        $manifest = New-TestManifest @{ atualizacao = $script:Update }
        $real = Get-DomusLayout -Manifest $manifest -Root (Join-Path $TestDrive 'Programa')
        $trial = Get-DomusLayout -Manifest $manifest -Root (Join-Path $TestDrive 'Ensaio') -ServiceId 'exemplo-ensaio'

        $real.TaskPath | Should -Be '\Domus\Exemplo\'
        $real.UpdateTaskFull | Should -Be '\Domus\Exemplo\Atualizar'
        $real.TrayTask | Should -Be 'Bandeja'
        $trial.UpdateTaskFull | Should -Be '\Domus\Exemplo\Atualizar-exemplo-ensaio'
        $trial.TrayTask | Should -Be 'Bandeja-exemplo-ensaio'
        $real.Repository | Should -Be 'dono/exemplo'
        $real.TrayExe | Should -Be (Join-Path $real.Root 'Exemplo.exe')
    }

    It 'sem atualização no manifesto, sem tarefas' {
        $layout = New-TestLayout
        $layout.UpdateTask | Should -BeNullOrEmpty
        $layout.UpdateTaskFull | Should -Be ''
    }

    It 'o registro diz à bandeja onde perguntar e que tela abrir' {
        $manifest = New-TestManifest @{ atualizacao = $script:Update }
        $layout = New-TestLayout -Manifest $manifest
        Register-DomusApp -Layout $layout -Manifest $manifest -Version '1.0.0'

        $app = Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json
        $app.atualizacao.api | Should -Be 'http://127.0.0.1:7330/api/versao'
        $app.atualizacao.tela | Should -Be 'http://localhost:7330/?versao=1'
    }

    It 'sem atualização no manifesto, o registro não tem o campo preenchido' {
        $layout = New-TestLayout
        Register-DomusApp -Layout $layout -Manifest (New-TestManifest) -Version '1.0.0'
        (Get-Content -LiteralPath $layout.Registration -Raw | ConvertFrom-Json).atualizacao | Should -BeNullOrEmpty
    }
}

Describe 'Tarefas da atualização pelo app' {
    BeforeAll {
        $script:Sid = 'S-1-5-80-1-2-3-4-5'
        # o descritor de uma tarefa nova, como o Agendador devolve (só o DACL)
        $script:TaskSddl = 'D:(A;;FA;;;BA)(A;;FA;;;SY)'
    }

    It 'a ACE dá leitura e execução ao serviço, no DACL, antes do SACL' {
        Add-DomusTaskAce -Sddl $script:TaskSddl -Sid $script:Sid | Should -Be "D:(A;;FA;;;BA)(A;;FA;;;SY)(A;;GRGX;;;$($script:Sid))"
        Add-DomusTaskAce -Sddl 'D:(A;;FA;;;BA)S:(AU;FA;FA;;;WD)' -Sid $script:Sid |
            Should -Be "D:(A;;FA;;;BA)(A;;GRGX;;;$($script:Sid))S:(AU;FA;FA;;;WD)"
    }

    It 'aplicar de novo não duplica (nem quando o Agendador gravou a ACE em hexadecimal)' {
        $once = Add-DomusTaskAce -Sddl $script:TaskSddl -Sid $script:Sid
        Add-DomusTaskAce -Sddl $once -Sid $script:Sid | Should -Be $once
        $stored = "D:(A;;FA;;;BA)(A;;0x1200a9;;;$($script:Sid))"
        Add-DomusTaskAce -Sddl $stored -Sid $script:Sid | Should -Be $stored
    }

    It 'a tarefa roda o setup.ps1 da instalação no modo AppUpdate' {
        $layout = New-TestLayout -Manifest (New-TestManifest @{ atualizacao = $script:Update })
        Get-DomusAppUpdateArguments -Layout $layout |
            Should -Be ("-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$($layout.Setup)\setup.ps1`" " +
                "-Mode AppUpdate -Root `"$($layout.Root)`"")
    }

    Context 'registrar' {
        BeforeEach {
            $manifest = New-TestManifest @{ atualizacao = [ordered]@{ repositorio = 'dono/exemplo'; api = '/v'; tela = '/' } }
            $layout = New-TestLayout -Manifest $manifest
            Mock -ModuleName DomusDeploy Register-ScheduledTask { }
            Mock -ModuleName DomusDeploy Grant-DomusTaskRun { }
        }

        It 'Atualizar como SYSTEM (até 30 min) e Bandeja para os usuários; o serviço pode disparar a primeira' {
            Register-DomusTasks -Layout $layout -Manifest $manifest -Account virtual

            Should -Invoke -ModuleName DomusDeploy Register-ScheduledTask -ParameterFilter {
                $TaskPath -eq '\Domus\Exemplo\' -and $TaskName -eq 'Atualizar' -and $Principal.LogonType -eq 'ServiceAccount' -and $Principal.RunLevel -eq 'Highest' -and
                $Settings.ExecutionTimeLimit -eq 'PT30M' -and $Action.Arguments -match '-Mode AppUpdate'
            } -Times 1 -Exactly
            Should -Invoke -ModuleName DomusDeploy Register-ScheduledTask -ParameterFilter {
                $TaskName -eq 'Bandeja' -and $Principal.GroupId -and $Principal.RunLevel -eq 'Limited' -and $Action.Execute -eq $layout.TrayExe
            } -Times 1 -Exactly
            Should -Invoke -ModuleName DomusDeploy Grant-DomusTaskRun -ParameterFilter {
                $TaskName -eq 'Atualizar' -and $Sid -eq (Get-DomusServiceSid 'exemplo')
            } -Times 1 -Exactly
        }

        It 'com LocalSystem, sem ACE (o serviço já é SYSTEM)' {
            Register-DomusTasks -Layout $layout -Manifest $manifest -Account localsystem

            Should -Invoke -ModuleName DomusDeploy Grant-DomusTaskRun -Times 0 -Exactly
        }

        It 'sem atualização no manifesto, nada' {
            Register-DomusTasks -Layout (New-TestLayout) -Manifest (New-TestManifest) -Account virtual

            Should -Invoke -ModuleName DomusDeploy Register-ScheduledTask -Times 0 -Exactly
        }
    }

    Context 'remover' {
        BeforeEach {
            $manifest = New-TestManifest @{ atualizacao = [ordered]@{ repositorio = 'dono/exemplo'; api = '/v'; tela = '/' } }
            $layout = New-TestLayout -Manifest $manifest
            Mock -ModuleName DomusDeploy Unregister-ScheduledTask { }
            Mock -ModuleName DomusDeploy Get-DomusScheduler { throw 'sem Agendador no teste' }
        }

        It 'remove só as tarefas desta instalação' {
            $root = $layout.Root
            Mock -ModuleName DomusDeploy Get-ScheduledTask {
                $execute = if ($TaskName -eq 'Atualizar') { 'powershell.exe' } else { 'C:\Outra\Exemplo.exe' }
                [pscustomobject]@{ Actions = @([pscustomobject]@{ Execute = $execute; Arguments = "-File `"$root\setup\setup.ps1`"" }) }
            }
            Mock -ModuleName DomusDeploy Get-ScheduledTask -ParameterFilter { $TaskName -eq 'Bandeja' } {
                [pscustomobject]@{ Actions = @([pscustomobject]@{ Execute = 'C:\Outra\Exemplo.exe'; Arguments = '--registro x' }) }
            }

            Unregister-DomusTasks -Layout $layout

            Should -Invoke -ModuleName DomusDeploy Unregister-ScheduledTask -ParameterFilter { $TaskName -eq 'Atualizar' } -Times 1 -Exactly
            Should -Invoke -ModuleName DomusDeploy Unregister-ScheduledTask -ParameterFilter { $TaskName -eq 'Bandeja' } -Times 0 -Exactly
        }

        It 'o desinstalar remove as tarefas' {
            Mock -ModuleName DomusDeploy Uninstall-DomusService { }
            Mock -ModuleName DomusDeploy Disable-DomusTailscaleServe { }
            Mock -ModuleName DomusDeploy Unregister-DomusTasks { }

            Uninstall-DomusApp -Layout $layout -KeepRoot

            Should -Invoke -ModuleName DomusDeploy Unregister-DomusTasks -Times 1 -Exactly
        }
    }
}

Describe 'Invoke-DomusAppUpdate' {
    BeforeAll {
        function Get-TestSha([string]$Text) {
            $sha = [Security.Cryptography.SHA256]::Create()
            try { ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($Text)) | ForEach-Object { $_.ToString('x2') }) -join '' }
            finally { $sha.Dispose() }
        }
    }

    BeforeEach {
        $manifest = New-TestManifest @{ atualizacao = [ordered]@{ repositorio = 'dono/exemplo'; api = '/v'; tela = '/' } }
        $layout = New-TestLayout -Manifest $manifest
        New-Item -ItemType Directory -Force -Path $layout.Updates, $layout.Data, $layout.Downloads | Out-Null
        [IO.File]::WriteAllText($layout.UpdateRequest, '{"versao":"1.2.0","pedidoEm":"2026-10-15T12:00:00.123Z"}')
        [IO.File]::WriteAllText($layout.TokenFile, "githubToken=github_pat_teste`n")
        # sobra de uma atualização antiga
        Set-Content -LiteralPath (Join-Path $layout.Downloads 'Exemplo-Setup-v1.1.0.exe') -Value 'velho'

        $state = @{ exe = 'instalador 1.2.0'; sha = $null; code = 0; result = 'ok|1.2.0'; arguments = $null }
        $state.sha = Get-TestSha $state.exe
        Mock -ModuleName DomusDeploy Get-DomusReleaseInstaller {
            [pscustomobject]@{ Tag = 'v1.2.0'
                Exe = [pscustomobject]@{ name = 'Exemplo-Setup-v1.2.0.exe'; url = 'https://api/assets/1' }
                Sha = [pscustomobject]@{ name = 'Exemplo-Setup-v1.2.0.exe.sha256'; url = 'https://api/assets/2' }
            }
        }
        Mock -ModuleName DomusDeploy Save-DomusGitHubAsset {
            $text = if ($Url -like '*/2') { "$($state.sha)  Exemplo-Setup-v1.2.0.exe" } else { $state.exe }
            [IO.File]::WriteAllText($Dest, $text)
        }
        # o "instalador": grava o resultado no /RESULTFILE= e sai com o código
        Mock -ModuleName DomusDeploy Invoke-DomusInstaller {
            $state.arguments = $Arguments
            $state.downloadsDuring = @(Get-ChildItem -LiteralPath $layout.Downloads -Name)
            $file = ($Arguments | Where-Object { $_ -like '/RESULTFILE=*' }) -replace '^/RESULTFILE="?([^"]*)"?$', '$1'
            [IO.File]::WriteAllText($file, $state.result)
            return $state.code
        }
        Mock -ModuleName DomusDeploy Start-ScheduledTask { }
        function Get-Result { Get-Content -LiteralPath $layout.UpdateResult -Raw -Encoding UTF8 | ConvertFrom-Json }
    }

    It 'baixa a versão do pedido, confere, instala em silêncio, grava o resultado e apaga o download' {
        $result = Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest

        $result.Ok | Should -BeTrue
        Should -Invoke -ModuleName DomusDeploy Get-DomusReleaseInstaller -ParameterFilter {
            $Repository -eq 'dono/exemplo' -and $Version -eq '1.2.0' -and $Prefix -eq 'Exemplo-Setup-' -and $Token -eq 'github_pat_teste'
        } -Times 1 -Exactly
        $state.downloadsDuring | Should -Be @('Exemplo-Setup-v1.2.0.exe', 'Exemplo-Setup-v1.2.0.exe.sha256')
        $state.arguments | Should -Contain '/VERYSILENT'
        $state.arguments | Should -Contain '/NOTRAY'
        $state.arguments | Should -Contain "/SERVICEID=exemplo"
        $state.arguments | Should -Contain "/ROOT=`"$($layout.Root)`""
        $saved = Get-Result
        $saved.ok | Should -BeTrue
        $saved.versao | Should -Be '1.2.0'
        $saved.pedidoEm | Should -Be '2026-10-15T12:00:00.123Z'
        $saved.quando | Should -Match '^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z$'
        @(Get-ChildItem -LiteralPath $layout.Downloads -Force).Count | Should -Be 0
        Should -Invoke -ModuleName DomusDeploy Start-ScheduledTask -ParameterFilter { $TaskName -eq 'Bandeja' } -Times 1 -Exactly
    }

    It 'SHA256 errado: não roda nada, grava o erro e apaga o download' {
        $state.sha = 'a' * 64

        $result = Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest

        $result.Ok | Should -BeFalse
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusInstaller -Times 0 -Exactly
        (Get-Result).motivo | Should -Match 'SHA256 não confere'
        (Get-Result).pedidoEm | Should -Be '2026-10-15T12:00:00.123Z'
        @(Get-ChildItem -LiteralPath $layout.Downloads -Force).Count | Should -Be 0
    }

    It 'o instalador falhou (e voltou): o motivo dele vai para o app; o download sai' {
        $state.code = 1
        $state.result = 'erro|A versão 1.2.0 não subiu; voltou para a 1.1.0, com o banco de antes.'

        $result = Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest -SimulateFailure

        $result.Ok | Should -BeFalse
        $state.arguments | Should -Contain '/SIMULATEFAILURE'
        (Get-Result).ok | Should -BeFalse
        (Get-Result).motivo | Should -Be 'A versão 1.2.0 não subiu; voltou para a 1.1.0, com o banco de antes.'
        @(Get-ChildItem -LiteralPath $layout.Downloads -Force).Count | Should -Be 0
    }

    It 'o instalador saiu sem dizer nada: o código e o log' {
        $state.code = 5
        $state.result = ''

        Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest | Out-Null

        (Get-Result).motivo | Should -Match 'código 5.*update-v1\.2\.0\.log'
    }

    It 'sem pedido: não baixa nada' {
        Remove-Item -LiteralPath $layout.UpdateRequest

        $result = Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest

        $result.Ok | Should -BeFalse
        $result.Reason | Should -Match 'não pediu'
        Should -Invoke -ModuleName DomusDeploy Get-DomusReleaseInstaller -Times 0 -Exactly
        (Get-Result).ok | Should -BeFalse
    }

    It 'sem token: diz isso' {
        Remove-Item -LiteralPath $layout.TokenFile

        (Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest).Reason | Should -Match 'token'
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusInstaller -Times 0 -Exactly
    }

    It 'o token com BOM (Bloco de Notas) é lido' {
        [IO.File]::WriteAllText($layout.TokenFile, "githubToken=github_pat_teste`r`n", [Text.UTF8Encoding]::new($true))

        Read-DomusUpdateToken -Layout $layout | Should -Be 'github_pat_teste'
    }

    It '-InstallerPath (ensaio sem release): usa o local, conferido, e não o apaga' {
        $local = Join-Path $TestDrive 'Exemplo-Setup-v1.2.0.exe'
        [IO.File]::WriteAllText($local, 'local')
        [IO.File]::WriteAllText("$local.sha256", (Get-TestSha 'local'))

        (Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest -InstallerPath $local).Ok | Should -BeTrue

        Should -Invoke -ModuleName DomusDeploy Get-DomusReleaseInstaller -Times 0 -Exactly
        Test-Path -LiteralPath $local | Should -BeTrue
    }

    It 'o resultado do instalador fica em downloads (só administradores), não na pasta do serviço' {
        Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest | Out-Null

        ($state.arguments | Where-Object { $_ -like '/RESULTFILE=*' }) | Should -Be "/RESULTFILE=`"$($layout.Downloads)\instalador.txt`""
        Test-Path -LiteralPath (Join-Path $layout.Updates 'instalador.txt') | Should -BeFalse
    }

    It 'a pasta do serviço virou junção: não segue, não roda nada e não grava pelo link' {
        $target = Join-Path $TestDrive 'alvo-da-juncao'
        New-Item -ItemType Directory -Force -Path $target | Out-Null
        [IO.File]::WriteAllText((Join-Path $target 'pedido.json'), '{"versao":"1.2.0","pedidoEm":"2026-10-15T12:00:00Z"}')
        Remove-Item -LiteralPath $layout.Updates -Recurse -Force
        New-Item -ItemType Junction -Path $layout.Updates -Target $target | Out-Null

        $result = Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest -WarningAction SilentlyContinue

        $result.Ok | Should -BeFalse
        $result.Reason | Should -Match 'link ou uma junção'
        Should -Invoke -ModuleName DomusDeploy Invoke-DomusInstaller -Times 0 -Exactly
        Test-Path -LiteralPath (Join-Path $target 'resultado.json') | Should -BeFalse
        (Get-Item -LiteralPath $layout.Updates).Delete()
    }

    It 'um link no lugar do resultado é apagado, e o destino fica intacto' {
        $victim = Join-Path $TestDrive 'vitima.txt'
        Set-Content -LiteralPath $victim -Value 'intacto'
        New-Item -ItemType HardLink -Path $layout.UpdateResult -Target $victim -ErrorAction SilentlyContinue | Out-Null

        Invoke-DomusAppUpdate -Layout $layout -Manifest $manifest | Out-Null

        Get-Content -LiteralPath $victim | Should -Be 'intacto'
        (Get-Content -LiteralPath $layout.UpdateResult -Raw -Encoding UTF8 | ConvertFrom-Json).ok | Should -BeTrue
    }

    It 'o resultado do instalador: ok|versão ou erro|motivo' {
        (ConvertFrom-DomusInstallerResult 'ok|1.2.0').Ok | Should -BeTrue
        (ConvertFrom-DomusInstallerResult ([char]0xFEFF + "erro|não deu`r`n")).Text | Should -Be 'não deu'
        (ConvertFrom-DomusInstallerResult '').Ok | Should -BeFalse
    }

    It 'o código de saída do instalador de verdade volta' {
        $cmd = Join-Path $TestDrive 'instalador.cmd'
        Set-Content -LiteralPath $cmd -Value '@exit /b 3' -Encoding ASCII

        Invoke-DomusInstaller -Path $cmd -Arguments @('/VERYSILENT') | Should -Be 3
    }

    It 'o SHA256 do arquivo .sha256 (com ou sem o nome)' {
        $file = Join-Path $TestDrive 'x.sha256'
        Set-Content -LiteralPath $file -Value ('AB' * 32 + '  x.exe')
        Get-DomusSha256FromFile $file | Should -Be ('ab' * 32)
        Set-Content -LiteralPath $file -Value 'nada'
        { Get-DomusSha256FromFile $file } | Should -Throw '*SHA256*'
    }
}

Describe 'Install e Update registram as tarefas' {
    It 'a atualização (re)cria as tarefas antes de parar o serviço' {
        $manifest = New-TestManifest @{ atualizacao = [ordered]@{ repositorio = 'dono/exemplo'; api = '/v'; tela = '/' } }
        $layout = New-TestLayout -Manifest $manifest
        New-Item -ItemType Directory -Force -Path $layout.Versions, $layout.Setup, $layout.Data | Out-Null
        Copy-Item -LiteralPath (New-TestPackage '1.0.0') -Destination (Join-Path $layout.Versions 'v1.0.0') -Recurse
        Set-DomusInstallInfo -Layout $layout -Values @{ versao = '1.0.0'; anterior = $null; conta = 'virtual' }
        Write-DomusServiceXml -Manifest $manifest -Layout $layout -Version '1.0.0' -Account virtual
        $order = [Collections.Generic.List[string]]::new()
        Mock -ModuleName DomusDeploy Register-DomusTasks { $order.Add('tarefas') }
        Mock -ModuleName DomusDeploy Stop-DomusService { $order.Add('parar') }
        Mock -ModuleName DomusDeploy Start-DomusService { }
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }
        Mock -ModuleName DomusDeploy Grant-DomusStartStop { }
        Mock -ModuleName DomusDeploy Connect-DomusTailscale { [pscustomobject]@{ Url = $null; ByInstaller = $false } }

        Update-DomusVersion -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.1') | Out-Null

        $order[0] | Should -Be 'tarefas'
        Should -Invoke -ModuleName DomusDeploy Register-DomusTasks -ParameterFilter { $Account -eq 'virtual' } -Times 1 -Exactly
    }
}

Describe 'demo.ps1 (a demonstração)' {
    BeforeAll {
        . (Join-Path $PSScriptRoot '..\demo.ps1')
    }

    It 'o script é um PowerShell válido' {
        $errors = $null
        [void][System.Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot '..\demo.ps1'), [ref]$null, [ref]$errors)
        $errors | Should -BeNullOrEmpty
    }

    It 'usa o runtime da versão no ar, lida do registro do Domus' {
        $programa = Join-Path $TestDrive 'Programa'
        $versao = Join-Path $programa 'versoes\v1.4.0'
        New-Item -ItemType Directory -Force -Path (Join-Path $versao 'runtime\bin') | Out-Null
        Set-Content -LiteralPath (Join-Path $versao 'runtime\bin\java.exe') -Value 'java'
        Set-Content -LiteralPath (Join-Path $versao 'cofre.jar') -Value 'jar'
        $registro = Join-Path $TestDrive 'cofre.json'
        Set-Content -LiteralPath $registro -Value (@{ programa = $programa; versao = '1.4.0' } | ConvertTo-Json) -Encoding UTF8

        $runtime = Resolve-DemoRuntime -Registro $registro

        $runtime.Java | Should -Be (Join-Path $versao 'runtime\bin\java.exe')
        $runtime.Jar | Should -Be (Join-Path $versao 'cofre.jar')
    }

    It 'sem o Cofre instalado nem -Jar, explica o que fazer' {
        { Resolve-DemoRuntime -Registro (Join-Path $TestDrive 'nao-existe.json') } | Should -Throw '*não está instalado*'
    }

    It 'com -Jar usa o jar de desenvolvimento e recusa um jar que não existe' {
        $jar = Join-Path $TestDrive 'financas.jar'
        Set-Content -LiteralPath $jar -Value 'jar'
        (Resolve-DemoRuntime -Jar $jar -Registro (Join-Path $TestDrive 'nao-existe.json')).Jar | Should -Be $jar
        { Resolve-DemoRuntime -Jar (Join-Path $TestDrive 'sumiu.jar') -Registro 'x' } | Should -Throw '*não existe*'
    }

    It 'a linha de comando isola até um jar sem o perfil demo (anterior à D1)' {
        $dir = Join-Path $TestDrive 'demo'
        $args = Get-DemoArguments -Jar 'C:\x\cofre.jar' -Port 7321 -DemoDir $dir

        $args | Should -Contain '--spring.profiles.active=demo'
        $args | Should -Contain '--server.port=7321'
        $args | Should -Contain "--cofre.data.db-path=$dir\sem-perfil-demo.db"
        $args | Should -Contain '--cofre.pluggy.sync.enabled=false'
        $args | Should -Contain '--cofre.pluggy.client-id='
        $args | Should -Contain '--cofre.pluggy.client-secret='
        $args | Should -Contain "--cofre.pluggy.credentials-file=$dir\sem-credenciais\pluggy.properties"
        $args | Should -Contain '--cofre.pluggy.base-url=http://127.0.0.1:9'
        $args | Should -Contain '--cofre.update.enabled=false'
        $args | Should -Contain '--cofre.backup.daily.enabled=false'
        $args | Should -Contain "--cofre.demo.dir=$dir"
    }

    It 'a pasta da demo sem -DemoDir é a do perfil (TEMP\cofre-demo) e a barra final não quebra o argumento' {
        (Get-DemoArguments -Jar 'x.jar' -Port 7321 -DemoDir '') | Should -Contain "--cofre.demo.dir=$(Join-Path $env:TEMP 'cofre-demo')"
        (Get-DemoArguments -Jar 'x.jar' -Port 7321 -DemoDir 'C:\temp\demo\') | Should -Contain '--cofre.demo.dir=C:\temp\demo'
    }

    It 'o registro é o da instalação a que o script pertence (install.json ao lado de setup\), não o do Cofre real' {
        $raiz = Join-Path $TestDrive 'ensaio\Programa'
        New-Item -ItemType Directory -Force -Path (Join-Path $raiz 'setup') | Out-Null
        $dados = Join-Path $TestDrive 'ensaio\Dados\Cofre'
        Set-Content -LiteralPath (Join-Path $raiz 'install.json') -Encoding UTF8 -Value (@{ servico = 'cofre-ensaio'; dados = $dados } | ConvertTo-Json)

        Get-DemoRegistry -ScriptDir (Join-Path $raiz 'setup') -ProgramData 'C:\PD' |
            Should -Be (Join-Path $TestDrive 'ensaio\Dados\apps\cofre-ensaio.json')
    }

    It 'sem install.json (rodando do repositório), o registro é o do ProgramData' {
        Get-DemoRegistry -ScriptDir (Join-Path $TestDrive 'solto') -ProgramData 'C:\PD' | Should -Be 'C:\PD\Domus\apps\cofre.json'
    }

    It 'jar sem o perfil demo: a mensagem diz que a versão instalada é anterior e o que fazer' {
        (Get-DemoNotDemoMessage -Port 7321 -Health ([pscustomobject]@{ status = 'ok' })) | Should -Match 'anterior ao modo demonstração'
    }

    It 'tira do ambiente o que levaria aos dados reais' {
        $env:PLUGGY_CLIENT_ID = 'x'; $env:COFRE_DATA_DBPATH = 'y'; $env:PATH_FICA = 'z'
        try {
            Clear-DemoEnvironment
            $env:PLUGGY_CLIENT_ID | Should -BeNullOrEmpty
            $env:COFRE_DATA_DBPATH | Should -BeNullOrEmpty
            $env:PATH_FICA | Should -Be 'z'
        }
        finally { Remove-Item Env:PATH_FICA -ErrorAction SilentlyContinue }
    }
}

Describe 'O motor não conhece o app' {
    It 'nenhuma menção ao Cofre no módulo, no setup, no instalador e na bandeja' {
        $files = @('deploy\DomusDeploy.psm1', 'deploy\setup.ps1', 'installer\domus.iss', 'installer\build.ps1',
            'installer\get-inno.ps1', 'installer\tray\DomusTray.cs', 'installer\tray\Domus.manifest')
        foreach ($file in $files) {
            $path = Join-Path $PSScriptRoot "..\..\$file"
            Test-Path -LiteralPath $path | Should -BeTrue -Because $file
            Get-Content -LiteralPath $path -Raw | Should -Not -Match '(?i)cofre|financas' -Because $file
        }
    }
}
