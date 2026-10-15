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
            nome               = 'Exemplo'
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
}

Describe 'Manifesto' {
    It 'o app.json do repositório é válido' {
        $manifest = Read-DomusManifest -Path $script:ManifestPath
        $manifest.id | Should -Not -BeNullOrEmpty
        $manifest.porta | Should -BeGreaterOrEqual 7300
        $manifest.porta | Should -BeLessOrEqual 7399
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
        $app.tailnet | Should -Be 'https://pc.tail.ts.net:7330'

        Unregister-DomusApp -Layout $layout
        Test-Path -LiteralPath $layout.Registration | Should -BeFalse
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
        function Get-RunningVersion { Get-DomusServiceXmlVersion -Layout $layout }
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
    }

    It 'instala, sobe e registra' {
        Mock -ModuleName DomusDeploy Wait-DomusHealth { $true }

        $result = Install-DomusApp -Layout $layout -Manifest $manifest -PackageDir (New-TestPackage '1.0.0') -UserProfile $TestDrive

        $result.Version | Should -Be '1.0.0'
        (Get-DomusInstallInfo -Layout $layout).versao | Should -Be '1.0.0'
        Should -Invoke -ModuleName DomusDeploy Register-DomusApp -Times 1 -Exactly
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

Describe 'O motor não conhece o app' {
    It 'nenhuma menção ao Cofre no módulo e no setup' {
        foreach ($file in 'DomusDeploy.psm1', 'setup.ps1') {
            Get-Content -LiteralPath (Join-Path $PSScriptRoot "..\$file") -Raw | Should -Not -Match '(?i)cofre|financas'
        }
    }
}
