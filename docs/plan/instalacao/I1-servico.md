# I1 — Serviço do Windows (por script)

## Objetivo
O Cofre roda como serviço do Windows, sobe sem login e reinicia se cair. Usa um Java próprio, os dados
ficam em `C:\ProgramData\Cofre` e ele escuta só em `127.0.0.1`, com o filtro de `Host`. Tudo é
instalado e atualizado por scripts de administrador sobre um motor PowerShell testado. O instalador
`.exe` e a bandeja são a I2. Decisões: [ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md),
itens 1 a 5, 9 e 10.

## Antes de começar
1. **Verificar a conta virtual** (risco principal; ADR-0025, item 2). No PC, como administrador, com
   um serviço de ensaio (`cofre-ensaio`, porta 8181, pastas de ensaio, banco vazio,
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
3. Ler, no repositório `stemma`: `deploy/StemmaDeploy.psm1` (funções de serviço, portas, ACL,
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
- A mensagem de "sem credenciais" do Pluggy (`SyncConnectionUseCase`) cita o caminho configurado
  (`credentialsPath()`), não `~/.financas` fixo.
- **Opcional (pergunta em aberto 12): backup diário.** Um agendamento no `boot.infra` com o `Clock`
  faz uma cópia por dia com o `DatabaseBackup` em `backups/diario/`, guardando 7, fora da limpeza dos
  backups de schema. Desligado por padrão (`cofre.backup.daily.enabled`) e ligado pelo serviço.

**Desenvolvimento** (ADR-0025, item 10)
- O `proxy.conf.json` do front aponta para a **8091**. Um perfil ou um argumento documentado sobe o back
  de dev na 8091 (`--server.port=8091`). O padrão do `cofre.yml` continua 8081, que é o que o serviço
  usa.

**Runtime e pacote**
- `installer/build-runtime.ps1`: `jlink` do Temurin 25 com a lista de módulos (num arquivo,
  `installer/runtime-modules.txt`), `--strip-debug --no-man-pages --no-header-files --compress=zip-9`
  (ou o equivalente da versão), saída em `build/runtime`.
- `installer/package.ps1`: monta `build/cofre-vX.Y.Z/` com `cofre.jar` + `runtime/` (é o que vai para
  `versoes\vX.Y.Z`).

**Motor** (`deploy/`; porte do Stemma, sem ferramentas, cache e junction)
- `CofreDeploy.psm1` com, no mínimo:
  - `Get-CofreLayout` (raízes, pastas, nomes), lendo e gravando o `install.json`;
  - `Initialize-CofreFolders`: cria `Program Files\Cofre` e `ProgramData\Cofre` com as ACLs do ADR
    (`ProgramData\Cofre` sem herança; o serviço com Modificar em `dados`, `logs`, `tmp` e `atualizacao`; `Usuários`
    sem leitura em `dados` e `logs`), **antes** de gravar qualquer coisa dentro;
  - `Find-CofreFreePort` (8081 se livre; não em uso nem reservada pelo Windows; `-Port` força);
  - `New-CofreServiceXml` (função pura: versão, porta, pastas, conta → XML do WinSW com `java.exe` do
    runtime, `-Djava.io.tmpdir`, `-Duser.language=pt -Duser.country=BR`, `--enable-native-access`,
    `--server.port`, `--cofre.data.db-path`, `--cofre.pluggy.credentials-file`,
    `--cofre.runtime.tmp-dir`, `--logging.file.name`, `<log mode="roll-by-size">` com 3 arquivos,
    `<stoptimeout>30 sec</stoptimeout>`, `<onfailure>` 10 s/30 s/60 s, início automático atrasado);
  - `Install-CofreService`, `Start-`/`Stop-CofreService`, `Wait-CofreHealth` (espera a versão
    esperada no `/api/health`);
  - `Copy-CofreUserData`: acha `%USERPROFILE%\.financas` do **usuário original** (parâmetro; o motor não
    confia no perfil do processo elevado), copia `cofre.db` (+ `-wal`/`-shm`) e `pluggy.properties`,
    confere a cópia (`PRAGMA integrity_check` e contagem de `ledger_transaction` igual, pelo próprio
    runtime: um modo de verificação no jar ou o `sqlite3` do runtime, a decidir) e só então move os
    originais para `~/.financas/antes-da-instalacao/`. Se o destino já tem banco, não copia nada;
  - `Update-CofreVersion`: backup do banco (serviço parado, cópia dos arquivos para
    `dados\backups\antes-de-atualizar\`, guardando 3) → `versoes\vNova` → XML aponta para a nova →
    sobe → `Wait-CofreHealth`; na falha, restaura o banco, volta o XML, sobe a anterior e devolve o
    erro. `-SimulateFailure` força a volta;
  - `Select-CofreVersionsToRemove` (função pura: guarda a no ar e a anterior, apaga o resto) e a limpeza
    de `downloads` e dos logs do instalador (os 10 últimos);
  - `Uninstall-CofreService` (remove o serviço e `Program Files\Cofre`; `-RemoveData` para
    `ProgramData\Cofre`).
- `deploy/setup.ps1` (motor com `-Mode Check/Install/Update/Rollback/Uninstall/Start/Stop`) e o
  protocolo `##STAGE`/`##PROGRESS`/`##RESULT`/`##ERROR` (é o que o Inno vai ler na I2).
- `deploy/install.ps1` e `deploy/update.ps1`: atalhos de linha de comando sobre o motor (como os do
  Stemma), para esta fase e para diagnóstico depois.
- WinSW 2.12 baixado no build com versão e SHA256 fixados no módulo. Não vai para o repositório.

**CI**
- Job `windows` em `ci.yml` (só quando `deploy/`, `installer/`, `back/` ou os workflows mudam): Pester
  no Windows PowerShell 5.1; `build-runtime.ps1` + `package.ps1`; sobe o jar com o runtime gerado (banco
  temporário, Pluggy desligado, porta livre) e espera o `/api/health`; reprova se `versoes\vX.Y.Z`
  passar do orçamento medido em "Antes de começar" + 20%.

**Docs**
- `docs/operacao.md` (novo, começo): instalar e atualizar pelos scripts, layout das pastas, logs,
  parar e iniciar, voltar versão, desenvolvimento na 8091. A I2 completa com o instalador e a bandeja.

**Testes**
- Back: o filtro de `Host` em teste de fluxo (`localhost` passa; `cofre.ts.net:8443` passa; `evil.com` →
  403; vale para `/` e `/api`); a limpeza do `tmp` só dentro da pasta configurada; (se entrar) o backup
  diário com `Clock` fixo grava um por dia e guarda 7. Desligados no `FlowTest` e no `UndoPropertyTest`.
- Pester: `New-CofreServiceXml` (argumentos, conta, caminhos com espaço em `Program Files`),
  `Select-CofreVersionsToRemove`, `Find-CofreFreePort` (com portas falsas), três atualizações seguidas
  num `TestDrive` (sobram 2 versões, `downloads` vazia, 3 backups de atualização), a volta na falha
  simulada (banco restaurado, versão anterior no XML), `Copy-CofreUserData` (cópia conferida; destino
  com banco não é sobrescrito; original movido, nunca apagado).

## Fora do escopo
Instalador `.exe`, bandeja, `tailscale serve` pelo script, Menu Iniciar, release com instalador (I2);
atualizar pelo app (I3); PWA (ADR-0023); demo (ADR-0024).

## Checklist
- [ ] verificação da conta virtual registrada (ou a troca para LocalSystem no ADR-0025)
- [ ] runtime `jlink` medido; lista de módulos em `installer/runtime-modules.txt`
- [ ] `server.address`, filtro de `Host`, encerramento gracioso, log com teto, limpeza do `tmp`
- [ ] back de dev na 8091 (`proxy.conf.json`)
- [ ] motor (`CofreDeploy.psm1`, `setup.ps1`, `install.ps1`, `update.ps1`) com Pester
- [ ] cópia de `~/.financas` conferida e original movido
- [ ] job Windows no CI (Pester, runtime, jar subindo, orçamento)
- [ ] (opcional) backup diário + teste
- [ ] `docs/operacao.md` (scripts)
- [ ] ensaio paralelo e instalação real no handoff

## Critério de pronto
- No PC, `deploy\install.ps1` instala o Cofre como serviço (conta virtual ou LocalSystem, pela
  verificação), com os dados copiados de `~/.financas` e conferidos. Depois de reiniciar o PC, **sem
  fazer login**, o `/api/health` responde (pelo log do serviço ou pelo `tailscale serve`).
- `http://<ip-do-pc>:8081` por outro aparelho da Wi-Fi não responde. `http://localhost:8081` abre o
  Cofre com os dados reais e sincroniza.
- `deploy\update.ps1` com um pacote novo troca a versão; com `-SimulateFailure`, volta sozinho. Depois
  de três atualizações, `Program Files\Cofre\versoes` tem 2 pastas e `ProgramData\Cofre\downloads`
  está vazia.
- `mvn clean install` com o serviço no ar passa. O back de dev sobe na 8091 sem mexer no serviço.
- CI verde, com o job Windows.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Pendências descobertas**
- 
