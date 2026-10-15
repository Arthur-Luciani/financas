---
fase: I3
issue: 26
status: nao-iniciada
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
- [ ] disparo da tarefa pela conta do serviço verificado (ou plano B registrado)
- [ ] token fino verificado; validade registrada
- [ ] `GET`/`POST /api/sistema/atualizacao` com GitHub falso nos testes
- [ ] `Invoke-DomusAppUpdate` + tarefas `\Domus\Cofre\Atualizar` e `\Domus\Cofre\Bandeja` no instalador
- [ ] tela opcional do token no instalador
- [ ] item na bandeja; aviso e painel no front
- [ ] `docs/operacao.md` (atualizar pelo app, token)
- [ ] ensaio de ponta a ponta no handoff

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
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Pendências descobertas**
- 
