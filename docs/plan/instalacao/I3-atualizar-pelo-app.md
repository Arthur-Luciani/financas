---
fase: I3
issue: 26
status: concluida
pr: 55
depende: [I2]
---

# I3 — Atualizar pelo app

## Objetivo
Quando sai uma release com o instalador, o Cofre avisa no app (desktop e celular) e na bandeja, e
atualiza com um toque: baixa, confere, instala em silêncio, volta sozinho na falha e não deixa nada para
trás no disco. Decisões: [ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md), item 8.

## Antes de começar
1. **Verificar o disparo da tarefa pela conta do serviço** (risco principal). No ensaio paralelo da
   I2: criar `\Domus\cofre-ensaio\Atualizar` (SYSTEM, sob demanda, só um `echo` num arquivo), dar à conta
   virtual do serviço de ensaio `GR`/`GX` no descritor da tarefa (`RegisteredTask.SetSecurityDescriptor`
   pelo COM do Agendador) e confirmar que o processo do serviço consegue rodá-la (`schtasks /run`, pelo
   próprio Java num endpoint temporário ou com `PsExec -u "NT SERVICE\..."`). Se não der, plano B: a
   tarefa roda a cada minuto e só age se existir `ProgramData\Domus\Cofre\atualizacao\pedido.json`, gravado
   pelo serviço. Registrar no handoff e no ADR-0025.
   **Feito no ensaio da I2 (2026-10-15): funciona, vale o plano A.** Tarefa SYSTEM criada por
   `schtasks /create /ru SYSTEM`; ACE `(A;;GRGX;;;<SID de NT SERVICE\cofre-ensaio>)` acrescentada ao DACL
   pelo COM (`GetSecurityDescriptor(4)` / `SetSecurityDescriptor(sddl, 0)`; o Agendador a grava como
   `0x1200a9`). Rodando como a conta virtual (o `<executable>` do XML do WinSW do ensaio trocado por um
   script, por um instante), `schtasks /run` deu êxito e a tarefa rodou; o COM (`GetTask`) também a
   enxerga. Uma tarefa de controle, igual mas sem a ACE: "Acesso negado" no `schtasks` e no COM. O
   resultado não depende do Java: a I3 dispara pelo `ProcessBuilder` como previsto.
2. **Verificar o acesso às releases com o token**: criar um token fino (só o `financas`,
   `Contents: read`, a validade mais longa permitida) e conferir, de fora do código:
   `GET /repos/Arthur-Luciani/financas/releases` e o download de um asset
   (`GET /repos/.../releases/assets/<id>` com `Accept: application/octet-stream`, que redireciona para
   um endereço temporário). Registrar a validade máxima que o GitHub aceitou.
   **Feito (2026-10-15)**: o GitHub aceitou **sem expiração**; lista e download conferidos pelo próprio
   motor (ver o handoff).
3. Ler, no repositório `stemma`: ADR 0015, `Invoke-StemmaAppUpdate` no `StemmaDeploy.psm1`, o
   `backend/app/.../system` (consulta e disparo) e o handoff da F5c.

## Escopo

**Back** (`boot`; `application` define os ports, `infra` implementa)
- Ports: `ReleaseCatalog` (lista as releases), `UpdateLauncher` (dispara a tarefa), `UpdateResultStore`
  (lê o `resultado.json` e o pedido em andamento). O `Clock` é injetado.
- `infra`: cliente do GitHub com `java.net.http` (`User-Agent`, `Authorization: Bearer <token>`,
  timeout de 5 s, URL base configurável para os testes); `schtasks /run /tn <tarefa>` com
  `ProcessBuilder` (binário e nome da tarefa por configuração); leitura do `resultado.json`.
- Configuração (`cofre.update.*`): `enabled` (falso por padrão e nos testes; o serviço liga),
  `repository`, `token-file` (`ProgramData\Domus\Cofre\dados\atualizacao.properties`, chave `githubToken`),
  `api-base-url`, `task`, `state-dir`.
- `GET /api/sistema/atualizacao` → `{ atual, nova?, notas[], check: "ok"|"indisponivel"|"sem-token"|
  "token-recusado", estado: "parado"|"atualizando"|"falhou", motivo? }`:
  - releases sem rascunho e sem pré-release, com `Cofre-Setup-<tag>.exe` e o `.sha256` anexados;
    "nova" = a maior versão acima da atual;
  - notas: o corpo das releases entre a atual e a nova;
  - cache em memória de 6 h para o sucesso e de 5 min para a falha. Nunca 500.
- `POST /api/sistema/atualizacao` com `{ versao }`:
  - 409 se não houver versão nova igual à pedida, se já houver uma em andamento, ou sem tarefa
    (desenvolvimento);
  - grava `pedido.json` (`versao`, `pedidoEm`) em `state-dir` e dispara a tarefa; responde 202.
- Estado: `atualizando` enquanto houver `pedido.json` sem resultado; com mais de 30 min, vira `falhou`
  ("não terminou"). Na subida, o serviço lê o `resultado.json`, expõe o último resultado (sucesso:
  "Atualizado para vX.Y.Z"; falha: o motivo) e apaga o `pedido.json`.
- Sincronização do Pluggy em andamento: o disparo espera ela terminar (no máximo 2 min) antes de
  rodar a tarefa. O encerramento gracioso da I1 cobre o resto.

**Motor** (`deploy/`)
- `Invoke-DomusAppUpdate` (o que a tarefa roda): lê o `pedido.json`; baixa
  `Cofre-Setup-<tag>.exe` + `.sha256` **dessa tag** com o token para `ProgramData\Domus\Cofre\downloads`
  (apagando qualquer sobra antes); confere o SHA256; roda `/VERYSILENT /SUPPRESSMSGBOXES /NORESTART
  /NOTRAY /RESULTFILE=<arq> /LOG=<logs\update-<tag>.log>`; grava o `resultado.json` (`ok|erro`,
  versão, motivo, quando); **apaga o download em qualquer caso** (`finally`); reabre a bandeja na sessão
  de quem está logado pela tarefa `\Domus\Cofre\Bandeja` (grupo Usuários, interativa).
- O instalador (I2) passa a criar e atualizar `\Domus\Cofre\Atualizar` (SYSTEM, sob demanda, limite de
  30 min) e `\Domus\Cofre\Bandeja`, com a ACE da conta do serviço na primeira. O desinstalador as remove.
- Tela opcional do token no instalador ("Atualizar pelo app": colar o token; link para criar um com o
  escopo certo). O `atualizacao.properties` é gravado com a ACL de `dados`.

**Bandeja**
- Item **Atualizar para vX.Y.Z** quando o `GET /api/sistema/atualizacao` (a cada 30 min, e ao abrir o
  menu se o último resultado tiver mais de 30 min) disser que há versão nova. Ele abre o Cofre no
  navegador, no aviso de atualização, para mostrar as notas e confirmar lá. A bandeja não dispara a
  atualização sozinha.
- Durante a atualização, o cabeçalho mostra "atualizando…" e o ícone fica cinza.

**Front**
- Linha no pé da barra lateral (e no "Mais" do celular, quando a M3 do PWA existir): "vX.Y.Z disponível ·
  Ver". **Ver** abre um painel com a versão atual → nova, as notas e **Atualizar**.
- Durante a atualização: "Atualizando o Cofre… volta em instantes", com o `/api/health` consultado a
  cada 3 s; quando a versão mudar, recarrega (ou mostra o "Nova versão disponível · Recarregar" do PWA,
  se a M1 já existir).
- Falha: o motivo e "A versão anterior continua no ar".
- `check: "sem-token"` ou `"token-recusado"`: só no painel "Sobre" dos Ajustes, nunca como aviso
  insistente, com o caminho do arquivo e o link do `docs/operacao.md`.

**Docs**
- `docs/operacao.md`: atualizar pelo app, criar e trocar o token, o que acontece quando ele vence,
  logs (`logs\update-*.log`, `atualizacao\resultado.json`), ensaio sem publicar release
  (`cofre.update.api-base-url` apontando para um arquivo ou servidor local; `-InstallerPath`).

**Testes**
- Back (fluxo, com um **GitHub falso**: servidor HTTP local como o `FakePluggy`, e um `UpdateLauncher`
  falso que grava o que receberia): sem versão nova; com versão nova e notas juntas; release sem o
  instalador anexado é ignorada; pré-release é ignorada; 401 vira `token-recusado`; timeout vira
  `indisponivel` e não 500; o cache de 6 h com `Clock` fixo; `POST` com versão errada → 409; `POST` duas
  vezes → 409; `pedido.json` velho vira `falhou`; o `resultado.json` lido na subida.
- Pester: `Invoke-DomusAppUpdate` com o instalador falso (um `.cmd` que grava `ok` ou `erro` no
  `RESULTFILE`): SHA256 errado não roda nada; download apagado no sucesso e na falha; `resultado.json`
  gravado nos dois casos.
- Front (Vitest): a linha de aviso e o painel (com e sem notas, estado atualizando e falhou).
- **Ensaio de ponta a ponta** (handoff): duas releases que já tragam a I3 (ou um `releases.json`
  local no ensaio paralelo), atualização pelo desktop e pelo celular (se o PWA já estiver no ar), falha
  simulada com a volta, e `ProgramData\Domus\Cofre\downloads` vazia no fim.

## Fora do escopo
Atualizar sozinho de madrugada (decisão 4 do README do plano); canal de pré-release; atualizar a partir de um
jar local (o desenvolvimento usa `deploy\update.ps1`).

## Checklist
- [x] disparo da tarefa pela conta do serviço verificado (ou plano B registrado)
- [x] token fino verificado; validade registrada
- [x] `GET`/`POST /api/sistema/atualizacao` com GitHub falso nos testes
- [x] `Invoke-DomusAppUpdate` + tarefas `\Domus\Cofre\Atualizar` e `\Domus\Cofre\Bandeja` no instalador
- [x] tela opcional do token no instalador
- [x] item na bandeja; aviso e painel no front
- [x] `docs/operacao.md` (atualizar pelo app, token)
- [x] ensaio de ponta a ponta no handoff

## Critério de pronto
- Com uma release nova publicada (instalador anexado), o Cofre mostra "vX.Y.Z disponível" no desktop e
  na bandeja em até 6 h (ou logo depois de reiniciar o serviço). **Atualizar** deixa o Cofre na versão
  nova em ~1 min, com o banco intacto.
- Com o instalador forçado a falhar, a versão anterior continua no ar e o app mostra o motivo.
- Depois de qualquer atualização, `ProgramData\Domus\Cofre\downloads` está vazia e `Program Files\Domus\Cofre\versoes`
  tem no máximo 2 pastas.
- Sem token, nada quebra: o painel "Sobre" diz como configurar.
- CI verde.

## Handoff

**Feito**
- **Back** (`boot`; domínio em TDD): `domain.update` (`AppVersion`, `Release`, `ReleaseNotes` com as notas
  do release-please limpas e em português, `ReleaseSelection` com a oferta e as releases ainda sem o
  instalador, `UpdateRequest`, `UpdateResult`, `UpdateProgress`); `application.update` (ports
  `ReleaseCatalog`, `UpdateLauncher`, `UpdateStateStore`, `UpdateSettings`, `BackgroundWork`; casos de
  uso `CheckForUpdateUseCase`, com o cache de 6 h, 5 min na falha e com release sem instalador, e
  `RequestUpdateUseCase`); `infra.update` (`GitHubReleaseCatalog` com `java.net.http` e o token relido a
  cada consulta, `SchtasksUpdateLauncher`, `FileUpdateStateStore`, `SyncBackgroundWork` sobre o novo
  `SyncConnectionUseCase.awaitIdle`); `web.update` (`GET`/`POST /api/sistema/atualizacao`).
  `cofre.update.*` no `cofre.yml`, desligado no desenvolvimento. O desligamento do serviço espera a
  sincronização agendada (`spring.task.scheduling.shutdown`).
- **Front**: `UpdateStore` (consulta ao abrir e a cada 30 min; a cada 3 s durante a atualização; recarrega
  quando a versão muda e avisa "Cofre atualizado para a vX.Y.Z"), `UpdateNotice` no pé da barra lateral,
  `UpdatePanel` (atual → nova, notas, Atualizar, atualizando, falhou), `?atualizacao=1` abre o painel
  (consumido), página **Sobre** em Ajustes (versão, a consulta, o token ausente ou recusado com o
  caminho e o link, o último resultado).
- **Motor** (`deploy/`): manifesto com `atualizacao` (`repositorio`, `api`, `tela`) e os marcadores
  `{atualizacao}`, `{tarefaAtualizar}`, `{repositorio}` e `{nome}`; tarefas `Register-DomusTasks` /
  `Unregister-DomusTasks` (SYSTEM e Usuários, ACE `GRGX` para o serviço pelo COM, `Add-DomusTaskAce`
  pura), chamadas no Install, no Update e no Uninstall; `Invoke-DomusAppUpdate` (`setup.ps1 -Mode
  AppUpdate`, `-InstallerPath` para o ensaio): pedido → token → release da tag → download sem o token no
  endereço assinado → SHA256 → instalador silencioso → `resultado.json` → `downloads` apagada → bandeja;
  o registro (`apps\<id>.json`) diz à bandeja a API e a tela; `Check` devolve `hastoken`;
  `AppRepository` nos `#define`.
- **Instalador**: tela opcional "Atualizar pelo app" (token mascarado, link para criar, "vazio mantém o
  atual"), gravado em `<dados>\atualizacao.properties` depois de instalar.
- **Bandeja**: "Atualizar para vX.Y.Z…" (abre o app no aviso) e "atualizando…" com o ícone cinza.
- **Testes**: back 790 (eram 743; 27 de domínio, 18 de fluxo com o `FakeGitHub`, 7 de infra), front 120
  (eram 107), Pester 137 (eram 112; 5 de ACL pulam sem administrador).
- **Docs**: `docs/operacao.md` (atualizar pelo app, o token, logs, ensaio sem release), ADR-0025 (item 8),
  `CLAUDE.md` (dados pessoais), `README.md` (endpoints).
- `/code-review`: 9 achados, todos corrigidos (falha que não limpava, aviso de atualizado que se perdia,
  `schtasks` sem prazo, a tarefa SYSTEM seguindo junção na pasta do serviço, sincronização cortada pela
  parada, cache de 6 h com a release ainda sem instalador, testes lendo o estado da máquina, o prefixo do
  instalador em dois lugares, o `?atualizacao=1` reabrindo o painel).
- **Ensaio paralelo** (2026-10-15, com a real 1.1.0 no ar): instaladores 1.2.0 e 1.2.1 montados da
  branch (versão do `pom` trocada só no build; o 1.2.0 com um `config\cofre.yml` apontando para um GitHub
  falso local na 8099) e a tarefa do ensaio com `-InstallerPath`. Ver o critério abaixo.
- **Passo 2** (o token): fino, só `financas`, `Contents: Read-only`, **sem expiração** (o GitHub
  aceitou). Pelo próprio motor: a lista de releases, a v1.1.0 com o `.exe` e o `.sha256`, o download de
  73,5 MB em 3 s pelo 302 para `release-assets.githubusercontent.com` e o SHA256 conferido. O back de
  desenvolvimento com o token: `check: OK` contra o GitHub de verdade.

**Critério de pronto, verificado**
- **Aviso** (ensaio, GitHub falso): `available: 1.2.1` com as notas, no app (`v1.2.1 disponível · Ver`
  e o painel). O GitHub falso recebeu 3 consultas na sessão toda (o cache de 6 h). O item da bandeja não
  foi olhado no ensaio → #54.
- **Atualizar**: 1.2.0 → 1.2.1 em **16 s** do toque ao resultado; a tela recarregou sozinha com "Cofre
  atualizado para a v1.2.1"; `integrity=ok` pelo jar da versão nova; a bandeja do ensaio reaberta na
  sessão do usuário pela tarefa `Bandeja`.
- **Falha forçada** (`-SimulateFailure` na tarefa): a 1.2.1 sobe, falha, o banco de antes volta e a
  1.2.0 fica no ar; o painel mostrou "A atualização não deu certo. A versão 1.2.1 não subiu; voltou para
  a 1.2.0, com o banco de antes. A versão anterior continua no ar."; o `resultado.json` com o `pedidoEm`
  do pedido.
- **Disco**: `downloads` vazia depois da falha e do sucesso; `versoes` com `v1.2.0` depois da falha e com
  `v1.2.0` e `v1.2.1` depois do sucesso.
- **Sem token**: o teste de fluxo `withoutTheTokenFileItDoesNotEvenAsk` e o Vitest do Sobre (o caminho
  do arquivo e o link); a barra lateral não mostra nada. O desenvolvimento, sem a consulta ligada, diz
  `DISABLED`.
- **Desinstalar o ensaio**: as tarefas e a pasta `\Domus\Cofre` do Agendador saíram; a real (1.1.0, o
  `serve` da 7320, a bandeja) intacta.
- CI verde no PR.
- Com releases de verdade (1.2.0 → 1.2.1, ambas com a I3), depois do merge → #54.
- **Ponta a ponta real** (2026-10-18, #54): a 1.2.0 da release instalada na real em 2026-10-15 (tarefas
  `Atualizar` e `Bandeja` criadas), e a atualização pedida pelo app para a **1.3.0** da release (em vez
  de uma 1.2.1 só para o teste). A tarefa baixou o instalador e terminou com `ok=True`; do pedido
  (12:38:53) à versão nova no ar, ~30 s. `verificar-banco` pelo jar da 1.3.0: a cópia de
  `antes-de-atualizar\…-v1.2.0` e o banco no ar, ambos `integrity=ok`, com 352 e 364 transações (as 12 a
  mais vieram da sincronização depois da subida). `downloads` vazia; `versoes` com `v1.2.0` e
  `v1.3.0` (a `v1.1.0` removida). O aviso foi visto no app; **o item "Atualizar para vX.Y.Z…" da bandeja
  não foi olhado**, nem no ensaio nem na real.

**Decisões**
- **Estado em arquivos, lido a cada consulta**: o pedido de uma versão igual ou abaixo da que está no ar
  está resolvido. A fase pedia "na subida, lê o resultado e apaga o pedido", mas a tarefa grava o
  resultado *depois* que o serviço volta; o pedido não é apagado (é ele que diz se ainda está
  atualizando). ADR-0025, item 8.
- **O resultado repete o `pedidoEm` do pedido** (é o que liga os dois), e a tarefa grava o
  `resultado.json` (JSON), não o `ok|...` do Inno.
- **API em inglês** (`current`, `available`, `notes`, `check`, `state`, `reason`, `last`, `tokenFile`;
  `POST {version}`), como o resto da API (ADR-0020); a fase as escreveu em português. Os arquivos com o
  motor (`pedido.json`, `resultado.json`) ficam em português, como o `install.json`.
- `check: DISABLED` a mais, para o desenvolvimento (e os testes) não fingirem uma consulta.
- **O pedido só traz a versão**: o repositório vem do manifesto em `Program Files`, o token de `dados`;
  a tarefa SYSTEM não segue junção nem link na pasta `atualizacao` (do serviço) e grava o resultado do
  instalador em `downloads` (só administradores).
- **Página "Sobre"** nova em Ajustes (a fase supunha um painel que não existia).
- **Tarefas por app e por ensaio**: `\Domus\<App>\Atualizar` e `Bandeja`, com `-<serviço>` no ensaio. O
  desinstalador remove só as que apontam para a pasta dele.
- **O POST espera a sincronização dentro da requisição** (até 2 min; o front mostra "Preparando…"), e o
  desligamento do serviço também espera a sincronização agendada (20 s, dentro do `stoptimeout` de 30 s).
- **A tela do token grava pelo Inno** (`SaveStringToFile` em `dados`, que herda a ACL), e não pelo motor:
  passar o token na linha de comando o deixaria visível na lista de processos.
- O motor não tem URL da API configurável (o ensaio usa `-InstallerPath`; o back usa
  `cofre.update.api-base-url`).

**Pegadinhas**
- **O Bash do Claude Code troca `\a` por BEL (0x07)** mesmo dentro de heredoc com aspas e de string
  Python: `\atualizacao` virou BEL + "tualizacao" no `.iss`. Escreva scripts com caminhos Windows pelo
  Write (arquivo) e confira bytes de controle depois (o Pester só confere `deploy/`).
- O `Invoke-RestMethod` do 5.1 decodifica JSON sem `charset` como ISO-8859-1 (acentos quebrados na tela);
  os bytes estão certos. A bandeja lê com `Encoding.UTF8` explícito.
- `mvn` no PowerShell 5.1 com `$ErrorActionPreference = 'Stop'`: o aviso do Java no stderr vira erro e
  para o script. Rode por `cmd /c "mvn ... 2>&1"`.
- Sem elevação, a tarefa SYSTEM `Atualizar` não aparece no `Get-ScheduledTask` (o descritor só dá
  leitura ao SYSTEM, aos administradores e ao serviço); a `Bandeja` aparece.
- `Set-ScheduledTask` (o `-InstallerPath` do ensaio) manteve a ACE do serviço no descritor.
- O endereço assinado das releases hoje aceita o `Authorization`; o motor não depende disso.
- Depois do ensaio, o `back/target/financas.jar` fica na versão do ensaio (1.2.1): rode o `mvn package`
  de novo antes de usar o jar de desenvolvimento.
- Um `update-vX.Y.Z.log` por versão: a segunda tentativa da mesma versão sobrescreve o da primeira; o
  log da tarefa (`instalador\*-appupdate.log`) tem as duas.

**Pendências descobertas**
- Ponta a ponta com releases de verdade e o item da bandeja olhado. → [#54](https://github.com/Arthur-Luciani/financas/issues/54) (feito na real em 2026-10-18, 1.2.0 → 1.3.0; o item da bandeja ficou sem olhar, por decisão do usuário)
- A linha do aviso no "Mais" do celular. → [#28](https://github.com/Arthur-Luciani/financas/issues/28) (comentário com o que reaproveitar)
- URL da API do GitHub configurável no motor, para ensaiar o download sem release. → descartada (o
  `-InstallerPath` cobre o ensaio, e o download real foi verificado com o token no passo 2).
