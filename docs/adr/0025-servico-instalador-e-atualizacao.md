# ADR-0025: O Cofre como serviço do Windows, com instalador, bandeja e atualização pelo app

## Status
Proposto (2026-10-13). Plano em [docs/plan/instalacao/](../plan/instalacao/README.md) (fases I1 a I3).
Não muda o domínio. Substitui o item 4 do ADR-0023 (tarefa agendada) e tira do item 6 dele o instalador,
a bandeja e a atualização pelo app. Completa o ADR-0022 (o jar na 8081, a release com o jar).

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
  porta, `-Djava.io.tmpdir`, `-Duser.language=pt -Duser.country=BR` e o log em arquivo. É o `java.exe`
  e não o `javaw.exe`: o WinSW para o serviço com Ctrl+C, e o Spring encerra com
  `server.shutdown: graceful` (a sincronização em andamento termina ou é desfeita pela transação).
- O **ícone na bandeja** (`Cofre.exe`, item 7) abre no login e mostra o estado. Sair fecha só o
  ícone; o Cofre continua no ar.
- Descartado: um app de bandeja **sem** serviço (só no ar depois do login), e a tarefa agendada S4U do
  ADR-0023 (não tem bandeja, nem reinício com espera, nem desinstalação).

### 2. Conta do serviço: conta virtual `NT SERVICE\cofre`
- O serviço roda com a **conta virtual** do próprio serviço. Ela não tem senha e não pede nada na
  instalação, como o LocalSystem. Ela só tem o que recebe explicitamente: modificar
  `C:\ProgramData\Cofre\dados`, `logs`, `tmp` e `atualizacao`, e ler `C:\Program Files\Cofre`.
- Uma falha no servidor web, no Jackson ou numa biblioteca nativa (o `sqlite-jdbc`) não vira controle
  da máquina, como viraria com o LocalSystem. Os dados e as credenciais do Pluggy ficam legíveis só
  pelo serviço e pelos administradores, e não por qualquer processo do usuário.
- A conta virtual sai para a internet como a máquina, o que basta para o Pluggy e para o GitHub.
- **Verificado antes de tudo** (primeiro item da I1): o WinSW instala com a conta virtual, o Java
  sobe, grava no `dados` e alcança o Pluggy. Se algo falhar, o plano cai para o **LocalSystem**, o
  caminho do Stemma, e mantém as pastas protegidas (item 3). A queda é registrada no handoff e neste ADR.

### 3. Pastas: programa em `Program Files`, dados em `ProgramData`
```
C:\Program Files\Cofre\           só administradores alteram (padrão do Windows)
  versoes\vX.Y.Z\                 cofre.jar + runtime\ (o Java do item 4); no máximo 2 versões
  setup\                          Cofre.exe (bandeja), WinSW, motor (PowerShell), desinstalador
  install.json                    porta, porta HTTPS do Tailscale, versão no ar, conta do serviço
C:\ProgramData\Cofre\             sem herança: SYSTEM e Administradores; o serviço onde precisa
  dados\                          cofre.db, pluggy.properties, atualizacao.properties (token, item 8)
    backups\                      os de antes de migrar (5, como hoje) e os de antes de atualizar (3)
  logs\                           cofre.log com rotação e teto; logs do WinSW e do instalador
  tmp\                            java.io.tmpdir (a DLL do sqlite-jdbc); limpo a cada subida
  atualizacao\                    pedido.json (gravado pelo serviço) e resultado.json (pela tarefa), item 8
  downloads\                      só durante uma atualização; esvaziado no fim, com sucesso ou não
```
- O serviço recebe `--cofre.data.db-path` e `--cofre.pluggy.credentials-file` apontando para `dados\`.
  O padrão do `cofre.yml` (`~/.financas`) continua valendo para o desenvolvimento.
- **Sem junction e sem hardlink.** O WinSW aponta para `versoes\vX.Y.Z` direto, e o motor reescreve a
  configuração dele a cada troca. O tamanho que o Explorer mostra é o real.
- `ProgramData\Cofre` nasce sem herança: por padrão, qualquer usuário cria arquivos em `ProgramData`.
  `dados` e `logs` (o log pode citar descrições de transações) não são legíveis por `Usuários`.
  A bandeja não lê nada dali: só fala com o `/api/health` e lê o `install.json`.
- **Primeira instalação**: o instalador copia o `cofre.db` e o `pluggy.properties` de
  `%USERPROFILE%\.financas` do usuário que abriu o instalador. Primeiro confere a cópia
  (`PRAGMA integrity_check` e contagem de transações igual), depois move os originais para
  `~/.financas/antes-da-instalacao/` e avisa que podem ser apagados depois de conferir o Cofre
  instalado (pergunta em aberto 6).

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
- O desinstalador apaga `Program Files\Cofre` inteiro e pergunta antes de apagar
  `ProgramData\Cofre` (padrão: manter os dados).

### 6. Instalador Inno Setup, o mesmo `.exe` instala e atualiza
- `installer/cofre.iss` (Inno Setup 6.3+), sem lógica: monta as telas e chama o motor
  (`deploy/setup.ps1` + `deploy/CofreDeploy.psm1`), com o mesmo protocolo do Stemma (`##STAGE`,
  `##PROGRESS`, `##RESULT`, `##ERROR`). Os scripts de linha de comando usam as mesmas funções.
- `Cofre-Setup-vX.Y.Z.exe` + `.sha256` na GitHub Release, gerados pelo `release.yml` (job `installer`,
  `windows-latest`). Sem assinatura de código: o aviso do SmartScreen é aceito e documentado.
- **Sem perguntas técnicas**: a porta é a 8081 se estiver livre (senão, a próxima livre e não
  reservada); o Tailscale é detectado. Se ele estiver instalado, logado e com HTTPS, o instalador liga
  `tailscale serve --bg --https=<443 se livre, senão 8443> http://127.0.0.1:<porta>`, nunca por cima
  de outro app. Se não estiver, avisa e segue. O instalador não instala o Tailscale.
- **Atualizar**: backup do banco (cópia dos arquivos com o serviço parado) → nova versão em
  `versoes\` → para o serviço → aponta para a nova → sobe → espera o `/api/health` com a versão nova
  (até 2 min). Na falha: restaura o banco, volta para a anterior, sobe e avisa. `/SIMULATEFAILURE`
  testa a volta. A versão mais velha sai só depois do sucesso.
- `/ROOT=` e `/DATAROOT=` (com `/SERVICEID=` e `/PORT=`) permitem um ensaio paralelo que não toca na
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
- **Parar e Iniciar sem pedir administrador.** O instalador dá aos usuários interativos só o direito de
  iniciar e parar o serviço (`sc sdset`, `RP`/`WP` para `IU`), e nunca o de mudar a configuração.
  Parar não muda o início automático: o Cofre volta no próximo boot. Isso é documentado.
- Fallback, se o menu nativo não ficar bom: o `ContextMenuStrip`, mas com fontes e espaçamentos
  calculados na hora a partir da DPI do monitor do cursor (`GetDpiForMonitor`), e recriado a cada
  abertura.

### 8. Releases e atualização pelo app
- **As releases continuam no repositório `financas`**, privado. A consulta e o download usam um
  **token de acesso fino do GitHub** (*fine-grained*), só leitura, só do repositório `financas`
  (`Contents: read`). Ele fica em `ProgramData\Cofre\dados\atualizacao.properties`, legível só pelo
  serviço e pelos administradores. O instalador oferece o campo (opcional) e a bandeja leva à mesma
  tela. Sem token, nada quebra: o app só diz que não consegue verificar versões, e atualizar é rodar
  o `.exe` à mão.
- **Quem atualiza é uma tarefa agendada** `\Cofre\Atualizar` (SYSTEM, sob demanda), criada pelo
  instalador. O serviço não pode se atualizar de dentro, porque parar o serviço mata os filhos dele.
  A tarefa baixa o `Cofre-Setup-vX.Y.Z.exe` **da versão que o app mostrou**, confere o SHA256, roda em
  modo silencioso (`/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /NOTRAY /RESULTFILE=`), apaga o download
  e grava o resultado em `ProgramData\Cofre\atualizacao\resultado.json`. O serviço lê esse arquivo na
  subida. O Stemma guardava esse estado no banco. Aqui ele fica num arquivo para manter o banco do
  livro sem tabelas do instalador: é estado da máquina, não do domínio.
- O serviço dispara a tarefa (`schtasks /run`). Isso exige que a conta virtual possa executar essa
  tarefa (ACE no descritor de segurança dela), e é verificado no início da I3.
- **Consulta**: `GET /api/sistema/atualizacao` (contexto `boot`), com cache de 6 h em memória. Só
  conta como novidade a release que já tem o instalador anexado. Falha vira
  `check: "indisponivel"` e nunca 500. As notas juntam as releases entre a versão atual e a nova.
- **Aviso**: uma linha no pé da barra lateral ("v1.3.0 disponível · Atualizar") e no "Mais" do celular,
  e o item na bandeja. **Um toque**: o Cofre fica fora do ar por ~1 min, a tela mostra "Atualizando…" e
  volta sozinha. Não atualiza sozinho (pergunta em aberto 4).

### 9. Segurança da porta sempre aberta
Com o Cofre sempre no ar, dois itens da M1 do ADR-0023 vêm para cá (I1), antes do serviço:
- `server.address: 127.0.0.1` (hoje o Spring escuta em todas as interfaces);
- o **filtro de `Host`** contra DNS rebinding (`localhost`, `127.0.0.1`, `*.ts.net`; o resto, 403).

### 10. Desenvolvimento no mesmo PC
- O Cofre instalado usa a 8081 e os dados de `ProgramData`. O back de desenvolvimento passa para a
  **8091**, com o banco de `~/.financas` (padrão do `cofre.yml`), e o `proxy.conf.json` do front aponta
  para ela. Desenvolvimento e uso real não dividem nem porta nem banco, e o `mvn clean install` nunca
  esbarra num jar em uso.
- O `subir-financas.bat` sai (o Menu Iniciar e a bandeja tomam o lugar). O `migrar-do-app-antigo.bat`
  fica até o usuário confirmar que não precisa mais (pergunta em aberto 11).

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
- **Repositório público só para as releases**: deixaria o app (o jar se descompila) e as notas de
  versão públicas. O token resolve com uma linha de configuração.
- **Atualizar sozinho, sem toque**: uma migração de schema mexe no banco. O usuário escolhe a hora, e a
  volta automática cobre a falha.

## Consequências
- Instalar e atualizar viram rodar um `.exe`, e depois da I3 um toque no app. O JDK do PC deixa de ser
  dependência do uso. Continua sendo dependência do desenvolvimento.
- Os dados reais saem de `~/.financas` e ficam protegidos em `ProgramData`. Abrir o banco à mão
  (DB Browser, `sqlite3`) passa a pedir administrador.
- O `CLAUDE.md` muda na I2: comandos (subir, porta do back de dev), a seção de dados pessoais
  (`ProgramData\Cofre\dados`), a tabela "Onde está cada coisa" (`docs/operacao.md`).
- O plano do PWA perde a M2 e parte da M1. O da demonstração troca o `demo-cofre.bat` por um atalho
  que usa o runtime instalado. Os ajustes estão no README do plano.
- O CI ganha um job no Windows (Pester no Windows PowerShell 5.1, `jlink`, o jar subindo com o runtime
  e o instalador compilado), que roda só quando `deploy/`, `installer/` ou os workflows mudam, além
  da release.
- Testes: o motor com Pester (versões guardadas, limpeza, volta de versão, portas, ACL) e o back com
  testes de fluxo (filtro de `Host`, consulta de versão com um GitHub falso, disparo da atualização
  com um executor falso). Nenhum teste chama o GitHub, o Pluggy ou o Tailscale de verdade.
