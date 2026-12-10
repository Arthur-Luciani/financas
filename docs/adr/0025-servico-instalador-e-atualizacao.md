---
status: aceito
---

# ADR-0025: O Cofre como serviço do Windows, com instalador, bandeja e atualização pelo app

## Status
Aceito (2026-10-13; decisões confirmadas com o usuário, aplicado a partir da I1 em 2026-10-14). Plano em [docs/plan/instalacao/](../plan/instalacao/README.md) (fases I1 a I3).
Não muda o domínio. O [ADR-0054](0054-ollama-ligado-pela-bandeja.md) completa o item 7 (a bandeja): o manifesto pode declarar um programa companheiro, que o menu mostra e liga. Substitui o item 4 do ADR-0023 (tarefa agendada) e tira do item 6 dele o instalador,
a bandeja e a atualização pelo app. Completa o ADR-0022 (a release com o jar). É também a primeira aplicação do **Domus**, o padrão
comum dos apps pessoais do usuário (item 11): o que vale para todo app está marcado assim e vai para o
repositório do padrão quando o segundo app (o Stemma) migrar.

## Contexto
Hoje o Cofre sobe pelo `subir-financas.bat`: o `java` de um JDK num caminho fixo
(`C:\Users\Dell\.jdks\temurin-25.0.2`), o jar de `back/target`, janela de console aberta, banco e
credenciais em `~/.financas`. Os planos em aberto dependem de como ele roda:
- o do PWA (ADR-0023) precisa do Cofre **sempre no ar** e propunha uma tarefa agendada S4U com um
  `instalar-cofre.bat` (a M2);
- o da demonstração (ADR-0024) abre um segundo processo pelo `demo-cofre.bat`, com o mesmo JDK fixo.

O usuário quer o padrão do **Stemma** (repositório `stemma`, ADRs 0014 e 0015): instalador próprio,
serviço do Windows e ícone na bandeja, e atualização pelo app. Duas coisas do Stemma ele não quer
repetir:
- **espaço em disco**: o cache do uv (17 GB aparentes, 228 mil arquivos), três versões guardadas e
  hardlinks que o Explorer conta várias vezes;
- **a bandeja grande demais no monitor**: o tamanho fica certo no notebook (15") e grande demais no
  monitor (27"). A causa provável: o `StemmaTray.cs` declara DPI por monitor no manifesto, mas o
  WinForms do .NET Framework monta o menu e a janela do QR na escala do monitor principal, e não os
  refaz quando aparecem num monitor com outra escala.

O que é diferente do Stemma:
- **Os dados são financeiros**, com credenciais do Pluggy, num app sem login. O Stemma roda como
  LocalSystem porque o torch precisava da GPU e o ambiente Python pesava no perfil do usuário. O Cofre
  não precisa de nada disso: é um jar e um Java.
- **O repositório `financas` é privado.** A atualização do Stemma consulta a API do GitHub sem
  autenticação e baixa o instalador da Release. Aqui isso não funciona sem uma credencial.
- O banco é pequeno (alguns MB). Nenhuma ferramenta externa, nenhum cache de pacotes.

## Decisões

### 1. Serviço do Windows + ícone na bandeja, como o Stemma
- O Cofre é um **serviço** (`cofre`, "Cofre"), com o **WinSW** (o mesmo do Stemma). Ele sobe com o
  Windows, **sem login** (início automático atrasado), e reinicia se cair (10 s, 30 s, depois a cada
  60 s). Assim o celular (ADR-0023) alcança o Cofre depois de um reinício do Windows Update.
- O WinSW roda o `java.exe` do runtime da versão (item 4) com os caminhos explícitos (item 3), a
  porta, a memória limitada (`-Xmx`, `-XX:+UseSerialGC`; valores medidos na I1), `-Djava.io.tmpdir`,
  `-Duser.language=pt -Duser.country=BR` e o log em arquivo. É o `java.exe`
  e não o `javaw.exe`: o WinSW para o serviço com Ctrl+C, e o Spring encerra com
  `server.shutdown: graceful` (a sincronização em andamento termina ou é desfeita pela transação).
- O **ícone na bandeja** (`Cofre.exe`, compilado do código comum do Domus com o nome e o ícone do app; item 7) abre no login e mostra o estado. Sair fecha só o
  ícone; o Cofre continua no ar.
- Descartado: um app de bandeja **sem** serviço (só no ar depois do login), e a tarefa agendada S4U do
  ADR-0023 (não tem bandeja, nem reinício com espera, nem desinstalação).

### 2. Conta do serviço: conta virtual `NT SERVICE\cofre`
- O serviço roda com a **conta virtual** do próprio serviço. Ela não tem senha e não pede nada na
  instalação, como o LocalSystem. Ela só tem o que recebe explicitamente: modificar
  `C:\ProgramData\Domus\Cofre\dados`, `logs`, `tmp` e `atualizacao`, e ler `C:\Program Files\Domus\Cofre`.
- Uma falha no servidor web, no Jackson ou numa biblioteca nativa (o `sqlite-jdbc`) não vira controle
  da máquina, como viraria com o LocalSystem. Os dados e as credenciais do Pluggy ficam legíveis só
  pelo serviço e pelos administradores, e não por qualquer processo do usuário.
- A conta virtual sai para a internet como a máquina, o que basta para o Pluggy e para o GitHub.
- **Verificado antes de tudo** (primeiro item da I1): o WinSW instala com a conta virtual, o Java
  sobe, grava no `dados` e alcança o Pluggy. Se algo falhar, o plano cai para o **LocalSystem**, o
  caminho do Stemma, e mantém as pastas protegidas (item 3). A queda é registrada no handoff e neste ADR.
- **Resultado da verificação (I1, 2026-10-14): a conta virtual funciona.** O WinSW 2.12 instala com
  `<serviceaccount><domain>NT SERVICE</domain><user>cofre</user></serviceaccount>` (sem senha), o Java
  roda como `NT SERVICE\cofre`, grava só onde recebeu permissão, não lê o perfil do usuário e alcança o
  Pluggy e o GitHub. O LocalSystem fica só como reserva (`-Account localsystem` no motor).

### 3. Pastas: programa em `Program Files`, dados em `ProgramData`
```
C:\Program Files\Domus\Cofre\     só administradores alteram (padrão do Windows)
  Cofre.exe, unins000.exe         bandeja e desinstalador (na raiz: em setup\ o WinSW já se chama cofre.exe)
  versoes\vX.Y.Z\                 cofre.jar + runtime\ (o Java do item 4); no máximo 2 versões
  setup\                          WinSW, motor (PowerShell), app.json
  install.json                    porta, versão no ar, conta do serviço, se o instalador ligou o serve
C:\ProgramData\Domus\
  apps\cofre.json                 registro do app no Domus (item 11); Usuários só leem
  Cofre\                          sem herança: SYSTEM e Administradores; o serviço onde precisa
    dados\                        cofre.db, pluggy.properties, atualizacao.properties (token, item 8)
      backups\                    os de antes de migrar (5, como hoje) e os de antes de atualizar (3)
    logs\                         cofre.log com rotação e teto; logs do WinSW e do instalador
    tmp\                          java.io.tmpdir (a DLL do sqlite-jdbc); limpo a cada subida
    atualizacao\                  pedido.json (gravado pelo serviço) e resultado.json (pela tarefa), item 8
    downloads\                    só durante uma atualização; esvaziado no fim, com sucesso ou não
```
- O serviço recebe `--cofre.data.db-path` e `--cofre.pluggy.credentials-file` apontando para `dados\`.
  O padrão do `cofre.yml` (`~/.financas`) continua valendo para o desenvolvimento.
- **A bandeja fica na raiz, e não em `setup\`** (mudado na I2): o WinSW é `setup\<servico>.exe`
  (`cofre.exe`, o nome que o serviço da I1 já registrou), e o Windows não distingue `Cofre.exe` de
  `cofre.exe`. A raiz é o `{app}` do Inno, com o desinstalador ao lado.
- **Sem junction e sem hardlink.** O WinSW aponta para `versoes\vX.Y.Z` direto, e o motor reescreve a
  configuração dele a cada troca. O tamanho que o Explorer mostra é o real.
- `ProgramData\Domus\Cofre` nasce sem herança: por padrão, qualquer usuário cria arquivos em `ProgramData`.
  `dados` e `logs` (o log pode citar descrições de transações) não são legíveis por `Usuários`.
  A bandeja não lê nada dali: só fala com o `/api/health` e lê o registro do app em `ProgramData\Domus\apps`.
- **Primeira instalação**: o instalador copia o `cofre.db` e o `pluggy.properties` de
  `%USERPROFILE%\.financas` do usuário que abriu o instalador. Primeiro confere a cópia
  (`PRAGMA integrity_check` e contagem de transações igual), depois move os originais para
  `~/.financas/antes-da-instalacao/` e avisa que podem ser apagados depois de conferir o Cofre
  instalado (decisão 6 do README do plano).

### 4. Java próprio, gerado com `jlink`
- Cada versão traz o seu runtime (`jlink` do Temurin 25, só os módulos que o jar usa,
  `--strip-debug --no-man-pages --no-header-files --compress`), gerado no CI. Acaba o JDK num caminho
  fixo, e o Cofre instalado não depende do JDK do desenvolvimento.
- Um runtime por versão, e não compartilhado: a volta de versão fica trivial, e duas cópias custam
  pouco (item 5).
- O CI sobe o jar com esse runtime no Windows e espera o `/api/health`. Um módulo que faltar quebra o
  build, e não a instalação.
- Descartado: o `jpackage`. Os instaladores dele são MSI (WiX), e o Windows guarda uma cópia de todo
  MSI instalado em `C:\Windows\Installer`, que é mais espaço que ninguém vê. A imagem do app dele não
  traz nada que o WinSW e o `jlink` já não deem.

### 5. Espaço em disco: orçamento fixo, nada que cresça sozinho
| O quê | Regra | Teto |
|---|---|---|
| Versões do programa | a no ar + a anterior (para voltar); a mais velha sai no fim de cada atualização bem-sucedida | ~2 × (jar + runtime), medido na I1; meta ≤ 300 MB |
| Downloads | o instalador baixado pela atualização é apagado no fim, com sucesso ou não | 0 fora de uma atualização |
| `tmp` | limpo a cada subida do serviço | ~5 MB |
| Logs | `cofre.log` em arquivos de 10 MB, teto total de 50 MB e 14 dias; WinSW por tamanho (3 arquivos); instalador: os 10 últimos | ≤ 70 MB |
| Backups do banco | 5 antes de migrar (como hoje) + 3 antes de atualizar | ~8 × o banco |
| Caches de pacotes, ferramentas, hardlinks | nenhum | 0 |
- O CI reprova o instalador acima de 120 MB. Os testes do motor conferem que, depois de três
  atualizações seguidas, sobram 2 versões e `downloads` está vazia.
- "Adicionar ou remover programas" mostra o tamanho real (`EstimatedSize` calculado na instalação).
- O desinstalador apaga `Program Files\Domus\Cofre` inteiro e pergunta antes de apagar
  `ProgramData\Domus\Cofre` (padrão: manter os dados).

### 6. Instalador Inno Setup, o mesmo `.exe` instala e atualiza
- `installer/domus.iss` (Inno Setup 6.3+), sem lógica, com os dados do app vindos do `app.json` (item 11): monta as telas e chama o motor
  (`deploy/setup.ps1` + `deploy/DomusDeploy.psm1`), com o mesmo protocolo do Stemma (`##STAGE`,
  `##PROGRESS`, `##RESULT`, `##ERROR`). Os scripts de linha de comando usam as mesmas funções.
- `Cofre-Setup-vX.Y.Z.exe` + `.sha256` na GitHub Release, gerados pelo `release.yml` (job `installer`,
  `windows-latest`). Sem assinatura de código: o aviso do SmartScreen é aceito e documentado.
- **Sem perguntas técnicas**: a porta é a do bloco do app na tabela do Domus (item 11; o Cofre,
  **7320**). Se ela estiver em uso ou numa faixa excluída pelo Windows, o instalador **para e diz quem
  a ocupa**, em vez de escolher outra.
- **Tailscale pelo instalador, em todo app do Domus** (decisão do usuário): o instalador verifica e,
  se faltar, **instala o Tailscale** (MSI oficial, versão e SHA256 fixados no motor, como o Stemma),
  abre o login (`tailscale up`, autenticação no navegador), confere o HTTPS do tailnet (`CertDomains`;
  se estiver desligado, leva ao painel) e liga `tailscale serve --bg --https=7320
  http://127.0.0.1:7320` (**o mesmo número no PC e no tailnet**), nunca por cima de outro app. O
  usuário pode pular ("Continuar sem o celular"); o Cofre funciona no PC do mesmo jeito. O
  desinstalador não remove o Tailscale (outros apps usam).
- **Atualizar**: backup do banco (cópia dos arquivos com o serviço parado) → nova versão em
  `versoes\` → para o serviço → aponta para a nova → sobe → espera o `/api/health` com a versão nova
  (até 2 min). Na falha: restaura o banco, volta para a anterior, sobe e avisa. `/SIMULATEFAILURE`
  testa a volta. A versão mais velha sai só depois do sucesso.
- `/ROOT=` e `/DATAROOT=` (com `/SERVICEID=` e `/PORT=`, a 7329 do bloco) permitem um ensaio paralelo que não toca na
  instalação real.

### 7. Bandeja: menu nativo do Windows e nada de janela própria
- `Cofre.exe` (`installer/tray/`, C# 5 compilado no build com o `csc` do .NET Framework 4, como o do
  Stemma) mostra o estado (serviço + `/api/health`) e tem: **abrir o Cofre** (clique), **Abrir no
  celular…**, **Atualizar para vX.Y.Z** (quando houver, item 8), **Parar** / **Iniciar** e **Sair**.
- **Menu nativo** (`NotifyIcon.ContextMenu`, o menu Win32 que o próprio Windows desenha), e não o
  `ContextMenuStrip` com renderizador próprio do Stemma. Com o manifesto PerMonitorV2, o Windows
  desenha o menu na escala do monitor onde ele abre, no notebook e no monitor. É o que o Tailscale usa.
  Tema escuro quando o Windows estiver escuro (`SetPreferredAppMode` do `uxtheme`); se não pegar,
  fica o claro do sistema.
- **Sem janela própria.** "Abrir no celular…" abre no navegador a página `/celular` do Cofre, com o QR
  do endereço do Tailscale. O navegador cuida da escala, e a página serve também no desktop e no PWA.
- **Ícone** `.ico` com 16, 20, 24, 32, 40, 48 e 64 px, escolhido pela DPI do monitor
  (`LoadIconWithScaleDown`).
- **Programa companheiro** (ADR-0054, o Ollama do Cofre): o manifesto pode declarar um `companheiro` (nome, `api`,
  `executaveis` e `argumentos`), que vai para o registro do app. O menu mostra o estado dele e **Ligar o …**; a bandeja o
  sobe escondido, na conta de quem entrou no Windows, a pedido do app ou, se a opção do app mandar, ao entrar. O código
  da bandeja continua sem citar nenhum programa.
- **Parar e Iniciar sem pedir administrador.** O instalador dá aos usuários interativos só o direito de
  iniciar e parar o serviço (`sc sdset`, `RP`/`WP` para `IU`), e nunca o de mudar a configuração.
  Parar não muda o início automático: o Cofre volta no próximo boot. Isso é documentado.
- Fallback, se o menu nativo não ficar bom: o `ContextMenuStrip`, mas com fontes e espaçamentos
  calculados na hora a partir da DPI do monitor do cursor (`GetDpiForMonitor`), e recriado a cada
  abertura.

### 8. Releases e atualização pelo app
- **As releases continuam no repositório `financas`**, privado. A consulta e o download usam um
  **token de acesso fino do GitHub** (*fine-grained*), só leitura, só do repositório `financas`
  (`Contents: read`). Ele fica em `ProgramData\Domus\Cofre\dados\atualizacao.properties`, legível só pelo
  serviço e pelos administradores. O instalador oferece o campo (opcional) e a bandeja leva à mesma
  tela. Sem token, nada quebra: o app só diz que não consegue verificar versões, e atualizar é rodar
  o `.exe` à mão.
- **Quem atualiza é uma tarefa agendada** `\Domus\Cofre\Atualizar` (SYSTEM, sob demanda), criada pelo
  instalador. O serviço não pode se atualizar de dentro, porque parar o serviço mata os filhos dele.
  A tarefa baixa o `Cofre-Setup-vX.Y.Z.exe` **da versão que o app mostrou**, confere o SHA256, roda em
  modo silencioso (`/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /NOTRAY /RESULTFILE=`), apaga o download
  e grava o resultado em `ProgramData\Domus\Cofre\atualizacao\resultado.json`. O serviço lê esse arquivo na
  subida. O Stemma guardava esse estado no banco. Aqui ele fica num arquivo para manter o banco do
  livro sem tabelas do instalador: é estado da máquina, não do domínio.
- O serviço dispara a tarefa (`schtasks /run`). Isso exige que a conta virtual possa executar essa
  tarefa (ACE no descritor de segurança dela), e é verificado no início da I3. Verificado no ensaio da
  I2 (2026-10-15): com `GR`/`GX` para o SID do serviço no DACL da tarefa, a conta virtual roda a tarefa
  SYSTEM por `schtasks /run`; sem a ACE, "Acesso negado". O plano B (tarefa a cada minuto que reage a
  um `pedido.json`) não é necessário.
- **Consulta**: `GET /api/sistema/atualizacao` (contexto `boot`), com cache de 6 h em memória (5 min
  para a falha). O botão **Verificar atualizações** do Sobre (`POST /api/sistema/atualizacao/verificar`,
  #57) pergunta sem esperar o cache, no máximo uma vez por minuto desde a última consulta (com sucesso
  ou não), e guarda a resposta; a resposta diz quando foi a consulta (`checkedAt`). Só conta como novidade a release que já tem o instalador e o `.sha256` anexados. Falha
  vira `check: "UNAVAILABLE"` (ou `NO_TOKEN`, `TOKEN_REJECTED`) e nunca 500. As notas juntam as releases
  entre a versão atual e a nova. O contrato segue o resto da API (nomes em inglês, ADR-0020).
- **Pedido e resultado em arquivos** (I3): o app grava `atualizacao\pedido.json` (`versao`, `pedidoEm`)
  e a tarefa grava `atualizacao\resultado.json` (`ok`, `versao`, `motivo`, `pedidoEm`, `quando`),
  repetindo o instante do pedido que atendeu: é isso que liga os dois. O estado é derivado a cada
  consulta (pedido sem o seu resultado = atualizando; com mais de 30 min, o limite da tarefa, falhou;
  pedido de uma versão igual ou abaixo da que está no ar = resolvido), e não só na subida, porque a
  tarefa grava o resultado depois que o serviço já voltou. A tarefa (SYSTEM) não segue junção nem link
  na pasta `atualizacao`, que é do serviço, e o resultado do instalador fica em `downloads`, onde só
  administradores escrevem.
- **O pedido só traz a versão.** O repositório vem do manifesto instalado em `Program Files` (só
  administradores alteram) e o token, de `dados`: a conta do serviço escolhe qual versão publicada, nunca
  o que o SYSTEM baixa e roda.
- **Download de repositório privado**: a API do asset responde com um redirecionamento (302) para um
  endereço assinado fora do GitHub (`release-assets.githubusercontent.com`). O motor manda o token só na
  primeira requisição, sem seguir o redirecionamento, e baixa o endereço assinado sem ele: o token não sai
  do GitHub. Verificado em 2026-10-15 com o token fino (73,5 MB em 3 s, SHA256 conferido); o endereço
  assinado hoje aceita o `Authorization`, mas o download não depende disso.
- **Token**: fino, só o repositório `financas`, `Contents: Read-only`. O GitHub aceitou **sem
  expiração** (2026-10-15); o aviso de token recusado continua valendo para um token revogado.
- **Tarefas** (I3): `\Domus\<App>\Atualizar` (SYSTEM, sob demanda, 30 min, uma por vez) e
  `\Domus\<App>\Bandeja` (grupo Usuários, interativa); um ensaio leva o serviço no nome
  (`Atualizar-cofre-ensaio`). O instalador (motor) as recria a cada instalação e atualização, e o
  desinstalador remove só as que apontam para a pasta dele.
- **Aviso**: uma linha no pé da barra lateral ("v1.3.0 disponível · Atualizar") e no "Mais" do celular,
  e o item na bandeja. **Um toque**: o Cofre fica fora do ar por ~1 min, a tela mostra "Atualizando…" e
  volta sozinha. Não atualiza sozinho (decisão 4 do README do plano).

### 9. Segurança da porta sempre aberta
Com o Cofre sempre no ar, dois itens da M1 do ADR-0023 vêm para cá (I1), antes do serviço:
- `server.address: 127.0.0.1` (hoje o Spring escuta em todas as interfaces);
- o **filtro de `Host`** contra DNS rebinding (`localhost`, `127.0.0.1`, `*.ts.net`; o resto, 403).

### 10. Desenvolvimento no mesmo PC
- O Cofre instalado usa a **7320** e os dados de `ProgramData`. O desenvolvimento continua como hoje:
  o back na **8081** (padrão do `cofre.yml`) com o banco de `~/.financas`, e o `npm start` com proxy
  para ela. As portas comuns de desenvolvimento (8080, 8081, 4200, 5173…) ficam fora da faixa do Domus
  e nunca são usadas por um app instalado. Desenvolvimento e uso real não dividem nem porta nem banco,
  e o `mvn clean install` nunca esbarra num jar em uso.
- O `subir-financas.bat` e o `migrar-do-app-antigo.bat` saem na I2 (o Menu Iniciar e a bandeja tomam
  o lugar do primeiro; a migração do app antigo já foi feita). O código da migração
  (`MigrateFromV0Runner`) fica.

### 11. Domus: o padrão comum dos apps instalados
O Cofre é o primeiro app instalado num padrão que vai valer para os próximos (o Stemma migra depois).
O nome do padrão é **Domus**. Agora entra só o que é barato e evita refazer cada app depois; o resto
fica mapeado, com o gatilho que o dispara (README do plano, "Depois deste plano").

**Portas.** O Windows não tem como reservar uma porta para um app comum: as exclusões do `netsh`
costumam barrar o próprio app, e a reserva da API (`CreatePersistentTcpPortReservation`) pede que o
servidor a use no socket, o que Spring Boot e uvicorn não fazem. A reserva é uma **convenção**:
- **faixa 7300–7399**, abaixo da faixa dinâmica do Windows (49152+) e longe das portas de ferramentas
  de desenvolvimento; **blocos de 10 por app**: 7300 fica para o próprio Domus (um hub, se vier), 7310
  o Stemma (quando migrar), 7320 o Cofre, 7321 a demonstração do Cofre (ADR-0024), 7329 o ensaio do
  instalador;
- **o mesmo número no tailnet**: `https://<pc>.<tailnet>.ts.net:7320`;
- a tabela fica no repositório do padrão (por enquanto, aqui); o instalador confere e para se a porta
  estiver ocupada, e conferir a faixa contra `netsh int ipv4 show excludedportrange protocol=tcp` é o
  primeiro passo da I1.

**Contrato do app** (todo app do Domus cumpre):
1. Porta fixa do seu bloco, só em `127.0.0.1`; o acesso de fora só pelo `tailscale serve`.
2. Pode ser parado a qualquer hora: encerramento gracioso, todo estado na pasta de dados do app.
3. Nada periódico depende de estar ligado: o que roda de tempos em tempos recupera o atraso na subida
   (o Cofre já sincroniza na subida). É o que permite o uso sob demanda depois.
4. `GET /api/health` com `version` e a memória em uso (`memoryMb`), que é o que um hub leria.
5. Memória limitada desde o primeiro dia (no Cofre, `-Xmx` e coletor serial no XML do serviço), com a
   memória parada e o tempo de subida medidos e registrados.
6. Pastas no padrão: `Program Files\Domus\<App>` e `ProgramData\Domus\<App>`.
7. Instalador que garante o Tailscale (instala se faltar, login, HTTPS, `serve` no número do app;
   item 6).
8. Registrado em `ProgramData\Domus\apps\<app>.json` (id, nome, serviço, porta, versão, pastas,
   endereço do tailnet), gravado pelo instalador e apagado pelo desinstalador.

**O motor, o instalador e a bandeja não conhecem o app.** Tudo o que é do Cofre (id, nome, porta,
runtime, argumentos, pastas de dados, arquivos a copiar na primeira instalação) fica num manifesto,
`deploy/app.json`. O módulo é `DomusDeploy.psm1`, o `.iss` e a bandeja leem o manifesto, e o código
não cita "Cofre". Extrair o repositório-modelo do Domus depois é mover `deploy/` e `installer/`.

## Alternativas descartadas
- **Tarefa agendada S4U + script** (ADR-0023, item 4): sem bandeja, sem desinstalação e sem caminho
  para atualizar pelo app. Ainda pediria a verificação da S4U.
- **LocalSystem**, como o Stemma: privilégio de sistema sem necessidade, num app com dados financeiros.
  Fica como plano B (item 2).
- **Conta do usuário**: pede a senha no instalador e para de funcionar quando a senha muda.
- **Procrun (Apache Commons Daemon) ou NSSM**: o WinSW já é conhecido pelo Stemma. O NSSM está sem
  manutenção.
- **`jpackage` com MSI/WiX**: cópia escondida em `C:\Windows\Installer` (item 4).
- **Bandeja em Java** (`java.awt.SystemTray`): outra JVM residente (~80 MB de RAM), e os menus do AWT
  no Windows têm os mesmos problemas de escala.
- **Reservar portas no Windows** (`netsh ... excludedportrange` ou a API de reserva): item 11.
- **"Primeira porta livre"**, como o Stemma: a porta de cada app muda de instalação para instalação, e
  o endereço do celular junto.
- **Repositório público só para as releases**: deixaria o app (o jar se descompila) e as notas de
  versão públicas. O token resolve com uma linha de configuração.
- **Atualizar sozinho, sem toque**: uma migração de schema mexe no banco. O usuário escolhe a hora, e a
  volta automática cobre a falha.

## Consequências
- Instalar e atualizar viram rodar um `.exe`, e depois da I3 um toque no app. O JDK do PC deixa de ser
  dependência do uso. Continua sendo dependência do desenvolvimento.
- Os dados reais saem de `~/.financas` e ficam protegidos em `ProgramData`. Abrir o banco à mão
  (DB Browser, `sqlite3`) passa a pedir administrador.
- O `CLAUDE.md` muda na I2: comandos (o Cofre instalado na 7320; o de dev continua na 8081), a seção
  de dados pessoais (`ProgramData\Domus\Cofre\dados`), a tabela "Onde está cada coisa" (`docs/operacao.md`).
- O plano do PWA perde a M2 e parte da M1. O da demonstração troca o `demo-cofre.bat` por um atalho
  que usa o runtime instalado. Os ajustes estão no README do plano.
- O CI ganha um job no Windows (Pester no Windows PowerShell 5.1, `jlink`, o jar subindo com o runtime
  e o instalador compilado), que roda só quando `deploy/`, `installer/` ou os workflows mudam, além
  da release.
- O Stemma fica como está até migrar para o Domus. Quando migrar, sai da 443 para a 7310 e o PWA dele
  no celular é reinstalado uma vez (outra origem).
- Testes: o motor com Pester (versões guardadas, limpeza, volta de versão, portas, ACL) e o back com
  testes de fluxo (filtro de `Host`, consulta de versão com um GitHub falso, disparo da atualização
  com um executor falso). Nenhum teste chama o GitHub, o Pluggy ou o Tailscale de verdade.
