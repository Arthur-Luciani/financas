---
fase: I2
issue: 25
status: em-andamento
pr: 21
depende: [I1]
---

# I2 — Instalador e bandeja

## Objetivo
Instalar e atualizar o Cofre é rodar o `Cofre-Setup-vX.Y.Z.exe` da GitHub Release. Ele cuida do
serviço, das pastas, da cópia de `~/.financas` e do `tailscale serve`. Um ícone perto do relógio mostra
o estado e dá os atalhos, com o tamanho certo no notebook e no monitor de 27". Decisões:
[ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md), itens 5 a 7 e 10.

## Antes de começar
1. Ler o handoff da I1 e o `docs/operacao.md`.
2. **Diagnosticar o tamanho da bandeja do Stemma** (só leitura, 10 min): anotar a escala de cada tela
   (Configurações → Sistema → Tela) e qual é a principal. Abrir o menu do Stemma e a janela do QR no
   notebook e no monitor e registrar no handoff. A hipótese do ADR-0025 (o WinForms monta tudo na
   escala do monitor principal) explica "grande no monitor" se o notebook for a
   principal com escala maior. Se não for isso, revisar a decisão do item 7 antes de escrever a bandeja.
3. **Protótipo do menu nativo** (um `.cs` de 50 linhas, fora do repositório): `NotifyIcon` com
   `ContextMenu` e o manifesto PerMonitorV2, aberto no notebook e no monitor. Conferir que o tamanho
   acompanha a tela e se o tema escuro pega com o `SetPreferredAppMode`. Se não ficar bom, usar o
   fallback do item 7 (menu desenhado com escala calculada a cada abertura).
4. Ler, no repositório `stemma`: `installer/stemma.iss`, `installer/build.ps1`,
   `installer/tray/StemmaTray.cs` e a seção "Portas" do `docs/operacao.md`.

## Escopo

**Instalador** (`installer/domus.iss`, Inno Setup 6.3+; padrão do Domus: nome, `AppId`, ícone, porta e
pastas vêm do `deploy/app.json`, por `#define` gerado no build)
- Sem lógica: telas + chamadas ao motor (`setup.ps1`) lendo `##STAGE`/`##PROGRESS`/`##RESULT`/`##ERROR`
  com `ExecAndLogOutput`. `PrivilegesRequired=admin`, `DefaultDirName={autopf}\Domus\<App>`, `AppId` fixo.
- O **usuário original** (quem abriu o `.exe`) vai para o motor, que acha o `~/.financas` dele. Se a
  pasta não existir, uma tela pergunta onde está o Cofre atual (ou "começar vazio").
- Telas: boas-vindas → (só na primeira instalação) dados encontrados em `~/.financas` → (só se houver o
  que fazer) Tailscale → **Pronto para instalar** (endereço local e do celular, espaço necessário e livre,
  versão atual → nova numa atualização) → progresso em etapas numeradas → fim com **Abrir o Cofre** e o
  aviso sobre `~/.financas/antes-da-instalacao/`.
- **Porta**: `Test-DomusPort` (I1) antes de qualquer outra tela. Se a 7320 estiver ocupada, o
  instalador para e diz qual processo a usa; não há tela de porta.
- **Tailscale** (padrão do Domus, decisão do usuário: todo instalador verifica e instala; motor:
  `Get-DomusTailscaleState`, `Install-DomusTailscale`, `Enable-DomusTailscaleServe`, portados do
  Stemma):
  - não instalado → o botão **Instalar** baixa o MSI oficial (versão e SHA256 fixados no módulo, num só
    lugar para todos os apps), confere o SHA256, instala em silêncio e apaga o MSI;
  - não logado → **Entrar** roda `tailscale up` e abre a autenticação no navegador; **Verificar de novo**;
  - sem HTTPS no tailnet → **Abrir o painel** (DNS → *HTTPS Certificates*) e **Verificar de novo**;
  - tudo pronto → `tailscale serve --bg --https=7320 http://127.0.0.1:7320` (o mesmo
  número, ADR-0025, item 11), só se a 7320 do tailnet estiver livre ou já apontar para o Cofre
  (`tailscale serve status --json`). Grava `serveByInstaller` no `install.json` e o endereço no
  registro do Domus.
  - A tela só aparece quando há o que fazer, e sempre tem **Continuar sem o celular**.
  - O desinstalador nunca remove o Tailscale.
- O mesmo `.exe` **atualiza** (detecta `install.json` + serviço) pelo `Update-DomusVersion` da I1, com a
  volta automática. `/SIMULATEFAILURE`, `/ROOT=`, `/DATAROOT=`, `/SERVICEID=`, `/PORT=`, `/SKIPTAILSCALE`,
  `/NOTRAY`, `/RESULTFILE=` (este último a I3 usa).
- **Desinstalador**: para e remove o serviço, desliga o `serve` só se ele ainda aponta para esta porta e
  foi o instalador que ligou, remove atalhos, a bandeja do login e `Program Files\Domus\Cofre`. Pergunta se
  apaga `ProgramData\Domus\Cofre` (padrão: não).
- `EstimatedSize` real em "Adicionar ou remover programas".
- Direito de **iniciar e parar** o serviço para os usuários interativos (`sc sdset`, ACE `RPWP` para
  `IU`, preservando o resto do descritor). Nada de `DC` (mudar a configuração).
- Menu Iniciar: **Cofre** (abre o navegador e põe o ícone na bandeja, se não estiver). Login: a bandeja
  abre para todos os usuários (`HKLM\...\Run`).

**Bandeja** (`installer/tray/DomusTray.cs` + `Domus.manifest`; porte do Stemma com as mudanças do ADR;
padrão do Domus: o mesmo código, compilado como `Cofre.exe` com o nome e o ícone do manifesto)
- C# 5, compilado no `installer/build.ps1` com o `csc` do .NET Framework 4. Manifesto PerMonitorV2 e
  Common Controls 6.
- **Menu nativo** (`NotifyIcon.ContextMenu`): cabeçalho com o estado ("Cofre · no ar · v1.2.0" /
  "parado" / "iniciando"), **Abrir o Cofre** (padrão, negrito), **Abrir no celular…**, separador,
  **Parar o Cofre** / **Iniciar o Cofre**, **Sair (o Cofre continua no ar)**. Na I3 entra
  **Atualizar para vX.Y.Z**.
- Tema: segue o do Windows (`SetPreferredAppMode(AllowDark)` + `FlushMenuThemes`, `uxtheme` ordinais
  135/136). Se a chamada falhar, fica o menu claro do sistema, sem erro.
- Ícone: `.ico` com 16/20/24/32/40/48/64 px (gerado de um SVG da fechadura, como os do PWA), carregado
  com `LoadIconWithScaleDown` no tamanho da DPI do monitor da bandeja. Versão cinza para "parado".
- Estado: `/api/health` local a cada 5 s, com timeout curto. Uma exceção nunca derruba o ícone.
- **Sem janelas próprias.** Mensagens rápidas (falhou ao parar, por exemplo) vão no balão do
  `NotifyIcon`, que o Windows desenha.
- Parar e Iniciar pelo `ServiceController` direto (o direito vem do instalador), sem UAC. Iniciar
  espera o `/api/health`.
- Lê só o seu registro em `ProgramData\Domus\apps\<id>.json` (nome, serviço, porta, endereço do
  tailnet) e o `/api/health`. Nada no código cita o Cofre. É a base do hub do Domus, se vier (README,
  "Mapeado, com gatilho").

**Front: página `/celular`**
- Rota `celular` (fora da navegação principal; o link fica em "Mais"/Ajustes): o QR do endereço do
  Tailscale (`https://<pc>.<tailnet>.ts.net:7320`), o endereço em texto copiável e a dica "No Chrome,
  ⋮ → Instalar app". Sem Tailscale, explica que o Cofre abre só neste PC.
- O endereço vem de `GET /api/sistema/acesso` (`boot`), lido de propriedades que o serviço recebe do
  motor (`cofre.acesso.tailnet-url`). O serviço não lê o `install.json`, para não depender da
  pasta do instalador.
- QR em SVG por uma biblioteca pequena (avaliar `uqr`, a mesma do Stemma), sem chamada externa. Escala
  com a tela, legível de um celular a 30–40 cm.

**Release** (`.github/workflows/release.yml`)
- Job `installer` (`windows-latest`) depois do `package`: baixa o jar da release, `build-runtime.ps1`,
  `package.ps1`, compila a bandeja e o `.iss`, confere o tamanho (reprova acima de 120 MB) e anexa
  `Cofre-Setup-vX.Y.Z.exe` + `.sha256`.
- O jar continua anexado (é o que o desenvolvimento e o servidor caseiro usam).
- O job Windows do `ci.yml` (I1) passa a compilar também o instalador com um pacote de teste.

**Limpeza do repositório**
- Saem o `subir-financas.bat` e o `migrar-do-app-antigo.bat` (a migração já foi feita; o
  `MigrateFromV0Runner` fica).
- `CLAUDE.md`: comandos (o Cofre instalado na 7320; o back de dev continua na 8081), a seção "Dados pessoais" (os dados
  reais em `C:\ProgramData\Domus\Cofre\dados`, o token da I3 no mesmo lugar), `docs/operacao.md` na tabela
  "Onde está cada coisa".
- `README.md`: instalar pelo `.exe`; o resto aponta para o `docs/operacao.md`.
- `docs/plan/README.md` da raiz: uma linha para este plano.

**Docs**
- `docs/operacao.md` completo, no molde do do Stemma: instalar, atualizar, bandeja, parar e iniciar,
  desinstalar, portas (a tabela do Domus: 7320 do Cofre, 7321 da demo, 7329 do ensaio, o mesmo número no tailnet; o
  desenvolvimento nas portas de sempre; como conferir exclusões do Windows), espaço em disco (o
  orçamento do README do plano e como conferir), layout, logs e diagnóstico, energia ("nunca suspender
  na tomada", vindo da M2 do PWA), voltar versão, ensaio paralelo, apêndice dos scripts.

**Testes**
- Pester: `Get-DomusTailscaleState` e a decisão do `serve` com saídas gravadas do
  `tailscale status --json` e do `serve status --json` (7320 livre, 7320 já do Cofre, 7320 de outro
  app → não liga e avisa; a 443 do Stemma nunca é tocada; sem Tailscale → oferece instalar; o SHA256
  errado do MSI não instala nada); o `.iss` gerado a partir do manifesto;
  o desinstalador só desliga o `serve` que aponta para a porta dele; o descritor do serviço ganha só
  `RPWP` para `IU` (função pura sobre a string SDDL).
- Front (Vitest): a página `/celular` com e sem endereço do Tailscale.
- Back: `GET /api/sistema/acesso` em teste de fluxo.
- CI compila o `.iss` e a bandeja (erro de compilação reprova).
- **Ensaio manual** (handoff): instalação paralela do zero; atualização com o Cofre no ar; falha
  simulada; desinstalar o ensaio sem tocar na real nem na 443 do Stemma; instalação real por cima da da
  I1; **bandeja no notebook e no monitor de 27"**, com o tamanho igual ao do menu do próprio Windows
  (comparar com o menu do ícone do Tailscale, em prints sem dados); `/celular` no navegador nas duas
  telas; o QR lido pelo celular.

## Fora do escopo
Atualizar pelo app e o item da bandeja para isso (I3); atualizar o Tailscale (é dele); assinatura de código;
atalho da demo (vem com a D1 do ADR-0024).

## Checklist
- [ ] diagnóstico do tamanho da bandeja do Stemma e protótipo do menu nativo registrados (no ensaio, decisão do usuário: só o notebook estava conectado)
- [x] `installer/domus.iss` lendo o manifesto (instalar, atualizar, desinstalar, ensaio paralelo)
- [x] registro do Domus gravado e apagado pelo instalador
- [x] Tailscale verificado e instalado se faltar (MSI fixado), login, HTTPS, `serve` sem tomar a porta de outro app
- [x] direito de iniciar/parar para `IU`
- [x] bandeja com menu nativo, ícone por DPI, sem janelas próprias
- [x] página `/celular` + `GET /api/sistema/acesso`
- [x] job `installer` no `release.yml`; instalador compilado no CI
- [x] `subir-financas.bat` fora; `CLAUDE.md`, `README.md`, `docs/plan/README.md`
- [x] `docs/operacao.md` completo
- [ ] ensaio manual completo no handoff

## Critério de pronto
- Uma release de teste (ou o `.exe` montado pelo CI) instala do zero numa pasta de ensaio e, na
  instalação real, atualiza a da I1 sem perder nada. O `/api/health` mostra a versão nova.
- Com `/SIMULATEFAILURE`, a versão anterior volta e o instalador diz por quê.
- A bandeja mostra o estado certo, para e inicia sem UAC, e o menu tem o mesmo tamanho físico do menu
  do Tailscale no notebook e no monitor de 27".
- "Abrir no celular…" mostra o QR no navegador, e o celular abre o Cofre por ele.
- O desinstalador do ensaio não derruba a instalação real nem a 443 do Stemma.
- CI verde.

## Handoff

**Feito** (parcial: o código está pronto e no CI; falta o ensaio no PC)
- Motor (`deploy/DomusDeploy.psm1`, `setup.ps1`): Tailscale portado do Stemma com nomes `Domus`
  (`ConvertFrom-DomusTailscaleStatus`, `Get-DomusTailscaleState`, `Install-DomusTailscale` com o MSI
  1.102.4 e o SHA256 fixados e conferidos, `ConvertFrom-DomusServeStatus`, `Get-DomusServePortState`,
  `Connect-DomusTailscale`, `Disable-DomusTailscaleServe`, `Test-DomusTailscaleUnattended`); direito de
  iniciar/parar (`Add-DomusStartStopAce`, função pura sobre a SDDL, e `Grant-DomusStartStop`);
  `New-DomusInnoDefines`; `Get-DomusFolderSizeKb`; `Get-DomusFirstInstallSource` e `-SourceDir`/`-SkipData`
  na primeira cópia; o endereço do tailnet (marcador `{tailnet}`) no XML do serviço, no `install.json`
  (`tailnet`, `serveByInstaller`) e no registro (`url`, `tailnet`); a atualização recusa versão mais
  velha e liga o celular de uma instalação que ainda não tinha (a da I1); `Get-DomusLayout -FromInstallInfo`
  (o desinstalador só sabe a raiz); `Uninstall -KeepRoot`. `setup.ps1`: `Check` com Tailscale, dados de
  origem e `hasdata`; modos `Tailscale` (leve) e `TailscaleInstall`. 99 testes Pester.
- Manifesto: `appId` (GUID fixo do Inno), `icone` (`deploy/app.ico`, 16 a 256 px, gerado do favicon pelo
  `installer/gen-icon.mjs`), `--cofre.acesso.tailnet-url={tailnet}`.
- Instalador `installer/domus.iss` + `installer/build.ps1` + `installer/get-inno.ps1` (Inno 6.7.3 fixado
  por SHA256 se faltar). Telas, linha de comando, desinstalador, `EstimatedSize`, Menu Iniciar e
  `HKLM\...\Run` como no escopo. Instalador de 73,5 MB.
- Bandeja `installer/tray/DomusTray.cs` + `Domus.manifest`: menu nativo, ícone pela DPI do monitor da
  barra de tarefas (`LoadIconWithScaleDown` do recurso do próprio `.exe`), cinza quando parado, health a
  cada 5 s fora da thread da tela, parar/iniciar pelo `ServiceController`, avisos no balão. Compilada e
  conferida de pé contra o registro real (32 MB de memória); o menu ainda não foi olhado nas telas.
- Back: `GET /api/sistema/acesso` (`boot.application.access`, `infra.access`, `web.access`), com dois
  testes de fluxo e o teste do caso de uso. Front: página `/celular` (QR pelo `encode` do `uqr@0.1.3`,
  desenhado em SVG no template), link em Ajustes, 4 testes Vitest.
- CI: o job Windows compila a bandeja e o instalador e guarda o `.exe` por 7 dias. Release: job
  `installer` (jar da release conferido, runtime, fumaça, `.exe` + `.sha256`).
- Limpeza: saíram `subir-financas.bat` e `migrar-do-app-antigo.bat`; `CLAUDE.md`, `README.md`,
  `docs/dominio.md`, `docs/plan/README.md` (linha do plano), `docs/operacao.md` completo, ADR-0025 (item 3).
- `/code-review`: 10 achados, todos corrigidos (instalação nova que falha agora se desinstala sozinha;
  pasta escolhida sem banco é erro; login e Unattended Mode do Tailscale como o usuário original;
  ordem permissões → Tailscale na atualização; `/celular` com erro e endereço local corretos; `hasdata`
  tolerante; modo leve na tela do Tailscale).

**Critério de pronto, verificado**
- CI verde no PR #21 (job Windows compilando bandeja e instalador). `mvn clean install` local verde
  (743 do back, 107 do front); Pester 99 (5 de ACL pulam sem administrador).
- **Pendente (ensaio no PC, com o usuário):** instalação do zero no ensaio e atualização da real; a volta
  com `/SIMULATEFAILURE`; a bandeja (estado, parar/iniciar sem UAC, tamanho do menu igual ao do
  Tailscale no notebook e no monitor de 27"); o QR lido pelo celular; o desinstalador do ensaio sem
  derrubar a real nem a 443 do Stemma. Junto, o diagnóstico da bandeja do Stemma e a conferência do menu
  nativo (passos 2 e 3 de "Antes de começar"), adiados para o ensaio por decisão do usuário (só o
  notebook estava conectado).

**Decisões**
- A bandeja fica na raiz (`Program Files\Domus\Cofre\Cofre.exe`), não em `setup\`: o WinSW já é
  `setup\cofre.exe` (nome do serviço da I1) e o Windows não distingue maiúsculas. O `{app}` do Inno é a
  raiz. ADR-0025, item 3, atualizado.
- **Unattended Mode do Tailscale** (decisão do usuário): com o celular ligado, o instalador roda
  `tailscale set --unattended` como o usuário original e avisa na tela "Pronto". Sem isso, depois de um
  reinício o serviço sobe sem login, mas o Tailscale fica desconectado e o celular não alcança o Cofre.
  Vale para todo o Tailscale do PC. No PC estava desligado.
- O login do Tailscale é feito pelo instalador como o usuário original (`ExecAsOriginalUser` +
  `ShellExecAsOriginalUser` para o link), e não pelo motor elevado; se não conectar, a mensagem leva ao
  ícone do Tailscale. Por isso o `Start-DomusTailscaleLogin` saiu do motor.
- A versão e o WinSW vão para o `{tmp}` do instalador; o motor copia para `versoes\` e `setup\`. Nada do
  payload fica no disco depois.
- Instalação nova que não sobe: o motor tira o serviço e o `serve`, e o instalador roda o próprio
  desinstalador em silêncio (os dados copiados ficam).
- Mesma versão ou versão mais velha: o instalador recusa logo na abertura (o motor também recusa a mais
  velha). Voltar é o `-Mode Rollback`.
- Ícone `.ico` com DIB de 32 bits até 64 px e PNG só no de 256: o `System.Drawing` do .NET Framework
  (a bandeja) não lê PNG nos tamanhos pequenos.
- Pendência da I1 ("uma atualização que falhou ocupa um dos 3 backups"): mantido como está; o backup da
  tentativa é uma cópia válida do banco de antes.

**Pegadinhas**
- `powershell -File`: no 5.1, o `$PSScriptRoot` chega vazio no valor padrão de um parâmetro. O
  `setup.ps1` da I1 só funcionava por `&` (os atalhos); o Inno chama por `-File`. Corrigido (o padrão do
  `-Manifest` é resolvido no corpo).
- `[IO.File]::Exists` não lança em acesso negado (devolve `false`); o `Test-Path -ErrorAction Stop` lança.
- O prettier do front não tem configuração: rodar reformata arquivos inteiros. Não rodar.
- `Set-Content -Encoding UTF8` do 5.1 grava BOM (ruim num `.md`).
- O `tailscale up` sem flags é recusado quando as preferências não são as padrão (no PC: `RouteAll`).

**Pendências descobertas**
- O ensaio completo (acima) e, se ele mostrar algo, as correções num PR `fix:`. → [#25](https://github.com/Arthur-Luciani/financas/issues/25).
- O PR #20 (release-please 1.1.0) fica segurado até o ensaio passar: é a primeira release com o
  instalador. → [#25](https://github.com/Arthur-Luciani/financas/issues/25).
