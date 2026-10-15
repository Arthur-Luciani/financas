---
fase: I1
status: concluida
pr: 19
---

# I1 — Serviço do Windows (por script)

## Objetivo
O Cofre roda como serviço do Windows, sobe sem login e reinicia se cair. Usa um Java próprio, os dados
ficam em `C:\ProgramData\Domus\Cofre` e ele escuta só em `127.0.0.1`, com o filtro de `Host`. Tudo é
instalado e atualizado por scripts de administrador sobre um motor PowerShell testado. O instalador
`.exe` e a bandeja são a I2. Decisões: [ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md),
itens 1 a 5 e 9 a 11 (o contrato do app e o motor que não conhece o app são do Domus).

## Antes de começar
0. **Conferir a faixa do Domus** (só leitura): `netsh int ipv4 show excludedportrange protocol=tcp`,
   `netsh int ipv4 show dynamicport tcp` e `Get-NetTCPConnection -State Listen` não podem mostrar nada
   entre 7300 e 7399. Se mostrarem, parar e levar ao usuário uma faixa nova antes de tudo.
1. **Verificar a conta virtual** (risco principal; ADR-0025, item 2). No PC, como administrador, com
   um serviço de ensaio (`cofre-ensaio`, porta 7329, pastas de ensaio, banco vazio,
   `cofre.pluggy.sync.enabled=false`):
   - o WinSW 2.12 instala com `<serviceaccount>` = `NT SERVICE\cofre-ensaio` (sem senha; registrar a
     forma exata do XML) e sobe;
   - o Java grava no `dados` e no `tmp` de ensaio com só as ACEs do ADR, e o `sqlite-jdbc` extrai a DLL
     no `java.io.tmpdir`;
   - o processo alcança `https://api.pluggy.ai` (um `GET` sem credencial que responda 401 basta) e
     `https://api.github.com`;
   - `Stop-Service` encerra o Java pelo Ctrl+C do WinSW (o log do Spring mostra o encerramento
     gracioso), sem matar o processo à força;
   - depois de reiniciar o PC, sem login, o `/api/health` responde (pelo log ou por outro aparelho via
     `tailscale serve` de ensaio).
   Se algum item falhar, repetir com LocalSystem, registrar no handoff e marcar a troca no ADR-0025
   (item 2).
2. **Medir o runtime**: `jdeps --print-module-deps` sobre o jar (com `--multi-release 25` e o
   `--ignore-missing-deps`, se precisar) dá a primeira lista de módulos. Somar o que o Spring carrega
   por reflexão (`java.desktop` para `java.beans`, `java.naming`, `java.management`, `java.instrument`,
   `jdk.unsupported`, `java.net.http`, `jdk.crypto.ec` se ainda existir, `jdk.zipfs`). Registrar o
   tamanho do runtime e do jar: é a base da meta de 300 MB para duas versões.
3. **Medir memória e subida** (contrato do app, item 5): com o runtime `jlink` e o banco real copiado,
   a memória parada (working set depois de 5 min) e o tempo até o `/api/health` responder, primeiro sem
   flags e depois com `-XX:+UseSerialGC` e alguns valores de `-Xmx` (128, 192, 256 MB), usando o Cofre
   de verdade por alguns minutos (Mês, Transações, uma sincronização). Escolher o menor `-Xmx` com folga
   e registrar os números no handoff: o tempo de subida diz se o uso sob demanda é viável depois.
4. Ler, no repositório `stemma`: `deploy/StemmaDeploy.psm1` (funções de serviço, portas, ACL,
   versões), `deploy/stemma-service.xml`, `deploy/tests/` e o handoff da F5b.

## Escopo

**Back** (`boot`)
- `server.address: 127.0.0.1` no `cofre.yml`.
- **Filtro de `Host`** (`boot.web`, nome a confirmar): atende só `Host` em `cofre.web.allowed-hosts`
  (padrão: `localhost`, `127.0.0.1` e o sufixo `.ts.net`, com qualquer porta); fora da lista, 403 no
  formato da API (`{code: "HOST_NOT_ALLOWED", message}`), para SPA e `/api`.
- `server.shutdown: graceful` e `spring.lifecycle.timeout-per-shutdown-phase: 20s`.
- **Log em arquivo, só quando pedido**: `logging.logback.rollingpolicy` no `cofre.yml`
  (`max-file-size: 10MB`, `total-size-cap: 50MB`, `max-history: 14`). Ele vale quando o serviço passa
  `--logging.file.name`. O desenvolvimento continua no console.
- `java.io.tmpdir` limpo na subida, só se for a pasta `tmp` do Cofre (um `ApplicationListener` no
  `boot.infra` que só apaga dentro do diretório configurado em `cofre.runtime.tmp-dir`; vazio = não
  mexe).
- `GET /api/health` ganha `memoryMb` (memória em uso da JVM, arredondada), para um hub do Domus ler
  depois (contrato do app, item 4).
- A mensagem de "sem credenciais" do Pluggy (`SyncConnectionUseCase`) cita o caminho configurado
  (`credentialsPath()`), não `~/.financas` fixo.
- **Opcional (decisão 12 do README do plano): backup diário.** Um agendamento no `boot.infra` com o `Clock`
  faz uma cópia por dia com o `DatabaseBackup` em `backups/diario/`, guardando 7, fora da limpeza dos
  backups de schema. Desligado por padrão (`cofre.backup.daily.enabled`) e ligado pelo serviço.

**Desenvolvimento** (ADR-0025, item 10)
- Nada muda: o padrão do `cofre.yml` continua 8081 com `~/.financas`, e o `npm start` continua com proxy
  para ela. Quem passa `--server.port=7320` e os caminhos de `ProgramData` é o serviço.

**Runtime e pacote**
- `installer/build-runtime.ps1`: `jlink` do Temurin 25 com a lista de módulos (num arquivo,
  `installer/runtime-modules.txt`), `--strip-debug --no-man-pages --no-header-files --compress=zip-9`
  (ou o equivalente da versão), saída em `build/runtime`.
- `installer/package.ps1`: monta `build/cofre-vX.Y.Z/` com `cofre.jar` + `runtime/` (é o que vai para
  `versoes\vX.Y.Z`).

**Motor** (`deploy/`; porte do Stemma, sem ferramentas, cache e junction; **padrão do Domus**)
- **`deploy/app.json`**, o manifesto do app, e o único lugar que fala do Cofre: `id` (`cofre`), `nome`,
  `servico`, `porta` (7320), `portaEnsaio` (7329), `runtime` (`java`), `artefato` (`cofre.jar`),
  argumentos da JVM e do app (com marcadores para as pastas: `{dados}`, `{logs}`, `{tmp}`), `pastasDoServico`
  (onde o serviço escreve), `primeiraInstalacao` (o que copiar de `~/.financas` e como conferir),
  `health` (`/api/health`). Validado por um esquema simples no Pester.
- `DomusDeploy.psm1`: nenhuma função cita "Cofre"; tudo vem do manifesto. Revisão do PR: um `grep -i
  cofre deploy/*.psm1` vazio. No mínimo:
  - `Get-DomusLayout` (raízes `Program Files\Domus\<App>` e `ProgramData\Domus\<App>`, pastas, nomes),
    lendo e gravando o `install.json`;
  - `Register-DomusApp` / `Unregister-DomusApp`: grava e apaga `ProgramData\Domus\apps\<id>.json`
    (id, nome, serviço, porta, versão, pastas, endereço do tailnet), legível por `Usuários`;
  - `Initialize-DomusFolders`: cria `Program Files\Domus\Cofre` e `ProgramData\Domus\Cofre` com as ACLs do ADR
    (`ProgramData\Domus\Cofre` sem herança; o serviço com Modificar em `dados`, `logs`, `tmp` e `atualizacao`; `Usuários`
    sem leitura em `dados` e `logs`), **antes** de gravar qualquer coisa dentro;
  - `Test-DomusPort` (a porta do manifesto está livre, fora das faixas excluídas e da faixa dinâmica?
    se não, erro com o processo que a ocupa; nunca escolhe outra; `-Port` só para o ensaio);
  - `New-DomusServiceXml` (função pura: manifesto, versão, pastas, conta → XML do WinSW com o `java.exe`
    do runtime e os argumentos do manifesto já resolvidos; no Cofre: `-Xmx` e `-XX:+UseSerialGC` com o
    valor medido, `-Djava.io.tmpdir`, `-Duser.language=pt -Duser.country=BR`, `--enable-native-access`,
    `--server.port=7320`, `--cofre.data.db-path`, `--cofre.pluggy.credentials-file`,
    `--cofre.runtime.tmp-dir`, `--logging.file.name`; `<log mode="roll-by-size">` com 3 arquivos,
    `<stoptimeout>30 sec</stoptimeout>`, `<onfailure>` 10 s/30 s/60 s, início automático atrasado);
  - `Install-DomusService`, `Start-`/`Stop-DomusService`, `Wait-DomusHealth` (espera a versão
    esperada no `/api/health`);
  - `Copy-DomusFirstInstallData` (o que copiar vem do manifesto): acha `%USERPROFILE%\.financas` do **usuário original** (parâmetro; o motor não
    confia no perfil do processo elevado), copia `cofre.db` (+ `-wal`/`-shm`) e `pluggy.properties`,
    confere a cópia (`PRAGMA integrity_check` e contagem de `ledger_transaction` igual, pelo próprio
    runtime: um modo de verificação no jar ou o `sqlite3` do runtime, a decidir) e só então move os
    originais para `~/.financas/antes-da-instalacao/`. Se o destino já tem banco, não copia nada;
  - `Update-DomusVersion`: backup do banco (serviço parado, cópia dos arquivos para
    `dados\backups\antes-de-atualizar\`, guardando 3) → `versoes\vNova` → XML aponta para a nova →
    sobe → `Wait-DomusHealth`; na falha, restaura o banco, volta o XML, sobe a anterior e devolve o
    erro. `-SimulateFailure` força a volta;
  - `Select-DomusVersionsToRemove` (função pura: guarda a no ar e a anterior, apaga o resto) e a limpeza
    de `downloads` e dos logs do instalador (os 10 últimos);
  - `Uninstall-DomusService` (remove o serviço, o registro em `ProgramData\Domus\apps` e `Program Files\Domus\Cofre`; `-RemoveData` para
    `ProgramData\Domus\Cofre`).
- `deploy/setup.ps1` (motor com `-Mode Check/Install/Update/Rollback/Uninstall/Start/Stop`) e o
  protocolo `##STAGE`/`##PROGRESS`/`##RESULT`/`##ERROR` (é o que o Inno vai ler na I2).
- `deploy/install.ps1` e `deploy/update.ps1`: atalhos de linha de comando sobre o motor (como os do
  Stemma), para esta fase e para diagnóstico depois.
- WinSW 2.12 baixado no build com versão e SHA256 fixados no módulo. Não vai para o repositório.

**CI**
- Job `windows` em `ci.yml` (só quando `deploy/`, `installer/`, `back/` ou os workflows mudam): Pester
  no Windows PowerShell 5.1; `build-runtime.ps1` + `package.ps1`; sobe o jar com o runtime gerado (banco
  temporário, Pluggy desligado, a porta de ensaio) e espera o `/api/health`; reprova se `versoes\vX.Y.Z`
  passar do orçamento medido em "Antes de começar" + 20%.

**Docs**
- `docs/operacao.md` (novo, começo): instalar e atualizar pelos scripts, layout das pastas, logs,
  parar e iniciar, voltar versão, desenvolvimento (8081) separado do instalado (7320), a faixa do Domus. A I2 completa com o instalador e a bandeja.

**Testes**
- Back: o filtro de `Host` em teste de fluxo (`localhost` passa; `cofre.ts.net:7320` passa; `evil.com` →
  403; vale para `/` e `/api`); a limpeza do `tmp` só dentro da pasta configurada; (se entrar) o backup
  diário com `Clock` fixo grava um por dia e guarda 7; o `memoryMb` no `/api/health`. Desligados no `FlowTest` e no `UndoPropertyTest`.
- Pester: `New-DomusServiceXml` (argumentos, conta, caminhos com espaço em `Program Files`),
  `Select-DomusVersionsToRemove`, `Test-DomusPort` (porta livre, em uso, numa faixa excluída; nunca troca de porta), `Register-DomusApp`, o manifesto validado, três atualizações seguidas
  num `TestDrive` (sobram 2 versões, `downloads` vazia, 3 backups de atualização), a volta na falha
  simulada (banco restaurado, versão anterior no XML), `Copy-DomusFirstInstallData` (cópia conferida; destino
  com banco não é sobrescrito; original movido, nunca apagado).

## Fora do escopo
Instalador `.exe`, bandeja, `tailscale serve` pelo script, Menu Iniciar, release com instalador (I2);
atualizar pelo app (I3); PWA (ADR-0023); demo (ADR-0024).

## Checklist
- [x] verificação da conta virtual registrada (ou a troca para LocalSystem no ADR-0025)
- [x] runtime `jlink` medido; lista de módulos em `installer/runtime-modules.txt`
- [x] `server.address`, filtro de `Host`, encerramento gracioso, log com teto, limpeza do `tmp`
- [x] faixa do Domus conferida no PC
- [x] memória e tempo de subida medidos; `-Xmx` escolhido; `memoryMb` no `/api/health`
- [x] `deploy/app.json` + motor (`DomusDeploy.psm1`, `setup.ps1`, `install.ps1`, `update.ps1`) com Pester, sem "Cofre" no módulo
- [x] registro em `ProgramData\Domus\apps\cofre.json`
- [x] cópia de `~/.financas` conferida e original movido
- [x] job Windows no CI (Pester, runtime, jar subindo, orçamento)
- [x] (opcional) backup diário + teste
- [x] `docs/operacao.md` (scripts)
- [x] ensaio paralelo e instalação real no handoff

## Critério de pronto
- No PC, `deploy\install.ps1` instala o Cofre como serviço (conta virtual ou LocalSystem, pela
  verificação), com os dados copiados de `~/.financas` e conferidos. Depois de reiniciar o PC, **sem
  fazer login**, o `/api/health` responde (pelo log do serviço ou pelo `tailscale serve`).
- `http://<ip-do-pc>:7320` por outro aparelho da Wi-Fi não responde. `http://localhost:7320` abre o
  Cofre com os dados reais e sincroniza. `ProgramData\Domus\apps\cofre.json` existe com a versão no ar.
- `deploy\update.ps1` com um pacote novo troca a versão; com `-SimulateFailure`, volta sozinho. Depois
  de três atualizações, `Program Files\Domus\Cofre\versoes` tem 2 pastas e `ProgramData\Domus\Cofre\downloads`
  está vazia.
- `mvn clean install` com o serviço no ar passa. O back de dev sobe na 8081 sem mexer no serviço.
- CI verde, com o job Windows.

## Handoff

**Feito**
- Back (`boot`): `server.address: 127.0.0.1`; filtro de `Host` (`boot.web.host.HostFilter`,
  `cofre.web.allowed-hosts`: `localhost`, `127.0.0.1`, `.ts.net`; fora, 403 `HOST_NOT_ALLOWED`, na SPA e
  na API); `server.shutdown: graceful` com 20 s por fase; log em arquivo só com `--logging.file.name`
  (10 MB / 50 MB / 14 dias); `TmpDirCleaner` (no `spring.factories`, antes do contexto; só dentro de
  `cofre.runtime.tmp-dir`); `memoryMb` no `/api/health`; mensagem de credenciais com o caminho
  configurado (`SourceGateway.credentialsLocation()`); backup diário opcional (`DailyBackup`,
  `cofre.backup.daily.enabled`, `backups/diario/`, 7); `java -jar cofre.jar verificar-banco <arquivo>`
  (`DatabaseCheck`, sem subir o Spring). Proxy do `npm start` em `127.0.0.1:8081`; `HOST_NOT_ALLOWED` no
  contrato do front.
- Runtime: `installer/build-runtime.ps1` (jlink a partir da imagem do JDK; o Temurin 25 não traz
  `jmods`), `installer/runtime-modules.txt`, `installer/package.ps1` (`build/cofre-vX.Y.Z`),
  `installer/smoke-test.ps1` (sobe com o runtime e os argumentos do manifesto, health, `verificar-banco`,
  orçamento).
- Motor: `deploy/app.json`, `deploy/DomusDeploy.psm1` (nada do Cofre no código; um teste Pester
  confere), `deploy/setup.ps1` (modos e protocolo), `deploy/install.ps1`, `deploy/update.ps1`; 59 testes
  Pester.
- CI: jobs `changes` (filtro de caminhos) e `windows` (Pester no 5.1, jar, runtime, fumaça e orçamento).
- `docs/operacao.md` (começo); ADR-0025 aceito, item 2 com o resultado.
- Instalado de verdade no PC em 2026-10-14 (versão 1.0.0 deste branch, de antes das correções do
  `/code-review`, que mexem só no motor e em dois detalhes do jar: a saída do `verificar-banco` em UTF-8
  e a causa no log do backup diário).
- `/code-review`: 10 achados, todos corrigidos menos a leitura da versão do pom repetida no
  `package.ps1` e no `smoke-test.ps1`. Os do motor ganharam teste Pester antes da correção: exceção no
  meio da atualização (ex.: o serviço não sobe) agora volta a versão; a limpeza guarda a `anterior`
  do `install.json`, e não a mais nova abaixo da no ar; depois de uma volta, dá para tentar a mesma
  versão de novo; o health de outro app sem `db`/`memoryMb` não quebra o `Wait-DomusHealth`; uma
  instalação que não sobe remove o serviço e o `install.json`; a cópia que não confere sai inteira
  (com o `-wal`/`-shm`); voltar versão guarda antes o banco de agora em `backups\antes-de-voltar`.
  59 testes Pester.

**Medições** (Temurin 25.0.2, runtime jlink, banco real copiado, uso pela API: Mês, Tendências,
Recorrentes, Patrimônio, conexões e uma sincronização com o Pluggy)
- Runtime 52,9 MB; jar 36,2 MB; **versão 89,1 MB** (duas versões ≈ 178 MB, meta ≤ 300). Teto no CI:
  107 MB (+20%).
- Subida até o `/api/health`: ~5 s (uma medida de 14,6 s, rodando junto com outros processos).
- Memória (working set em uso / pico / parado depois de 5 min / privada): sem flags 264 / 306 / 267 /
  294 MB; serial + 256m 257 / 293 / 286 / 414; serial + 192m 241 / 281 / 242 / 325; serial + 128m
  218 / 264 / 219 / 258. Nenhum `OutOfMemoryError` nem erro no log.
- **Escolhido `-Xmx192m -XX:+UseSerialGC`**: 128m passou, mas sem folga para o banco crescer; 192m custa
  ~20 MB parado. Subida de ~5 s deixa o uso sob demanda viável.

**Ensaio paralelo** (`cofre-ensaio`, 7329, `C:\DomusEnsaio`, cópia do banco real e das credenciais;
apagado no fim)
- **Conta virtual verificada, sem precisar do LocalSystem**: o WinSW 2.12 instala com
  `<serviceaccount><domain>NT SERVICE</domain><user>cofre-ensaio</user></serviceaccount>` (sem
  `<password>` nem `<allowservicelogon>`); `sc qc` mostra `NT SERVICE\cofre-ensaio` e o `java.exe` roda
  como ela; grava em `dados` e `tmp` só com as ACEs do motor; a DLL do `sqlite-jdbc` é extraída no
  `tmp`; uma sonda com a mesma conta mostrou `api.pluggy.ai` 403 (alcançado, sem credencial) e
  `api.github.com` 200, e que ela **não lê o `~/.financas` do usuário**; uma sincronização forçada pela
  API rodou com o Pluggy de verdade.
- `Stop-Service`: o log do Spring mostra `Commencing graceful shutdown` … `Graceful shutdown complete`
  pelo `SpringApplicationShutdownHook` (Ctrl+C do WinSW), e o processo termina sem ser morto.
- `tmp` limpo a cada subida; backup diário criado 1 min depois da subida.
- Três atualizações seguidas (1.0.1, 1.0.2, 1.0.3; jars montados com a versão do pom trocada só no
  build): sobram `v1.0.2` e `v1.0.3`, `downloads` vazia, 3 backups em `antes-de-atualizar`; health e
  registro na 1.0.3. `-SimulateFailure`: voltou para a 1.0.3 com o banco de antes e apagou a versão
  nova. `-Rollback`: voltou para a 1.0.2 com o backup feito nela. Desinstalação limpa (serviço,
  registro, pastas).

**Critério de pronto, verificado**
- `deploy\install.ps1` instalou o serviço `cofre` com a conta virtual (`NT SERVICE\cofre`, início
  automático atrasado); banco conferido pelo `verificar-banco` (íntegro e mesma contagem de transações no
  original e na cópia) e originais movidos para `~/.financas/antes-da-instalacao/`.
- Escuta só em `127.0.0.1:7320` (`Get-NetTCPConnection`); pelo IP da Wi-Fi não conecta a partir do PC.
  `http://localhost:7320` com os dados reais; sincronização pela API ok.
- `ProgramData\Domus\apps\cofre.json` com a versão 1.0.0.
- `update.ps1`: troca de versão, volta na falha simulada e 2 pastas + `downloads` vazia depois de três
  atualizações, no ensaio e no Pester.
- `mvn clean install` com o serviço no ar: verde (733 testes), e o serviço continuou respondendo. O back de dev
  subiu na 8081 ao mesmo tempo (banco novo e vazio em `~/.financas`), sem mexer no serviço.
- Reinício: verificado de forma indireta, combinado com o usuário. Boot às 22:36:24 de 2026-10-14, login
  (evento 7001 do Winlogon) às 22:36:44 e o `cofre.exe`/`java.exe` iniciados às 22:38:49: o Windows subiu o
  serviço com o atraso padrão do início automático atrasado (~2 min depois do boot), não no login, e na
  conta `NT SERVICE\cofre`, que não usa nada da sessão do usuário (sem login automático configurado).
  Não foi observado com o PC parado na tela de bloqueio; se um boot deixar o Cofre fora do ar, o
  `cofre.log` e os eventos do SCM mostram.
- Outro aparelho na Wi-Fi: o celular (Tailscale desligado) **não abre** `http://192.168.1.11:7320`.
- CI verde no PR #19, com o job Windows (Pester 59/59 no PowerShell 5.1, fumaça com 89,2 MB, ~3 min).

**Decisões**
- Conta virtual confirmada (ADR-0025, item 2): o plano B (LocalSystem) não foi preciso.
- ACLs pelo .NET (`FileSystemAccessRule` com `SecurityIdentifier`), não pelo `icacls`: o `icacls`
  recusa o SID de um serviço que ainda não existe ("No mapping between account names and security
  IDs"), e o motor dá as permissões antes de instalar o serviço. O SID vem de `Get-DomusServiceSid`
  (S-1-5-80 + SHA1 do nome em maiúsculas, conferido com `sc showsid`). SIDs conhecidos no lugar dos
  nomes, que mudam com o idioma do Windows.
- A conferência do banco é um modo do próprio jar (`verificar-banco`), rodado com o runtime da versão: o
  runtime não tem `sqlite3`, e o jar já tem o driver.
- O registro de um ensaio fica ao lado dos dados do ensaio (`<DataRoot>\..\apps\`), não no
  `ProgramData\Domus\apps` real.
- `Test-DomusPort` recusa também a faixa dinâmica do Windows, além das exclusões e das portas em uso.
- O serviço passa `--logging.threshold.console=OFF`: sem isso, o log iria também para o
  `cofre.out.log` do WinSW (o dobro de disco).
- `org.flywaydb.core.FlywayExecutor` em WARN: cada `GET /api/health` lê o histórico do Flyway e logava
  "Database: ..." em INFO; com um hub ou a bandeja consultando o health, o `cofre.log` encheria disso.
- Voltar versão (`-Rollback`) restaura o banco do último backup feito na versão anterior (uma migração da
  nova pode ter deixado o banco ilegível para a anterior). O que foi feito na versão nova não volta
  junto, mas o banco de antes da volta fica em `backups\antes-de-voltar` (3). Depois disso, `anterior`
  fica vazio.
- A versão guardada para voltar é a `anterior` do `install.json` (de onde a atualização veio), e não a
  mais nova abaixo da no ar.
- Runtime com `--include-locales=en,pt` (o `jdk.localedata` inteiro pesa ~30 MB) e `jdk.charsets` (a
  saída do `verificar-banco` no console cp850).
- Backup diário incluído (decisão 12 do README do plano), ligado só pelo serviço.

**Pegadinhas**
- PowerShell: `$account` e `$Account` são a mesma variável (com a validação do parâmetro).
- PowerShell 5.1: `"... $source: ..."` é lido como variável com drive; use `${source}`. O `Join-Path`
  exige que o drive exista; o motor usa `[IO.Path]::Combine`.
- Arquivos `.ps1`/`.psm1` com acento vão com BOM (o 5.1 lê sem BOM como ANSI).
- SQLite em WAL: abrir só para leitura cria o `-wal` e o `-shm` e não os apaga. A primeira versão do
  motor movia só os arquivos listados antes da conferência e deixava esses dois no `~/.financas`
  (achado no ensaio; corrigido: relê na hora de mover, com teste no Pester).
- O Windows mostra 0 bytes para o `cofre.log` aberto pelo serviço até alguém ler o arquivo.
- O `HttpClient` do JDK não deixa trocar o `Host`: o teste do filtro manda HTTP cru pelo socket.
- O `install.ps1` sem `-PackageDir` pega a versão mais nova de `build\`: os pacotes de ensaio com versão
  falsa precisam sair de lá antes da instalação real.
- `java.exe` com a saída redirecionada escreve no cp1252 do Windows: o `verificar-banco` monta a saída
  em UTF-8, que é como o `setup.ps1` lê.
- Os testes Pester de ACL precisam de administrador (pulam sem elevação; o runner do GitHub é elevado).

**Pendências descobertas**
- O `subir-financas.bat` agora sobe o back de dev com o `~/.financas` vazio; o uso real é
  `http://localhost:7320`. O `.bat` sai na I2, como planejado, junto com o `CLAUDE.md`. → resolvida (I2: o `.bat` saiu).
- Uma atualização que falhou ocupa um dos 3 backups de `antes-de-atualizar`. Ver na I2 se vale guardar
  só os de atualizações que deram certo. → resolvida (I2: decidido manter; o backup da tentativa é uma cópia válida).
- O `/api/health` consulta o Flyway a cada chamada; se o hub do Domus vier, guardar a versão do banco na
  subida (só muda por migração). → descartada (triagem de 2026-10-15: só se o hub do Domus vier).
- O registro (`apps\cofre.json`) sai com `tailnet: null`: a I2 preenche ao ligar o `tailscale serve`. → resolvida (I2: o motor preenche ao ligar o `tailscale serve`).
