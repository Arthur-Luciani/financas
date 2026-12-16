# Operação: o Cofre instalado

Como o Cofre roda instalado no PC (ADR-0025): um serviço do Windows, com Java próprio, dados em
`ProgramData`, só em `127.0.0.1`, um ícone perto do relógio e o celular pelo Tailscale. Ele é o primeiro
app do **Domus**, o padrão dos apps pessoais instalados: o motor, o instalador e a bandeja não conhecem o
app, e tudo o que é do Cofre fica em `deploy/app.json` (e no `deploy/app.ico`).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../.github/readme/o-cofre-e-o-mundo-escuro.svg">
  <img src="../.github/readme/o-cofre-e-o-mundo-claro.svg" width="960" alt="O PC com Windows guarda o serviço do Cofre em 127.0.0.1:7320, o arquivo SQLite e o modelo local do Ollama. O Pluggy entrega contas e lançamentos, o Gmail recebe a busca com o valor e as datas de um gasto e devolve os emails de pedido, só para leitura, as GitHub Releases avisam das versões novas, a BrasilAPI recebe só o CNPJ e devolve os dados da empresa, e o celular abre o Cofre pelo Tailscale.">
</picture>

O que fica no PC e o que sai dele: o Pluggy ([Fontes](dominio.md)), a BrasilAPI ([A consulta de CNPJ](#a-consulta-de-cnpj)),
o Gmail e o Ollama ([Os pedidos do email](#os-pedidos-do-email)), as GitHub Releases ([Atualizar pelo app](#atualizar-pelo-app))
e o celular ([No celular](#no-celular)).

## Instalado × desenvolvimento

| | Instalado | Desenvolvimento |
|---|---|---|
| Porta | **7320** (faixa do Domus) | 8081 (back), 4200 (`npm start`) |
| Banco e credenciais | `C:\ProgramData\Domus\Cofre\dados` | `~/.financas` |
| Java | o runtime `jlink` da versão | o JDK 25 do `JAVA_HOME` |
| Jar | `C:\Program Files\Domus\Cofre\versoes\vX.Y.Z\cofre.jar` | `back/target/financas.jar` |
| Log | `C:\ProgramData\Domus\Cofre\logs\cofre.log` | console |
| Backup diário | ligado (7 dias) | desligado |
| Celular | `https://<pc>.<tailnet>.ts.net:7320` | — |

Os dois não dividem porta nem banco: o `mvn clean install` roda com o serviço no ar, e o back de
desenvolvimento sobe na 8081 (`java -jar back\target\financas.jar`) sem mexer nele. Depois da primeira
instalação, o `~/.financas` fica sem banco (os originais vão para `~/.financas/antes-da-instalacao/`): o
desenvolvimento começa com um banco vazio.

## Instalar

Baixe da última GitHub Release o `Cofre-Setup-vX.Y.Z.exe` (e, se quiser conferir, o `.sha256` ao lado)
e abra. Ele pede administrador. Sem assinatura de código, o Windows mostra o aviso do SmartScreen: "Mais
informações" → "Executar assim mesmo".

1. **Porta.** Antes de qualquer tela, o instalador confere a 7320. Ocupada (ou reservada pelo Windows),
   ele para e diz quem a usa; não escolhe outra.
2. **Seus dados** (só na primeira instalação). Ele acha o `~/.financas` de quem abriu o instalador (não o
   do administrador que confirmou o UAC) e oferece: trazer de lá, trazer de outra pasta ou começar vazio.
   A cópia é conferida (`PRAGMA integrity_check` e a mesma contagem de transações, pelo próprio jar) e só
   então os originais vão para `~/.financas/antes-da-instalacao/`. Nada é apagado.
3. **Celular (Tailscale).** Só aparece quando há o que fazer: instalar o Tailscale (o MSI oficial, versão
   e SHA256 fixados no motor), entrar (`tailscale up`, login no navegador) ou ligar os certificados HTTPS
   do tailnet (painel → DNS → *HTTPS Certificates*). **Continuar sem o celular** pula: o Cofre funciona no
   PC do mesmo jeito, e rodar o instalador de novo liga o celular depois.
4. **Pronto para instalar**: os endereços (PC e celular), de onde vêm os dados e o espaço necessário e
   livre.
5. **Progresso** em etapas numeradas: porta, pastas e permissões, versão, dados, Tailscale, serviço,
   subida (até o `/api/health` responder com a versão nova).
6. **Fim**: os endereços, **Abrir o Cofre** e o aviso sobre `~/.financas/antes-da-instalacao/`.

O que fica instalado: o serviço `cofre` (conta virtual `NT SERVICE\cofre`, início automático atrasado,
reinício se cair), o atalho **Cofre** no Menu Iniciar, a bandeja no login de qualquer usuário
(`HKLM\...\Run`), o `tailscale serve --https=7320` (se ligado), as tarefas agendadas
`\Domus\Cofre\Atualizar` e `\Domus\Cofre\Bandeja` (a [atualização pelo app](#atualizar-pelo-app)) e o
registro em `ProgramData\Domus\apps\cofre.json`. "Adicionar ou remover programas" mostra o tamanho real.

A tela **Atualizar pelo app** (opcional, depois da do celular) pede o token do GitHub que deixa o Cofre
avisar das versões novas e atualizar com um toque; vazio, pula (veja [o token](#o-token-do-github)).

## Atualizar

Abra o `Cofre-Setup` da versão nova: o mesmo `.exe` detecta a instalação (`install.json` + serviço) e
atualiza. Na tela "Pronto": "Atualizar o Cofre 1.0.0 para a 1.1.0".

1. a versão nova vai para `versoes\vX.Y.Z`;
2. o acesso pelo celular é conferido (o `serve` é ligado se ainda não existe e a 7320 do tailnet está
   livre) e os usuários ganham o direito de iniciar e parar o serviço;
3. o serviço para e o banco é copiado para `backups\antes-de-atualizar\` (guarda 3);
4. o serviço aponta para a versão nova e sobe; o instalador espera o `/api/health` com a versão nova
   (até 2 min);
5. na falha, o banco de antes é restaurado, a versão anterior volta e o instalador diz por quê;
6. no sucesso, fica a versão no ar e a anterior; a mais velha sai.

O Cofre fica fora do ar por cerca de 1 minuto. Instalar de novo a mesma versão, ou uma mais velha, é
recusado (para voltar, veja abaixo). `/SIMULATEFAILURE` força a volta, para testar.

## Atualizar pelo app

Com o [token do GitHub](#o-token-do-github) configurado, o Cofre avisa quando sai uma versão nova e
atualiza com um toque (ADR-0025, item 8):

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../.github/readme/da-release-ao-pc-escuro.svg">
  <img src="../.github/readme/da-release-ao-pc-claro.svg" width="960" alt="No GitHub: o merge na main, o release-please, a tag v1.17.0 e a Release com o instalador e o SHA256. No PC: o Cofre pergunta ao GitHub e mostra o aviso; você toca em Atualizar; a tarefa do Windows baixa o instalador e confere o SHA256; o instalador faz o backup e para o serviço. Na primeira tentativa ele falha, e o backup põe a v1.16.0 de volta no ar. Na segunda, a v1.17.0 entra no ar.">
</picture>

1. O merge na `main` vira uma release: o release-please faz a tag, e o job do instalador anexa o `.exe` e o `.sha256`.
2. O Cofre pergunta ao GitHub (a cada 6 h, ou no "Verificar atualizações") e mostra o aviso.
3. Você toca em **Atualizar**: nunca é sozinho.
4. A tarefa do Windows baixa o instalador dessa versão e confere o SHA256.
5. O instalador faz o backup, para o serviço e instala em silêncio; a versão nova entra no ar. Se falhar, o backup
   volta pelo ramo tracejado e a versão anterior continua no ar (o ↺). No desenho, a primeira tentativa falha e a
   segunda dá certo.

Em detalhe:

- **Aviso**: no pé da barra lateral, "v1.3.0 disponível · Ver"; na bandeja, o item **Atualizar para
  v1.3.0…** (abre o Cofre no aviso). Ele consulta as releases ao abrir e a cada 30 min, mas o GitHub só
  é perguntado a cada 6 h (uma falha, a cada 5 min): uma release recém-publicada pode levar até 6 h para
  aparecer. Para não esperar, o botão **Verificar atualizações** da seção **Versão** do **Sistema** pergunta na hora (no
  máximo uma vez por minuto) e diz quando foi a última consulta. Só conta a release que já tem o
  `Cofre-Setup-vX.Y.Z.exe` e o `.sha256` anexados (o job do instalador termina minutos depois dela, e
  enquanto ele não termina o GitHub é perguntado de novo a cada 5 min); rascunho e pré-release não contam.
- **Ver** abre o painel: a versão no ar → a nova e as notas de todas as versões entre as duas.
  **Atualizar** grava o pedido (`atualizacao\pedido.json`, só a versão) e dispara a tarefa
  `\Domus\Cofre\Atualizar` (SYSTEM). Se o Pluggy estiver sincronizando, espera até 2 min antes.
- **A tarefa** baixa o instalador **dessa** versão para `downloads\`, confere o SHA256, roda o instalador
  em silêncio (`/VERYSILENT /NOTRAY /RESULTFILE=`: backup, versão nova e volta automática são os do
  [Atualizar](#atualizar)), grava `atualizacao\resultado.json`, apaga o download (com sucesso ou não) e
  reabre a bandeja na sessão de quem está logado (tarefa `\Domus\Cofre\Bandeja`).
- **Na tela**: "Atualizando o Cofre… volta em instantes" (~1 min fora do ar). Quando a versão nova
  responde, a tela recarrega sozinha e avisa "Cofre atualizado para a v1.3.0". Na falha, o painel mostra
  o motivo e "A versão anterior continua no ar". Uma atualização sem resultado em 30 min (o PC desligou
  no meio) conta como falha; instalar a versão pedida à mão depois disso a dá por resolvida.
- Não atualiza sozinho: é sempre um toque (uma migração mexe no banco, e quem escolhe a hora é você).

O serviço (conta virtual) só dispara a tarefa: ela tem no descritor uma ACE de leitura e execução para
`NT SERVICE\cofre`. De onde baixar vem do manifesto instalado em `Program Files` (só administradores
alteram), nunca do pedido: o serviço escolhe só **qual** versão publicada.

### O token do GitHub

O repositório é privado, então a consulta e o download precisam de um token **fino** (*fine-grained*),
só de leitura:

1. <https://github.com/settings/personal-access-tokens/new>: *Repository access* → **Only select
   repositories** → `financas`; *Permissions* → *Repository* → **Contents: Read-only** (o *Metadata* entra
   sozinho); *Expiration*: a mais longa que o GitHub oferecer (em 2026-10-15 ele aceitou "No expiration").
2. Cole na tela **Atualizar pelo app** do instalador (rode o instalador da versão atual de novo, se
   preciso), ou grave à mão, como administrador, em
   `C:\ProgramData\Domus\Cofre\dados\atualizacao.properties`:

   ```properties
   githubToken=github_pat_...
   ```

   O arquivo herda a ACL de `dados`: só o serviço e os administradores leem. O Cofre o relê a cada
   consulta (não precisa reiniciar).

Sem token, nada quebra: o Cofre funciona igual, só não consulta. O aviso fica só em Sistema → **Versão**
("precisa de um token do GitHub"), nunca na barra lateral. Para atualizar sem token, rode o `.exe` da
versão nova.

**Quando ele vence** (ou é revogado), o GitHub o recusa: o **Sobre** diz "O GitHub recusou o token" e o
aviso de versão nova some. Crie outro (passo 1) e troque a linha do arquivo, ou cole o novo na tela do
instalador (com um token já gravado, ela diz "vazio mantém o atual").

## Voltar versão

Como administrador, na pasta do motor instalado:

```powershell
& "C:\Program Files\Domus\Cofre\setup\setup.ps1" -Mode Rollback -Console
```

Volta para a versão anterior com o banco do último backup feito nela (uma migração da nova pode ter
mudado o banco de um jeito que a anterior não lê). O que foi feito na versão nova não volta junto, mas o
banco de antes da volta fica em `backups\antes-de-voltar\` (guarda 3).

## A bandeja

O ícone da fechadura perto do relógio (`C:\Program Files\Domus\Cofre\Cofre.exe`). Ele só mostra o
estado e dá atalhos; o Cofre é o serviço, e **Sair** fecha só o ícone (o Cofre continua no ar), como no
Tailscale. Ele volta no próximo login, ou pelo atalho **Cofre** do Menu Iniciar.

- **Clique**: abre o Cofre no navegador (`http://localhost:7320/`).
- **Menu** (botão direito): o estado ("Cofre · no ar · v1.1.0", "parado", "iniciando…",
  "atualizando…"), **Abrir o Cofre**, **Abrir no celular…** (abre `/celular`, que leva à seção Abrir no celular do Sistema,
  com o QR do endereço do Tailscale), **Atualizar para vX.Y.Z…** (só com versão nova; abre o Cofre no aviso, onde se confirma),
  **Parar o Cofre** / **Iniciar o Cofre** e **Sair**. Com o Cofre no ar, aparece também o do Ollama: "Ollama · no ar", "fora do
  ar", "ligando…" ou "não instalado" e **Ligar o Ollama** (ADR-0054; veja [Os pedidos do email](#os-pedidos-do-email)).
- O ícone fica cinza com o Cofre parado ou subindo. O estado é conferido a cada 5 s (o serviço pelo
  Windows, a versão pelo `/api/health`).
- O menu é o nativo do Windows: com a escala por monitor, o tamanho acompanha a tela onde ele abre
  (notebook ou monitor). Segue o tema escuro do Windows. Não há janelas próprias: o QR abre no
  navegador, e os avisos ("Cofre parado", "sem permissão") vão no balão do ícone.
- A bandeja lê só o registro do app (`ProgramData\Domus\apps\cofre.json`), o `/api/health` e, a cada
  30 min, o `/api/sistema/atualizacao` (a cada 5 s durante uma atualização, com o ícone cinza). Não lê os
  dados e não dispara a atualização. A cada 5 s, com o Cofre no ar, ela também faz o `POST /api/orders/ollama/tray` (o que o
  campo `companheiro` do registro declara): conta se achou o `ollama.exe` e recebe se deve ligá-lo e o `host:porta` do endereço de Sistema, que
  ela passa ao servidor que sobe pela variável do `ambiente` do `companheiro` (`OLLAMA_HOST`).

## Parar e iniciar

Pela bandeja, **sem pedir administrador**: o instalador dá aos usuários interativos só o direito de
iniciar e parar o serviço (`RP`/`WP` para `IU` no descritor dele), nunca o de mudar a configuração.
Iniciar espera o Cofre responder. Também funciona pelo PowerShell (sem elevação):

```powershell
Stop-Service cofre
Start-Service cofre
sc.exe sdshow cofre      # o descritor: (A;;RPWP;;;IU) é o direito da bandeja
```

Parar manda Ctrl+C ao Java (o WinSW), e o Spring encerra com graça: a requisição em andamento termina, e
uma sincronização interrompida é desfeita pela transação do banco. Parar não muda o início automático: o
Cofre volta no próximo boot. O serviço sobe sem login (início automático atrasado, ~2 min depois do boot)
e reinicia se cair (10 s, 30 s, depois a cada 60 s).

## No celular

O instalador liga `tailscale serve --bg --https=7320 http://127.0.0.1:7320`: o mesmo número no PC e no
tailnet. No celular (com o Tailscale ligado na mesma conta), abra `https://<pc>.<tailnet>.ts.net:7320`,
ou leia o QR em **Abrir no celular…** (bandeja) ou em Sistema → **Abrir no celular**. No Chrome,
⋮ → **Instalar app**.

Com o celular ligado, o instalador também deixa o Tailscale conectado **sem login** (`tailscale set
--unattended`, o "Run unattended" das preferências dele, rodado como o usuário que abriu o instalador):
o serviço do Cofre sobe sem ninguém logado, e sem isso o celular só o alcançaria depois de um login.
Vale para todo o Tailscale do PC (o Stemma também). Se não der para ligar, a tela final diz como fazer
pelo ícone do Tailscale. O login do Tailscale (**Entrar**, no instalador) também roda como esse usuário;
se não conectar por ali (preferências que o `tailscale up` sem flags recusa), conecte pelo ícone do
Tailscale e clique em **Verificar de novo**.

O instalador nunca liga o `serve` por cima de outro app: se a 7320 do tailnet já publica outra coisa, o
Cofre fica sem o endereço do celular e a tela "Pronto" avisa. A 443 (o Stemma, hoje) nunca é tocada.

```powershell
tailscale serve status          # o que o Tailscale publica neste PC
tailscale serve --https=7320 off   # desliga só a do Cofre (o desinstalador faz isso sozinho)
```

### App no celular

O Cofre é instalável ([ADR-0023](adr/0023-cofre-no-celular-pwa-pelo-tailscale.md), item 1): no Android, abra
`https://<pc>.<tailnet>.ts.net:7320` no Chrome e escolha ⋮ → **Instalar app**. O ícone vai para a tela inicial e o
Cofre abre sem a barra do navegador. No PC, o Chrome e o Edge também instalam (o ícone de instalar na barra de
endereço).

- **O que fica no celular:** só a casca (o HTML, o JavaScript, o CSS, os ícones e as fontes), guardada pelo service
  worker. Nenhum dado: o service worker não guarda resposta da API, e a API sai com `Cache-Control: no-store`. Cada
  tela pede os dados ao PC na hora.
- **Versão nova:** depois que o Cofre do PC atualiza, o app baixa a casca nova sozinho (ao abrir, ao voltar para ele e
  de hora em hora) e mostra **Nova versão disponível · Recarregar** no topo. O aviso fica até você recarregar: o app
  nunca recarrega no meio de uma correção.
- **Sem o PC:** com o PC desligado, o Cofre parado ou o Tailscale do celular desconectado, o app abre a casca e
  mostra **Não consegui falar com o Cofre**, com **Tentar de novo**.
- **Celular perdido:** não há dado do Cofre nele, mas o Tailscale dele ainda alcança o PC. Tire o aparelho do
  tailnet no painel do Tailscale (Machines → o celular → Remove); o app instalado fica sem ter com quem falar.

## Desinstalar

"Adicionar ou remover programas" → Cofre. O desinstalador fecha a bandeja, para e remove o serviço,
desliga o `serve` da 7320 (só se ele ainda aponta para o Cofre, se foi o instalador que ligou e se
ninguém mais escuta a porta), remove as tarefas `\Domus\Cofre\*` (só as que apontam para esta
instalação), apaga o registro em `ProgramData\Domus\apps`, os atalhos, a bandeja do login e
`C:\Program Files\Domus\Cofre`. Pergunta antes de apagar `C:\ProgramData\Domus\Cofre` (o banco,
as credenciais, os backups e os logs); o padrão é manter. O Tailscale nunca é removido (outros apps
usam).

Pelo script (`setup.ps1 -Mode Uninstall`, que o ensaio paralelo usa), o motor faz o mesmo que o
desinstalador do Inno: encerra a bandeja que roda da pasta daquela instalação, tira o item do login e a
entrada de "Adicionar ou remover programas" e apaga os atalhos do Menu Iniciar (o do app e o da
demonstração) que levam a ela. Só o que aponta para a pasta da instalação sai; o Cofre real e um ensaio
convivem.

## Demonstração

O perfil `demo` do mesmo jar (ADR-0024), para mostrar o Cofre sem os dados reais. Sobe na **7321**, só em
`127.0.0.1`, com um banco descartável em `%TEMP%\cofre-demo` (um `cofre-demo-<instante>.db` novo a cada
subida; os das subidas anteriores e o `backups\` daquela pasta são apagados, mais nada).

- **Abrir:** o atalho **Cofre · Demonstração** do Menu Iniciar, ou o item de mesmo nome na bandeja. Ele
  roda `C:\Program Files\Domus\Cofre\setup\demo.ps1` **como o usuário** (nunca como o serviço), com o
  `java.exe` do runtime da versão no ar. O script confere que a 7321 está livre, sobe a demo, espera o
  `/api/health` dizer `demo: true` e abre `msedge --inprivate http://localhost:7321/`. Fechar a janela do
  script encerra a demonstração.
- **No desenvolvimento:** `.\deploy\demo.ps1 -Jar back\target\financas.jar` (usa o `JAVA_HOME` ou o `java`
  do PATH).
- **O que fica isolado:** o banco (forçado para a pasta da demo por cima de variáveis e linha de comando; a
  guarda recusa um caminho fora dela, dentro de `~/.financas` ou de `C:\ProgramData\Domus`), o Pluggy e o
  agendador (desligados; as credenciais, vazias), a atualização pelo app e o backup diário (desligados) e a
  migração do app antigo (a demo recusa subir com ela configurada). O `demo.ps1` ainda tira `PLUGGY_*` e
  `COFRE_*` do ambiente e passa na linha de comando propriedades que qualquer versão entende (banco na pasta da
  demo, sem sincronização, credenciais vazias): se o jar do registro for anterior ao perfil (o atalho do ensaio
  paralelo lê o registro do Cofre real), ele sobe isolado e o script o recusa pelo health. O `DemoIsolationProcessTest` prova isso subindo o app num processo filho.
- **Mostrar com segurança:** a demo mostra a faixa "Demonstração: dados fictícios" e o título "Cofre ·
  Demonstração". Compartilhe **a janela** da demo, não a tela inteira. Não compartilhe a janela do console
  do Cofre real (ela mostra o caminho do banco).
- **Erro na janela:** se a demo não abrir, a janela fica esperando uma tecla e diz o motivo. O script usa o registro da própria instalação (`install.json` ao lado de `setup\`, por isso o atalho de um ensaio paralelo usa o jar do ensaio); "não é a demonstração" quer dizer que a versão instalada é anterior a esse modo: atualize o Cofre.
- **Porta ocupada:** o script diz quem usa a 7321 (nome e PID). Uma demo anterior ainda aberta é o caso comum.
- **O que ela tem:** sete meses de uma pessoa fictícia, semeados na subida pelos casos de uso de sempre (a
  fonte de demonstração, a sincronização e uma alteração "Dados da demonstração"); o roteiro do que mostrar está em
  [`desenvolvimento.md`](desenvolvimento.md#demonstração). A semeadura leva poucos segundos e vai para o log da janela ("Demonstração semeada em N ms").
- **Rede local e celular:** descartado (D3). A demo nunca passa pelo `tailscale serve`.

## A consulta de CNPJ

O Cofre consulta o CNPJ dos favorecidos na BrasilAPI (`brasilapi.com.br/api/cnpj/v1/{cnpj}`, sem chave), em segundo plano
(ADR-0041). **Só o CNPJ sai da máquina**: nunca valor, data nem o nome da pessoa. Por evento (ADR-0045): o favorecido que ganha um CNPJ (a sincronização que cria
favorecido, juntar e editar contam) publica o evento, e o CNPJ é consultado depois do commit, um de cada vez, com 2 s entre as consultas.
O que falhou por rede, limite ou erro do servidor fica como publicação esperando (1 min, 5 min, 30 min, 2 h e depois a cada 12 h, até a BrasilAPI voltar).
Na primeira subida depois da atualização, os CNPJs que estavam sem resposta são consultados pela tarefa única `cnpj-pendentes`, os CNPJs de contrapartes do livro, pela `cnpj-contrapartes`, e as empresas achadas sem a descrição do ramo (a ficha do favorecido), pela `cnpj-ramo`; daí em diante o CNPJ de toda transação que chega é consultado uma vez, mesmo sem favorecido cadastrado.
Propriedades (`cofre.cnpj.*`): `enabled` (desliga o trabalhador), `base-url`, `pause`.
A demonstração não vai à rede: responde um cadastro fictício.

A conexão de verdade tem um teste à parte (`BrasilApiConexaoTest`, `@Tag("externo")`), que o `mvn install` não roda. Roda no
workflow `brasilapi.yml`, à mão (`workflow_dispatch`) e nos PRs que mexem em `classification/infra/company`: a nuvem do
Claude Code não alcança a API. Local: `mvn test -Dteste.grupos.excluidos=nenhum -Dgroups=externo -Dtest=BrasilApiConexaoTest`.

## Em segundo plano

A consulta do CNPJ e a busca do pedido rodam sozinhas, por evento (ADR-0045). Quando uma falha, o **Sistema** ganha a seção **Em segundo plano**
(ela só aparece se há falha), com uma linha por publicação: o trabalho (Consulta de CNPJ, Busca do pedido, Nome do pedido), a que se refere (o
CNPJ, ou a transação com data e valor), o erro e em que pé está:

- **Esperando a fonte voltar** (BrasilAPI, Gmail ou Ollama fora): o Cofre tenta de novo sozinho (1 min, 5 min, 30 min, 2 h e depois a cada 12 h) e
  não para. Basta religar a fonte; a linha some quando a tentativa dá certo. Para não esperar a hora marcada, o **Tentar de novo** a reenvia na
  hora, sem zerar a contagem.
- **Falhou N vezes**: erro do próprio item, ainda com tentativas; o Cofre tenta de novo na hora marcada.
- **Parou**: erro do próprio item na 5ª tentativa. Só volta pelo botão **Tentar de novo**, que zera a contagem e reenvia todas as paradas
  (e, junto, as que esperam a fonte).
  Use depois de corrigir a causa (a linha diz o erro). Se a causa não é sua, abra uma issue com o texto da linha.

No drawer de um gasto, quando o email está configurado e a busca deu "não achado" ou "mais de um pedido serve", a linha **Pedido no email**
tem o botão **Buscar de novo**: busca na hora e mostra o resultado, ou o motivo (Gmail ou Ollama fora). O gasto (a partir do "desde") ainda sem
resultado diz "ainda não buscado", ou "esperando" com o motivo quando a busca falhou com o Gmail ou o Ollama fora, e tem o botão **Buscar agora**.
Quando a busca pela pessoa dá certo, as outras buscas de pedido que esperavam a fonte vão na hora, sem esperar a hora marcada.
Com "achou" o botão não existe.

## Os pedidos do email

O Cofre pode procurar no Gmail o email de compra de cada gasto, para saber o que foi comprado (ADR-0042, ADR-0044), e dá esse nome à transação
quando a pessoa não deu nome (numa alteração do histórico, desfazível). **Só o IMAP do Google é chamado** (`imap.gmail.com:993`), e o Cofre só lê:
abre "Todos os e-mails" para leitura e nunca marca, move nem apaga. Do email guarda apenas o que extraiu e o `Message-ID`, nunca o corpo.

A leitura é de um **modelo local** no [Ollama](https://ollama.com) (NuExtract 3), que roda na própria máquina: o texto do email nunca sai
dela. Para cada gasto o Cofre acha os emails que citam o valor, e o modelo diz se o email é um pedido e o que foi comprado. Aviso de Pix,
falha de pagamento e promoção não dão nome a nada, e o valor do gasto precisa aparecer no texto do email. Vários emails do mesmo pedido com
o mesmo nome valem como um (o mais antigo).

**Configurar pela tela.** Em **Sistema → Configuração** ficam três cartões: Pluggy, Gmail e Modelo local. O serviço grava os mesmos arquivos de
sempre na pasta `dados` (`pluggy.properties` e `email.properties`), e o arquivo continua sendo a fonte. Os segredos (a senha de app e o
`clientSecret`) só se escrevem: a tela mostra "configurado" e nunca os devolve. Cada cartão tem um **Testar** (Pluggy, Gmail, Ollama, modelo
baixado) que diz o motivo em português quando falha. Gravar pela tela reescreve o arquivo e perde os comentários que ele tivesse. O
celular grava e testa como o PC (a gravação só aceita JSON, e o endereço do Ollama só aceita a própria máquina); a demonstração mostra a seção
sem gravar nem testar.

**Instalar o Ollama e o modelo.** Instale o Ollama pelo site oficial e baixe o modelo uma vez (uns 9 s por email numa GTX 1650 de 4 GB; o
volume é pequeno, uns poucos pedidos por mês):

```powershell
ollama pull hf.co/prithivMLmods/NuExtract3-GGUF:Q4_K_M
```

O Ollama é separado e opcional: **sem ele o Cofre funciona como sempre, só sem nome de pedido**. O teste "Ollama" da tela mostra se ele
responde em `http://localhost:11434`, e o "modelo" se o modelo foi baixado.

**Ligar o Ollama** (ADR-0054). O Ollama não sobe sozinho depois que o PC reinicia, e abrir o app dele abre também a janela de chat. O
cartão **Modelo local** de Sistema mostra o estado do servidor (no ar, fora do ar, ligando…, não instalado) e tem:

- **Ligar agora**: pede para a bandeja do Cofre subir o servidor, escondido (sem a janela do Ollama e sem o ícone dele); a bandeja vê o
  pedido em até uns 5 s, e o cartão confere o estado de 3 em 3 s até ele responder. Vale também pelo celular.
- **Ligar o Ollama quando o PC ligar**: começa desligada. Ligada, a bandeja sobe o servidor sozinha quando você **entra no Windows**
  (uns 15 s depois do ícone aparecer, para o app do Ollama, se ele mesmo sobe, chegar primeiro; vale uma vez por login e só se o servidor
  ainda não estiver no ar). Fica no `email.properties` como `ligarOllama=true`.
- O mesmo estado e **Ligar o Ollama** estão no menu da bandeja.

Quem liga é a **bandeja**, e não o serviço: o serviço roda como `NT SERVICE\cofre`, não vê os modelos do seu perfil nem abre processo na sua
sessão. Por isso, **sem ninguém logado no PC** (ou com a bandeja fechada) o Ollama fica fora, e o cartão diz que não dá para ligar agora; o
que ficou esperando é retomado na hora em que o Ollama volta (junto com o "Tentar de novo" de [Em segundo plano](#em-segundo-plano)), sem
esperar o recuo. **Sem o Ollama instalado** a bandeja não tenta ligar nada, e o menu e o cartão dizem "não instalado". A bandeja procura o
`ollama.exe` em `%LOCALAPPDATA%\Programs\Ollama` e em `%ProgramFiles%\Ollama` (o `companheiro` do `deploy/app.json`) e o sobe no
**endereço de Sistema**: o serviço diz o `host:porta` dele (só da própria máquina) a cada consulta, e a bandeja o passa ao servidor pela
variável `OLLAMA_HOST` (o `ambiente` do `companheiro`), então uma porta que não seja a 11434 vale sem mais nada (#620). Uma
`OLLAMA_HOST` que você tenha no Windows não vale para o servidor que a bandeja liga (vale o endereço de Sistema, que é onde o Cofre procura), desde que
o serviço e o registro estejam na versão que a declara.

**Conferir à mão no PC** (o que só o Windows prova): com a opção ligada, reinicie o PC e entre no Windows: o teste "Ollama" de Sistema passa
sem ninguém abrir o Ollama, e nenhuma janela nem ícone do Ollama aparece; com a opção desligada, o Ollama não sobe sozinho. **Ligar agora**
e **Ligar o Ollama** (menu) sobem o servidor e o estado muda nos dois. Com o servidor já no ar, abrir o app do Ollama depois não pode subir
um segundo servidor nem dar erro de porta. **Com outra porta** (#620): ponha `ollama=http://127.0.0.1:11500` em Sistema (o campo
do endereço do Ollama), pare o servidor do Ollama se estiver no ar, e use **Ligar agora** e **Ligar o Ollama** (menu): o servidor
sobe na 11500, o teste "Ollama" de Sistema passa, o estado vira "no ar" e **Ligar agora** deixa de ser oferecido; nenhuma segunda
cópia do `ollama` aparece no Gerenciador de Tarefas.

**O arquivo.** Quem prefere pode editar o `email.properties` ao lado do banco (`C:\ProgramData\Domus\Cofre\dados`; em desenvolvimento,
`~/.financas`; só o serviço e os administradores leem). A senha de app é a da conta do Google (exige a verificação em duas etapas: Conta
Google → Segurança → Senhas de app; o IMAP vem ligado por padrão nas contas novas):

```properties
usuario=voce@gmail.com
senhaDeApp=abcdefghijklmnop
# opcionais:
desde=2026-09-01
ignorar=alertas@banco.com.br, @outrobanco.com
ollama=http://localhost:11434
modelo=hf.co/prithivMLmods/NuExtract3-GGUF:Q4_K_M
```

`desde` é a data (aaaa-mm-dd) a partir da qual os gastos são buscados (sem ela, 90 dias antes do dia da busca); `ignorar` lista
remetentes, ou pedaços do endereço, cujos emails nunca valem (o aviso do próprio banco, por exemplo); `ollama` e `modelo` trocam o endereço
(só a própria máquina: um endereço de outra máquina é descartado, com aviso só no log, e vale o padrão) e o modelo padrão. O arquivo é relido a cada busca: não precisa reiniciar. Sem `usuario` e `senhaDeApp`, nada roda e
nada sai da máquina. **Revogar:** apague a senha de app na conta do Google (ou o `email.properties`).

A busca é por evento (ADR-0045), como a do CNPJ: o gasto que chega, é reclassificado ou é confirmado pela fonte dispara a busca do pedido dele
depois do commit; o pedido achado dispara o nome; o "desde" que recua pela tela Sistema (ou o email configurado pela primeira vez) dispara a
busca das saídas do período que ficou de fora. Não há rodada nem teto. Se o Gmail ou o Ollama não respondem, a busca daquele gasto fica
esperando (a publicação com falha, com o motivo em `event_publication.last_error`) e é reenviada com espera de 1 min, 5 min, 30 min, 2 h e depois a
cada 12 h, sem nunca parar, até a fonte voltar; quando uma busca dá certo, as que esperavam a fonte são reenviadas na hora. Com o app
desligado a espera não corre: na subida ela recomeça. Na primeira subida depois da atualização, a tarefa única `pedidos-pendentes` publica a busca
dos gastos que nunca foram buscados.
Propriedades (`cofre.email.*`): `enabled` (desliga os listeners dos pedidos), `credentials-file`, `ollama-default` e `model-default` (os padrões do Ollama e do modelo). Cada busca deixa uma linha no log. A
demonstração não fala com o Gmail nem com o Ollama.

A pasta `amostras-email` (os esqueletos dos layouts, do tempo dos tradutores por loja) não é mais usada: se existir ao lado do banco, pode
ser apagada.

## Portas (faixa do Domus)

O Windows não reserva porta para um app comum; a reserva é esta convenção (ADR-0025, item 11). Cada
app tem um bloco de 10 e usa **o mesmo número no tailnet**. O instalador confere e para se a porta do
app estiver ocupada, em vez de escolher outra.

| Porta | Uso |
|---|---|
| 7300–7309 | o próprio Domus (um hub, se vier) |
| 7310–7319 | Stemma (quando migrar; hoje na 8000 e na 443 do tailnet) |
| 7320 | Cofre |
| 7321 | Cofre · demonstração (ADR-0024) |
| 7322–7328 | reservadas ao Cofre |
| 7329 | ensaio do instalador do Cofre |
| 7330–7399 | próximos apps |

O desenvolvimento usa as portas de sempre (8080, 8081, 4200, 5173…), fora da faixa. Para conferir se
algo no Windows pega a faixa (Hyper-V, WSL e Docker reservam blocos; a faixa dinâmica começa em 49152):

```powershell
netsh int ipv4 show excludedportrange protocol=tcp      # faixas reservadas pelo Windows
netsh int ipv4 show dynamicport tcp                      # a faixa dinâmica
Get-NetTCPConnection -State Listen | Where-Object LocalPort -in 7300..7399   # quem escuta na faixa
```

Conferido em 2026-10-14: nenhuma exclusão na faixa, e a faixa dinâmica começa em 49152.

## Pastas

```
C:\Program Files\Domus\Cofre\      só administradores alteram; o serviço lê
  Cofre.exe                        a bandeja (na raiz: em setup\ já está o WinSW como cofre.exe)
  unins000.exe, unins000.dat       o desinstalador
  versoes\vX.Y.Z\                  cofre.jar + runtime\ (no máximo 2 versões: a no ar e a anterior)
  setup\                           cofre.exe (WinSW) + cofre.xml, o motor (DomusDeploy.psm1, setup.ps1), app.json
  install.json                     versão no ar, a anterior, conta do serviço, porta, endereço do tailnet
C:\ProgramData\Domus\
  apps\cofre.json                  registro do app no Domus (Usuários só leem; a bandeja lê daqui)
  Cofre\                           sem herança: SYSTEM e Administradores; Usuários leem
    dados\                         cofre.db, pluggy.properties, email.properties (inclusive o Ollama e o modelo), atualizacao.properties (o token do GitHub);
                                   nem Usuários leem; o serviço modifica
      backups\                     os de antes de migrar (5), diario\ (7), antes-de-atualizar\ (3),
                                   antes-de-voltar\ (3)
    logs\                          cofre.log (10 MB por arquivo, 50 MB e 14 dias no total),
                                   cofre.out/err.log do WinSW (3), instalador\ (os 10 últimos)
    tmp\                           java.io.tmpdir, limpo a cada subida
    atualizacao\                   pedido.json (do app) e resultado.json (da tarefa): a atualização pelo app
    downloads\                     só durante uma atualização (o instalador e o .sha256)
```

O serviço roda com a conta virtual `NT SERVICE\cofre`, que só tem o que recebe: modificar `dados`,
`logs`, `tmp` e `atualizacao`, e ler o programa. Abrir o banco à mão (DB Browser, `sqlite3`) pede
administrador.

## Espaço em disco

Nada cresce sozinho (ADR-0025, item 5):

| O quê | Regra | Teto |
|---|---|---|
| Versões | a no ar + a anterior | ~180 MB (89 MB cada: jar 36 + runtime 53) |
| Downloads | apagados no fim de cada atualização | 0 em repouso |
| `tmp` | limpo a cada subida | ~5 MB |
| Logs | 10 MB por arquivo, 50 MB e 14 dias; WinSW 3 arquivos; instalador 10 | ≤ 70 MB |
| Backups | 5 antes de migrar + 7 diários + 3 antes de atualizar + 3 antes de voltar | ~18 × o banco |
| Caches, ferramentas, hardlinks | nenhum | 0 |

O instalador tem ~75 MB (o CI reprova acima de 120). Sem junction nem hardlink: o tamanho que o Explorer
mostra é o real. Para conferir (como administrador):

```powershell
foreach ($p in 'C:\Program Files\Domus\Cofre', 'C:\ProgramData\Domus\Cofre') {
  '{0}: {1:N0} MB' -f $p, ((Get-ChildItem $p -Recurse -File -Force | Measure-Object Length -Sum).Sum / 1MB)
}
Get-ChildItem 'C:\Program Files\Domus\Cofre\versoes'       # no máximo 2
Get-ChildItem 'C:\ProgramData\Domus\Cofre\downloads'       # vazio
```

## Logs e diagnóstico

```powershell
Get-Content "C:\ProgramData\Domus\Cofre\logs\cofre.log" -Tail 50 -Wait   # o app (como administrador)
Get-ChildItem "C:\ProgramData\Domus\Cofre\logs\instalador"               # cada instalação e atualização
Invoke-RestMethod http://localhost:7320/api/health                       # versão, banco e memória
sc.exe qc cofre                                                          # configuração do serviço
Get-WinEvent -LogName System -MaxEvents 50 | Where-Object ProviderName -eq 'Service Control Manager'
```

- O Windows mostra 0 bytes para o `cofre.log` aberto pelo serviço até alguém ler o arquivo.
- O `cofre.out.log`/`cofre.err.log` (WinSW) só têm o que o Java escreve antes do log do Spring começar
  (um erro de subida, por exemplo).
- O log do próprio instalador (Inno) fica em `%TEMP%\Setup Log *.txt`.
- Atualização pelo app: `logs\update-vX.Y.Z.log` (o Inno), `logs\instalador\instalador-*-appupdate.log`
  (a tarefa: download, SHA256, resultado), `logs\instalador\instalador-*-update.log` (o motor) e
  `atualizacao\resultado.json` (o que o app mostra). A tarefa: `Get-ScheduledTask -TaskPath \Domus\Cofre\`
  e `Get-ScheduledTaskInfo -TaskPath \Domus\Cofre\ -TaskName Atualizar` (o último resultado).
- O `cofre.json` e o `install.json` dizem a versão, a porta e o endereço do tailnet que o instalador
  gravou.

## Energia

O Cofre só está no ar com o PC ligado. Para o celular alcançá-lo de fora, o PC não pode suspender:
Configurações → Sistema → Energia → "Quando conectado, colocar o dispositivo em suspensão após":
**Nunca** (na bateria, pode suspender). A tela pode desligar à vontade. Depois de um reinício (o Windows
Update), o serviço sobe sozinho, sem login.

## Ensaio paralelo

Para testar um instalador sem tocar na instalação real: outra pasta de programa, outra de dados, outro
serviço e a porta de ensaio do bloco (7329). O ensaio aparece como "Cofre (cofre-ensaio)" no Menu
Iniciar e em "Adicionar ou remover programas", com o registro ao lado dos dados do ensaio, e o seu
`serve` fica na 7329: desinstalar o ensaio não derruba a real. O desinstalador (e a volta de uma
instalação que falhou) só remove o serviço cujo executável está na pasta dele, só apaga o registro dele
e só apaga dados que o `install.json` dele aponta; o serviço do ensaio aparece como
"Cofre (cofre-ensaio)" também em `services.msc`.

```powershell
.\Cofre-Setup-v1.1.0.exe /ROOT=C:\DomusEnsaio\Programa /DATAROOT=C:\DomusEnsaio\Dados\Cofre `
  /SERVICEID=cofre-ensaio /PORT=7329 /USERPROFILE=C:\DomusEnsaio\perfil
.\Cofre-Setup-v1.1.1.exe /ROOT=C:\DomusEnsaio\Programa /DATAROOT=C:\DomusEnsaio\Dados\Cofre `
  /SERVICEID=cofre-ensaio /PORT=7329 /SIMULATEFAILURE            # a volta automática
```

`/SKIPTAILSCALE` deixa o Tailscale de fora; `/NOTRAY` não abre a bandeja no fim; `/RESULTFILE=<arq>`
grava `ok|<versão>` ou `erro|<motivo>` (a atualização pelo app, I3). Com `/VERYSILENT
/SUPPRESSMSGBOXES`, o instalador roda sem telas e termina com código 1 na falha.

**Atualizar pelo app no ensaio, sem publicar release.** O ensaio ganha as tarefas
`\Domus\Cofre\Atualizar-cofre-ensaio` e `Bandeja-cofre-ensaio`. Para o aviso, o back do ensaio precisa
de uma lista de releases falsa: um servidor local que responda `GET /repos/Arthur-Luciani/financas/releases`
com a release nova e os nomes dos assets, apontado por um `config\cofre.yml` na pasta da versão no ar
(`versoes\vX.Y.Z\config\cofre.yml`, lido pelo Spring ao subir):

```yaml
cofre:
  update:
    api-base-url: http://127.0.0.1:8099
```

O ensaio também precisa de um `atualizacao.properties` (qualquer token: o servidor local não confere).
Para o download, troque à mão o argumento da tarefa, acrescentando `-InstallerPath` com o instalador
local (com o `.sha256` ao lado, ele é conferido); a próxima atualização recria a tarefa sem ele:

```powershell
$t = Get-ScheduledTask -TaskPath \Domus\Cofre\ -TaskName Atualizar-cofre-ensaio
$t.Actions[0].Arguments += ' -InstallerPath "C:\DomusEnsaio\Cofre-Setup-v1.1.1.exe"'
Set-ScheduledTask -InputObject $t
```

O mesmo vale para a falha (`-SimulateFailure` no argumento da tarefa).

Os mesmos passos pelos scripts, sem o instalador:

```powershell
.\deploy\install.ps1 -Root C:\DomusEnsaio\Programa -DataRoot C:\DomusEnsaio\Dados\Cofre `
  -ServiceId cofre-ensaio -Port 7329 -UserProfile C:\DomusEnsaio\perfil
.\deploy\update.ps1 -Root C:\DomusEnsaio\Programa -DataRoot C:\DomusEnsaio\Dados\Cofre `
  -ServiceId cofre-ensaio -Port 7329 -PackageDir build\cofre-v1.0.1
.\deploy\setup.ps1 -Mode Uninstall -Console -Root C:\DomusEnsaio\Programa -RemoveData
```

## Montar uma versão e o instalador

No PowerShell, na raiz do repositório:

```powershell
cd back; mvn -B package -DskipTests; cd ..       # o jar (com o front)
.\installer\build-runtime.ps1                     # build\runtime (jlink, ~53 MB)
.\installer\package.ps1                           # build\cofre-vX.Y.Z (jar + runtime, ~89 MB)
.\installer\smoke-test.ps1                        # sobe na 7329 com o runtime e confere o health
.\installer\build.ps1 -PackageDir build\cofre-vX.Y.Z   # build\instalador\Cofre-Setup-vX.Y.Z.exe + .sha256
```

O `build.ps1` compila a bandeja (o `csc` do .NET Framework 4 que vem no Windows) com o nome e o ícone do
manifesto, baixa o WinSW conferido, gera os `#define` do `domus.iss` a partir do `app.json` e roda o
Inno Setup sempre na versão fixada, a 6.7.3, de uma pasta própria (`%LOCALAPPDATA%\Programs\Inno Setup 6.7.3`):
na primeira vez, o `get-inno.ps1` baixa a 6.7.3, confere o SHA256 e a instala lá só para o usuário. Outro Inno
da máquina (o runner do CI traz o dele) não é usado nem mexido. No CI, o job Windows faz o
mesmo em todo PR que mexe em `deploy/`, `installer/`, `back/` ou `front/` e guarda o `.exe` como
artefato por 2 dias; a release (`release.yml`, job `installer`) anexa o `.exe` e o `.sha256`.

A lista de módulos do runtime está em `installer/runtime-modules.txt`. O ícone (`deploy/app.ico`, de
16 a 256 px) sai do `front/public/favicon.svg` pelo `installer/gen-icon.mjs` (instruções no próprio
arquivo); rode de novo só se a marca mudar.

## O que o CI roda

Cada execução gasta minutos (ou fila, no runner do PC), então o CI só roda o que pode pegar algo novo
(#211). Os workflows estão em `.github/workflows/`.

| Quando | O que roda |
|---|---|
| PR comum | `build` (front + back, todos os testes), `docs`, `pr-title`; mais `windows` se mudou `deploy/`, `installer/`, `back/pom.xml` ou os workflows, `comprovar-pr` se mudou o script, a demonstração ou o `demo.ps1`, `e2e` se mudou `back/`, `front/` ou `tools/e2e/` (as jornadas do Playwright sobre a demonstração, com o jar do `build`; #174), e `nuvem` se mudou o `tools/nuvem/`, o `back/pom.xml`, um `package*.json` do front ou do `tools/` ou o `.claude/settings.json` |
| PR do release-please (`release-please--*`) | nada: só muda versão e changelog, e o código já foi testado no PR dele |
| Push para a `main` (merge) | `build` e `docs`; o `windows`, o `comprovar-pr`, o `e2e` e o `nuvem` já passaram no PR |
| Árvore já testada, em PR ou push (job `ja-testado`) | só `docs` e `pr-title`: o `build`, o `e2e`, o `windows`, o `comprovar-pr` e o `nuvem` pulam (veja abaixo) |
| Merge do PR de versão na `main` | só `docs`: o commit muda só a versão e o CHANGELOG |
| Release (workflow `Release`) | a cada push na `main` o `release-please`; ao criar a release, `package` (o jar, sem os testes: o CI do mesmo commit os roda) e `installer` (runtime, pacote, fumaça e `.exe`) |
| Segunda-feira e à mão (workflow `Mutação`) | o PIT nos pacotes `domain` (#175), com o relatório HTML no artefato `relatorio-pit`; não bloqueia PR nem tem meta de pontuação |
| PR fechado (workflow `Anexos do PR`) | `limpar`, exceto nos PRs do Dependabot e do release-please |
| Push para a `main` e à mão (workflow `Harness score`) | o [harness-score](https://github.com/paladini/harness-score) (versão fixada no workflow), com o relatório no resumo da execução; o SVG do badge do README vai para a branch `badges`, só quando muda (#551). No PR que mexe no workflow, só mede |
| Portão, comentário de parecer, merge numa entrega, plano na `main`, comando na issue (`/piloto …`, `/seguir`), evento da sessão, issue fechada e de hora em hora (workflow `Piloto`) | o `tools/piloto.mjs`, no runner do GitHub (veja [O Piloto](#o-piloto)) |

Uma mudança só em `back/src` ou `front/src` não roda o `windows`: o pacote, a fumaça e o instalador são
refeitos na release. Todos os jobs têm `timeout-minutes`, para um job travado não segurar o runner.

O jar é montado uma vez por PR, no `build`, que o sobe como o artefato `jar` (um dia). O `e2e`, o
`windows` e o `comprovar-pr` o baixam em vez de rodar o `mvn package` de novo (#448). O `pc-linux` e o
`pc-windows` são o mesmo PC, e uma segunda compilação disputava a CPU com o `build`.

**Já testado** (#448). Dois commits com os mesmos arquivos têm a mesma árvore (`git rev-parse
HEAD^{tree}`). No fim de um CI verde, o job `registrar` deixa o artefato `testado-<árvore>`, que vale 30
dias. No começo de cada CI, o job `ja-testado` (`tools/ja-testado.mjs`) procura esse artefato pela API, que
busca no repositório inteiro, e só o aceita se veio de uma execução do workflow CI que terminou verde. O
caso comum é o PR final de uma entrega e o merge na `main`, quando a `main` não andou desde o último CI: o
código é o mesmo que a etapa já testou. Se a `main` andou, a árvore é outra e tudo roda. Os jobs que
dependem dos arquivos mudados (`windows`, `nuvem`, `comprovar-pr`) seguem a mesma regra de antes: rodaram
no PR que mexeu neles. Num erro da API, o `ja-testado` não pula nada.

## O CI no PC

Os minutos do GitHub Actions num repositório privado são contados (o job Windows em dobro, e todo job
curto vale ao menos 1 minuto); os de um runner próprio, não. Por isso o CI pode rodar no PC, em dois
runners: um **Windows** nativo (o job `windows` do CI e o `installer` da release) e um **Linux** no WSL2
(todos os `ubuntu-latest`). Quem escolhe são duas variáveis do repositório (#209):

| Variável | Valor para o PC | Sem a variável |
|---|---|---|
| `RUNNER_LINUX` | `["self-hosted","Linux","X64"]` | `ubuntu-latest` |
| `RUNNER_WINDOWS` | `["self-hosted","Windows","X64"]` | `windows-latest` |

Ficam em Settings → Secrets and variables → Actions → **Variables**. Ligar é criar as duas; desligar
(PC desligado ou de viagem) é apagá-las: um job à espera de um runner que não está no ar fica na fila
por até 24 horas, então cancele-o e rode de novo depois de apagar. Dá para ligar só uma, por exemplo só
a do Windows, que é a que mais gasta.

**Cache.** No runner do PC os workflows não usam o cache do GitHub (`cache: maven` do `setup-java` e o
`actions/cache` do `frontend-tools`): o `~/.m2` e o `~/.npm` ficam de uma execução para a outra, e salvar
o cache custava quase 2 minutos por PR que mexe no `pom.xml` ou num `package-lock.json` (#446). Nos
runners do GitHub, sem as variáveis, o cache volta sozinho (`runner.environment == 'github-hosted'`).

**Cuidados.** Todo push de qualquer branch roda no PC, com os direitos do usuário do runner (os PRs das
sessões do Claude e do Dependabot também). Por isso o runner Windows roda como um usuário **sem
administrador**, que não lê `C:\ProgramData\Domus\Cofre\dados` (só o serviço e os administradores leem).
O preço: os testes de ACL do Pester pulam sem elevação (rode-os à mão, como administrador, quando mexer
nelas). O repositório nunca pode ficar público com runner próprio. A fumaça sobe na porta de ensaio
(7329): não rode o CI com um ensaio paralelo no ar.

### O runner Windows

1. Como administrador: um usuário local só para ele e a política de scripts (o runner roda os passos
   `powershell` como script; os scripts do repositório não têm assinatura):
   ```powershell
   $senha = Read-Host -AsSecureString 'Senha do runner-ci'
   New-LocalUser runner-ci -Password $senha -PasswordNeverExpires -AccountNeverExpires
   Set-ExecutionPolicy RemoteSigned -Scope LocalMachine
   git config --system core.longpaths true
   Install-PackageProvider NuGet -MinimumVersion 2.8.5.201 -Force -Scope AllUsers
   Install-Module Pester -RequiredVersion 5.9.1 -Scope AllUsers -Force -SkipPublisherCheck
   ```
   O Pester fica instalado na máquina toda e na versão exata: sem ele o job `windows` o baixa com
   `-MinimumVersion 5.5`, que hoje traz o Pester 6, para o qual a suíte não foi feita.
   O Git, o Maven e o `gh` precisam estar no PATH **da máquina** (não só no do seu usuário); o Java, o
   Node e o Inno Setup o próprio job baixa (o Inno, pelo `get-inno.ps1`, no perfil do `runner-ci`).
2. No GitHub: Settings → Actions → Runners → **New self-hosted runner** → Windows, x64. A página traz os
   comandos de download com a versão e o SHA256 do dia; rode-os num PowerShell de administrador em
   `C:\actions-runner`.
3. Configure como serviço, com o usuário do passo 1 (o token é o da mesma página e vale uma hora):
   ```powershell
   cd C:\actions-runner
   .\config.cmd --url https://github.com/Arthur-Luciani/financas --token <TOKEN> --name pc-windows `
       --runasservice --windowslogonaccount "$env:COMPUTERNAME\runner-ci" --windowslogonpassword <SENHA>
   ```
   O serviço (`actions.runner.*`) sobe com o Windows, sem login. Os rótulos `self-hosted`, `Windows` e
   `X64` vêm sozinhos.

### O runner Linux (WSL2)

1. Se ainda não tem: `wsl --install -d Ubuntu`. No Ubuntu, ligue o systemd (o serviço do runner precisa
   dele) e reinicie o WSL (`wsl --shutdown` no Windows):
   ```bash
   printf '[boot]\nsystemd=true\n' | sudo tee /etc/wsl.conf
   ```
2. As ferramentas que os jobs usam e o runner do GitHub não traz (Java e Node o job baixa):
   ```bash
   sudo apt update && sudo apt install -y git maven jq curl unzip gh
   npx -y playwright@latest install-deps chromium   # as bibliotecas do Chromium do comprovar-pr
   ```
3. No GitHub: **New self-hosted runner** → Linux, x64; rode os comandos de download em `~/actions-runner`
   e configure como serviço:
   ```bash
   ./config.sh --url https://github.com/Arthur-Luciani/financas --token <TOKEN> --name pc-linux
   sudo ./svc.sh install && sudo ./svc.sh start
   ```
   Um runner roda um job por vez; o CI tem até cinco jobs Linux por push, que entram em fila. Para
   paralelizar, repita o passo 3 noutra pasta (`~/actions-runner-2`, `--name pc-linux-2`).
4. O WSL desliga quando não há terminal aberto. Para ele subir com o Windows e ficar no ar, uma tarefa
   agendada (PowerShell de administrador, com o seu usuário, que é o dono da distribuição):
   ```powershell
   $acao = New-ScheduledTaskAction -Execute 'wsl.exe' -Argument '-d Ubuntu --exec sleep infinity'
   $tarefa = New-ScheduledTask -Action $acao -Trigger (New-ScheduledTaskTrigger -AtStartup) `
       -Settings (New-ScheduledTaskSettingsSet -ExecutionTimeLimit 0 -AllowStartIfOnBatteries)
   Register-ScheduledTask 'Runner do CI (WSL)' -InputObject $tarefa -User $env:USERNAME -Password (Read-Host 'Sua senha')
   ```

Para conferir: Settings → Actions → Runners mostra os dois como **Idle**. Crie as variáveis e abra (ou
rode de novo) um PR: os jobs aparecem com o nome do runner (`pc-linux`, `pc-windows`) no log.

## O Claude Code na nuvem

Uma sessão do Claude Code na nuvem (claude.ai/code) começa num contêiner Linux novo, com o JDK 21 e um
Node antigo. Para ela rodar o que o `CLAUDE.md` pede antes do PR, o hook `SessionStart` do
`.claude/settings.json` chama o `tools/nuvem/preparar.sh` (#213). O hook só age com
`CLAUDE_CODE_REMOTE=true`, então não faz nada no Windows.

O script:

- baixa o **JDK** (Temurin) da versão `java.version` e o **Node** e o **npm** do `nodeVersion` e do
  `npmVersion` do `back/pom.xml`. Ele não escreve versão nenhuma: subir o JDK ou o Node no pom basta;
- roda o `npm ci` em `front/` e em `tools/` (só quando o lockfile mudou) e instala o **Chromium** que o
  Playwright de `tools/package.json` pede;
- exporta o `JAVA_HOME` e o `PATH` para a sessão e confere tudo: a versão do `java`, do `node` e do `npm`
  contra o pom, o Maven, e o `node tools/comprovar-pr.mjs checar` sem falta.

Instala em `~/.cache/cofre-ferramentas` (o log fica em `preparar.log` ali) e, quando já está tudo na
versão certa, termina em segundos. Roda ao iniciar e ao retomar a sessão. A saída vai para o contexto
da sessão: se algum passo falhar, a sessão sabe o que não roda e diz isso no PR, em vez de supor que
passou. Uma falha no JDK, no Node ou no `npm ci` para o script; a do Chromium não, só o `comprovar-pr`
fica de fora e o resto é conferido. Rodar à mão:
`bash tools/nuvem/preparar.sh` (sai com 1 se algo não bater).

**Configurar o ambiente** (menu do ambiente no título da sessão → Editar):

- **Script de configuração**: vazio. O trabalho é do hook, versionado no repositório.
- **Acesso à rede**: o nível padrão, com os gerenciadores de pacote, já deixa passar o JDK
  (`api.adoptium.net` e o GitHub), o Node (`nodejs.org`), o Maven Central e o npm. Falta o Chromium:
  adicione `cdn.playwright.dev` em **Domínios permitidos**, com a caixa dos gerenciadores de pacote
  marcada. Os passos estão em
  [Cloud environments](https://code.claude.com/docs/en/cloud-environments#network-access).
- **Segredos e variáveis de ambiente**: nenhum. A nuvem não tem os dados reais nem as credenciais do
  Pluggy, e os testes não chamam nada de fora.

O job `nuvem` do CI roda o mesmo script numa pasta vazia e depois compila o back (`mvn test-compile`) e
roda o ESLint do front com o que ele instalou, sempre que mudam o script, as versões que ele lê ou o hook
(veja [O que o CI roda](#o-que-o-ci-roda)). Os testes ficam com o `build`, que os roda no mesmo commit
(#446). Ele prova que o script funciona e segue o pom; a máquina do CI não é a da nuvem (sem o proxy e
sem a lista de domínios).

## O Piloto

O workflow `Piloto` (`.github/workflows/piloto.yml`, ADR-0037 e [ADR-0049](adr/0049-piloto-legivel.md),
[#299](https://github.com/Arthur-Luciani/financas/issues/299) e [#514](https://github.com/Arthur-Luciani/financas/issues/514))
é a orquestração do trabalho grande que anda sozinho: decide **quando** uma etapa entra na entrega e **qual** roda
em seguida, sem LLM. O YAML só chama `node tools/piloto.mjs`; a lógica está nesse arquivo, e a decisão é a
`transicao(estado, evento, contexto)`, uma função pura testada em `tools/piloto.test.mjs` com a tabela de transições do
[plano](plan/piloto-legivel.md). Roda no `ubuntu-latest` do GitHub, nunca no runner do PC (a orquestração não pode
depender do PC ligado), e sempre com o `tools/piloto.mjs` da `main`. O fluxo e os marcadores estão no
[`processo.md`](plan/processo.md), item 7.

**O estado.** Cada issue do Piloto tem um `estado/<N>.json` na branch **`piloto`**, que guarda só isso (como a
`pr-assets` guarda só anexos) e não tem histórico em comum com a `main`: ela nasce, na primeira gravação, de um commit
sem pai com um `README.md`. O arquivo diz o estado (`discovery`, `aguardando_plano`, `disparada`, `executando`,
`parada`, `em_revisao`, `debrief`, `entrega_aberta`, `pausada` ou `concluida`), a etapa, desde quando, as tentativas, a entrega,
o PR, o comentário do painel, a sessão, a pergunta em aberto, a resposta, os artefatos do simulator (`artefatos`:
`[{ tipo, url, em }]`, o `tipo` em `mapa`, `prova` ou `debrief`), a prova do debrief (`provaDoDebrief`: `null`,
`pendente`, `pedida` ou `respondida`) e as últimas 200 transições. `discovery` é a issue que já tem artefato, mas ainda
não pediu o `/piloto iniciar`: o vigia a ignora, e o `iniciar` parte dela como da issue sem estado, guardando os
artefatos. `debrief` é a entrega com todas as etapas mergeadas, esperando o debrief antes do PR final (veja "O debrief
da entrega", abaixo). **Só o workflow
escreve**, com o `GITHUB_TOKEN`, pela API de conteúdo (`PUT /contents/estado/<N>.json` com o `sha`); o grupo de
`concurrency` processa um evento por vez, e o commit na `piloto` não dispara o CI. Cada transição é um commit
`piloto: #<N> <de> → <para> (<evento>)`, então "em que pé está a #N?" se responde com
`git show origin/piloto:estado/<N>.json`, e o histórico com `git log origin/piloto -- estado/<N>.json`. Não edite à
mão. A etapa da vez continua sendo o primeiro item sem `[x]` do checklist, que o workflow marca no merge.

| Evento | O que faz |
|---|---|
| `workflow_run` do CI de um PR com base `entrega/*`, ou um comentário com `<!-- conferir-contrato: … -->` num PR | **Portão** (o `if` do job pula o CI dos outros PRs, e o do `workflow_run` sem `pull_requests`, sem gastar minutos: o portão não agiria neles, e o vigia passa todo PR de etapa aberto pelo portão a cada hora; #528): se o PR é da etapa da vez, com base `entrega/*`, CI verde no SHA atual, parecer `aprovado` para esse SHA e `Revisar: não`, a issue em `em_revisao` recebe o `aprovado`: squash na entrega, a branch da etapa apagada (a `entrega/*` e a de fork ficam; falha ao apagar é só aviso), o `[x]` e a próxima sessão disparada (ou, se era a última, a sessão do debrief, que antecede o PR final). Tudo no mesmo job, porque o que o `GITHUB_TOKEN` faz não dispara outros workflows |
| `pull_request` fechado e mergeado, base `entrega/**` | O merge do usuário numa etapa `Revisar: sim` (`mergeada`): marca o `[x]` e dispara a próxima ou, na última, a sessão do debrief |
| `issue_comment` numa issue (não PR), do dono do repositório, com `/piloto` ou `/seguir` | **Os comandos** (veja abaixo): a primeira linha vira `iniciar`, `seguir`, `pausar`, `status` ou `prova`, e o App reage no comentário |
| `issues` fechada | A issue com estado vai para `concluida` |
| `repository_dispatch` com `event_type: piloto` | **Os eventos da sessão** (`comecei`, `parei`, `pr`, `artefato` e `prova`; veja abaixo): a sessão da etapa diz que começou, que parou com uma pergunta ou que abriu o PR, e a issue anda na tabela; a do simulator diz que publicou um artefato ou manda o resultado de uma prova. Outro `event_type` é ignorado |
| `schedule` (de hora em hora, no minuto 17) e `push` na `main` em `docs/plan/**` | **Vigia**: lê os estados da branch `piloto` e entrega o relógio a cada issue. Redispara a sessão pedida há mais de 1 hora sem `comecei`, a que está em `executando` sem sinal há mais de 6 horas e a do PR de etapa parado há mais de 2 horas por motivo da sessão (CI vermelho, parecer reprovado ou ausente, conflito), somando uma tentativa; na terceira, a issue vai para `parada` com uma pergunta do próprio Piloto. O `debrief` sem o link há mais de 6 horas abre o PR final sem ele, sem nova tentativa. Também cobre o evento perdido na fila: o PR em revisão que passa no portão é mergeado, o já mergeado segue, a issue fechada vai para `concluida` e a que esperava o plano é disparada quando ele chega à `main` |
| `workflow_dispatch` | Com o número de uma issue, o mesmo que o `/piloto iniciar`: confere o contrato e dispara, espera o plano (`aguardando_plano`) ou, com o PR da etapa aberto, vai para `em_revisao`; sem número, roda o vigia |

**Segredos do repositório** (Settings → Secrets and variables → Actions → Secrets; os do gatilho criados na etapa 6
da #299, os do App na #514):

| Segredo | O que é |
|---|---|
| `PILOTO_GATILHO_URL` | a **Fire URL** do gatilho de API da tarefa agendada "etapa" (`https://api.anthropic.com/v1/claude_code/routines/<id>/fire`) |
| `PILOTO_GATILHO_TOKEN` | o token desse gatilho (aparece uma vez, ao gerar) |
| `PILOTO_APP_ID` | o **App ID** (ou o **Client ID**) do GitHub App do Piloto, da página do App |
| `PILOTO_APP_CHAVE` | a chave privada do App, o conteúdo inteiro do `.pem` (de `-----BEGIN` a `-----END … KEY-----`) |

O token pessoal que abria o PR final saiu com o App: depois do merge da #514, apague o segredo dele (o que vinha
depois do `PILOTO_GATILHO_TOKEN` nesta tabela) e revogue o token no GitHub.

Sem os segredos o workflow **não falha**: grava o estado e deixa um `::warning::` no log dizendo o que foi pulado. Sem
os do gatilho, o disparo; sem os do App, o Piloto fala na issue com o `GITHUB_TOKEN` (como `github-actions`) e não
abre o PR final (o aviso de entrega pronta diz para abrir `entrega/<N>-…` → `main` à mão).

**O GitHub App do Piloto.** Quem fala na issue é um GitHub App pessoal, com nome e avatar próprios: o painel, a
parada, a recusa e o aviso de entrega saem com o nome dele, e não com o do usuário. O token dele também abre o PR
final, que assim roda o CI (o que o `GITHUB_TOKEN` abre não dispara outros workflows). O merge na entrega, o `[x]` e
o estado continuam com o `GITHUB_TOKEN` (ADR-0049). O `piloto.yml` pede o token a cada execução
(`actions/create-github-app-token`), só quando o `PILOTO_APP_ID` existe, e o passa ao `tools/piloto.mjs` como
`PILOTO_APP_TOKEN`; se esse passo falhar (chave errada, App sem instalação), o job segue sem o token, com o aviso. Para
criar, uma vez:

1. GitHub → Settings (da conta) → Developer settings → GitHub Apps → **New GitHub App**. Nome: o que quiser (a
   sugestão é `cofre-piloto`); Homepage URL: a do repositório; **Webhook**: desmarque **Active** (o App não recebe
   eventos, só dá o token).
2. **Repository permissions**: `Issues: Read and write`, `Pull requests: Read and write`, `Contents: Read-only`
   (`Metadata: Read-only` vem junto). Nada mais. **Where can this GitHub App be installed?**: **Only on this account**.
3. **Create GitHub App**. Na página dele, anote o **App ID** e, em **Private keys**, **Generate a private key** (baixa
   o `.pem`).
4. **Install App** → a sua conta → **Only select repositories** → `financas`.
5. Grave os dois segredos (`PILOTO_APP_ID` e `PILOTO_APP_CHAVE`, tabela acima) e apague o `.pem` baixado.

Para conferir: Actions → Piloto → Run workflow sem número (o vigia) e veja no log o passo `app` rodar, sem o aviso
`PILOTO_APP_TOKEN ausente`.

**O que o App escreve na issue.** Um **painel** (`<!-- piloto:painel -->`), criado no primeiro efeito `painel` e
editado no lugar depois, pelo id guardado em `painel` no estado (se ele sumiu, nasce outro): a primeira linha diz o
estado em palavras, com um emoji, a etapa (`k de n`) e há quanto tempo; depois a sessão, a entrega e o PR; uma tabela
das etapas com o título do checklist, ✅ (feita), ▶️ (a da vez, andando), ⏸️ (a da vez, parada ou pausada) ou — e o PR
de cada uma (os mergeados na entrega e o do estado); a seção **Artefatos**, com uma linha por artefato (o tipo, o link
e o dia) e a linha "Prova do debrief: pendente | pedida | respondida"; e, por último, os comandos que valem no estado.
A **parada**
(`<!-- piloto:parada etapa=<k> -->`) tem formato fixo: o título "⏸️ Etapa k parada: preciso de uma decisão", a
pergunta e o porquê, uma tabela das opções com a recomendada em negrito, a resposta pronta (`/seguir <letra>`) e, num
`<details>`, o que já foi feito e a branch. A **recusa** do `iniciar` lista o que falta no contrato; o **aviso de
entrega** dá o número do PR final e o link do debrief (ou diz que ele não chegou no prazo). A **prova** (`<!-- piloto:prova id=<id> -->`) tem o título com a área e a
origem, o link do artefato, o placar e uma linha por questão (✅ ou ❌, o resumo, a resposta e a certeza); na errada,
a certa, o "por quê" e o destino ("eu não sabia" ou "o sistema está estranho", com a ideia aberta); "sei e errou" sai
com ⚠️ e em negrito. Para cada "o sistema está estranho", o App abre uma **`ideia`** com o título "O sistema está
estranho: <resumo>" e o corpo do formulário de ideia (Motivação, O que explorar, Em aberto), com o marcador
`<!-- piloto:ideia prova=<id> questao=<q> -->`; a ideia que já existe com o mesmo marcador não se repete. O texto que
veio da sessão entra numa linha, sem comentário HTML e com cada menção (`@nome`) entre crases. O **aviso de revisão**
(`<!-- piloto:revisar etapa=<k> pr=<n> -->`) diz que o PR da etapa passou nos portões e só falta o merge do dono
(`Revisar: sim`). Os textos são as funções `textoDoPainel`, `textoDaParada`, `textoDaRecusa`, `textoDaEntrega`,
`textoDaRevisao`, `textoDaProva` e `textoDaIdeia` do `tools/piloto.mjs`, com o Markdown fixado nos testes.

**Quando o Piloto marca o dono** ([#654](https://github.com/Arthur-Luciani/financas/issues/654)). Nos três momentos em
que a entrega espera por ele, o App cita o dono do repositório (`@<dono>`, o primeiro pedaço do `GITHUB_REPOSITORY`, o
mesmo que é o único a comandar o Piloto), e o GitHub o avisa no celular e por email, de graça e sem LLM: na
**parada** (das duas origens, o `parei` da sessão e a pergunta do próprio Piloto na última tentativa), a menção vem
antes do título (`@dono, a etapa k parou e espera a sua decisão.`), para aparecer na notificação; no **aviso de
entrega**, a menção abre o texto com o PR final, e o App pede a revisão do dono no PR final que acaba de abrir
(`POST /pulls/{n}/requested_reviewers`, que o põe em "Review requested"; a falha desse pedido é só um `::warning::`, e
o PR final que já existia não pede de novo); e no **aviso de revisão**, quando o único portão que falta a um PR de etapa
é o `Revisar: sim` e a issue está em `em_revisao` com esse PR. O aviso de revisão sai uma vez por PR: antes de
escrever, o Piloto procura o marcador nos comentários da issue, e o CI de outro push, outro parecer ou o vigia de hora
em hora não o repetem. Só comentário **novo** notifica (menção em texto editado não), então o painel, editado no lugar,
nunca leva menção. Sem o App, a menção sai igual pelo `GITHUB_TOKEN`, e o PR final continua sem ser aberto. Pedir a
revisão usa a permissão `Pull requests: Read and write` do App, que ele já tem (passo 2 da criação, acima). Num
repositório de organização o dono seria a organização, que não recebe menção; o Piloto é de um usuário só (ADR-0037), e
isso não é tratado. O aviso pelo OpenBot (`notificar-openbot.yml`, #610) continua como está.

**A ordem dos efeitos.** A `transicao` devolve os efeitos como dados (`mergear`, `marcar`, `pr_final`, `debrief_no_pr_final`, `ideias`,
`comentar`, `painel`, `reagir`, `disparar`), e o `executar` os faz sempre assim: todos menos o `disparar`, a gravação do estado e
o `disparar` por último (e, se o gatilho devolveu a URL da sessão, uma segunda gravação com ela). Se algo falha antes
da gravação, a transição não é gravada, e o próximo evento ou o vigia a refaz; se o disparo falha, o estado já diz
`disparada`, e o relógio redispara depois de 1 hora.

**O disparo.** `POST` na Fire URL com `Authorization: Bearer`, `anthropic-beta: experimental-cc-routine-2026-04-01`,
`anthropic-version: 2023-06-01` e o corpo `{"text": "Issue #<N>"}`. O texto chega à sessão embrulhado num bloco
`<routine-fire-payload>`, como dado não confiável: o prompt da tarefa "etapa" precisa mandar ler o número da issue
dali, senão a sessão o trata como contexto inerte (o prompt está na etapa 6 do plano). O endpoint é um recurso em
pesquisa e o cabeçalho `anthropic-beta` tem data; se mudar, ajuste em `tools/piloto.mjs` (`disparar`).

**Os eventos da sessão.** A sessão da etapa não comenta na issue: avisa o workflow com um `POST
/repos/{owner}/{repo}/dispatches` (`gh api repos/{owner}/{repo}/dispatches --input <arquivo.json>`, resposta `204`), com o token do GitHub da sessão
(pede escrita no repositório). O evento não aparece em lugar nenhum além do log do `piloto.yml`. O payload:

```json
{ "event_type": "piloto",
  "client_payload": { "issue": 514, "etapa": 2, "evento": "parei", "dados": { "pergunta": {
    "texto": "…?", "porque": "…", "opcoes": [{ "letra": "A", "texto": "…", "recomendada": true }],
    "feito": "…", "branch": "feat/514-…" } } } }
```

`comecei` é a reserva (o estado vai de `disparada` a `executando`, e o vigia só pede outra sessão depois de 6 horas
sem sinal) e não leva `dados`; `parei` leva a pergunta, com o texto e ao menos uma opção, e leva a issue a `parada`;
`pr` leva `dados.numero` e a issue a `em_revisao`, de onde o portão e o merge a fazem andar. A issue, a etapa e o evento
são obrigatórios, e a etapa tem de ser a do estado (`eventoDaSessao` em `tools/piloto.mjs`); o payload que falha é só um
`::warning::` no log, com o estado intacto. O GitHub aceita até 10 propriedades no topo do `client_payload`, então tudo
o que é da pergunta vai em `dados`. Se o `dispatches` falha 3 vezes, a sessão encerra sem comentar, e o relógio a pede
de novo. A sessão não sabe a própria URL: quem a guarda no estado é o workflow, com a resposta do gatilho.

O `artefato` e a `prova` vêm das sessões do simulator (o discovery, o `curta`, a leitura da prova do debrief), não
levam etapa e valem sem estado. O `artefato` leva `dados.tipo` (`mapa`, `prova` ou `debrief`) e `dados.url`
(`https://claude.ai/artifact/<id>` ou `https://claude.ai/code/artifact/<id>`): numa issue sem estado, cria o estado
`discovery` e o painel; com estado, entra em `artefatos` (a mesma URL não se repete), e o painel o mostra. O de
`tipo: debrief` em `debrief` abre o PR final (veja "O debrief da entrega"). A `prova`
leva o resultado, campo a campo, e o App monta o comentário (a sessão não manda Markdown):

```json
{ "event_type": "piloto", "client_payload": { "issue": 512, "evento": "prova", "dados": {
  "id": "537-mapa-classificacao-1", "origem": "discovery", "area": "classificação",
  "artefato": "https://claude.ai/artifact/…",
  "questoes": [ { "id": "regra-muda", "resumo": "…", "resposta": "…", "certeza": "sei", "acertou": false,
                  "certa": "…", "porque": "…", "destino": "estranho" } ] } } }
```

A `origem` é `discovery`, `bug`, `debrief` ou `avulsa`; de 1 a 10 questões, cada uma com `id`, `resumo` e `resposta`
(até 300 caracteres), `certeza` (`chute`, `acho` ou `sei`) e `acertou`; na errada, `certa` (até 300), `porque` (até
1500, vazio vale) e `destino` (`nao_sabia` ou `estranho`). O que passa dos limites ou falta é recusado com um
`::warning::`. A `prova` abre as ideias e comenta em qualquer estado; sem estado, não cria estado (não há painel a
manter); com estado, atualiza o painel, e a de `origem: debrief` deixa a prova do debrief `respondida`.

**Quem pode liberar.** Só vale como parecer o comentário de `OWNER`, `MEMBER` ou `COLLABORATOR` do repositório, e o
`sha=` do marcador tem de ser o do `head` do PR (ao menos 7 caracteres): um push depois do parecer o invalida. A
sessão comenta com a conta do usuário, então passa.

**Os comandos.** O usuário conversa com o Piloto por comentário na issue. Vale só o comentário do dono do repositório
(`author_association` `OWNER`) numa issue, não num PR; e só a **primeira linha** é o comando, sem diferenciar
maiúsculas (`lerComando` em `tools/piloto.mjs`):

| Comando | O que faz |
|---|---|
| `/piloto iniciar` | a issue entra no Piloto (o `iniciar`; veja "Entrar no Piloto", abaixo) |
| `/seguir <decisão>` | destrava a `parada`: o texto depois da palavra (e o resto do comentário, que é contexto) vai para `resposta`, e a sessão seguinte o lê; `/seguir` sozinho segue a opção recomendada |
| `/piloto pausar` | para de disparar sessões (`pausada`, guardando o estado de antes); `/piloto iniciar` recomeça |
| `/piloto status` | atualiza o painel, sem mudar o estado |
| `/piloto prova` | em `entrega_aberta` ou `concluida`, com o artefato `debrief` e a prova dele não `respondida`: pede a sessão que lê as respostas do debrief (a mesma tarefa "etapa", que acha o pedido pelo `provaDoDebrief: pedida`); repetir com `pedida` pede de novo |

Comando que a tabela aceita ganha a reação 👀 do App; o que ela recusa (um `/seguir` fora de `parada`, um
`/piloto iniciar` numa issue que já está no Piloto ou fechada, um `/piloto status` numa issue fora dele, um
`/piloto pausar` em `discovery`, um `/piloto prova` sem o debrief) ganha 😕 e
um `::warning::` no log, sem mudar nada. Comentário de outra pessoa, de PR, ou que não começa por um comando não
roda nada (o `if` do job já filtra o autor e o texto). O comando sem reação nenhuma depois de alguns minutos se perdeu
na fila do `concurrency` (o GitHub guarda um só run pendente por grupo): comente de novo. O painel lista, no fim, os comandos que valem no estado. O
milestone **Piloto** não tem mais papel nenhum: quem diz se a issue está no Piloto é o `estado/<N>.json` (ADR-0049).

**Entrar no Piloto.** Comente `/piloto iniciar` na issue, ou Actions → Piloto → Run workflow, com o número da issue.
A issue grande cujo plano ainda não está na `main` fica em `aguardando_plano`, e o merge do plano começa a primeira
etapa. A resposta do gatilho (a URL da
sessão) aparece no log (`Disparada a sessão da #N: https://claude.ai/code/…`) e fica no estado. Com a issue já no
Piloto, o pedido é recusado com um aviso no log e nada muda; em `pausada`, ela recomeça como uma issue sem estado
(guardando o painel e o histórico). A issue reaberta, que ficou em `concluida` quando foi fechada, volta do mesmo
jeito: `/piloto iniciar` traz de volta a issue reaberta, sem apagar o `estado/<N>.json` à mão. Issue fechada, ou sem
etapa pendente, não entra.

**O contrato da issue.** Antes de entrar, o `iniciar` confere a issue (`contratoDaIssue` em `tools/piloto.mjs`):
`## Etapas` com ao menos um item (com tudo em `[x]` a issue é uma entrega esperando o PR final), `## Pronto quando`
com texto (placeholder de formulário e comentário HTML não contam), `## Em aberto` vazio ou começando por "Nada",
"Nenhum(a)" ou "Sem pendências" (`_No response_` conta como vazio; `Pronto quando` e `Em aberto` valem também como
`###`, que é o que o formulário de issue do GitHub gera; `Etapas` também, #424), e exatamente um rótulo de tipo entre
`bug`, `melhoria` e `manutenção` (a `ideia` não entra no Piloto). A que falhar não entra: ganha um comentário com o
que falta, nenhum estado é gravado, e o log mostra um `::warning::`. O que a máquina não confere continua por
instrução: comentário que reabre o "Em aberto", "Em aberto" com texto livre que começa por "Nada", e não tocar
`deploy/` nem `installer/`.

**Ler o log.** Cada passo diz o que decidiu: `#N: <de> → <para> (<evento>)` é uma transição gravada;
`#N: <estado>, nada a fazer` é o relógio dentro do prazo; `::warning::#N: o evento … não vale no estado …` é um par
que a tabela não prevê (o estado fica como está); `PR #N: sem merge (motivo)` mostra o primeiro portão que falhou; e
`Vigia: #N: <estado>, <evento>` o que o vigia entregou a cada issue. O erro de uma chamada ao GitHub ou ao gatilho
reprova o job (`::error::`), e o vigia tenta de novo na hora seguinte.

**Parar e destravar.** A sessão que para manda o `parei` com a pergunta, o App a escreve na issue (com a resposta
pronta para copiar), e a issue fica em `parada` esperando o `/seguir <decisão>`, que a leva de volta a `disparada` e
guarda o texto em `resposta`, onde a sessão seguinte o lê. Responder é uma ação só: não há milestone para devolver.

**O simulator.** A skill `piloto-simulator` ([ADR-0051](adr/0051-entender-antes-de-decidir.md)) ensina uma área antes
de decidir: o mapa (`map <área>`) e a prova (`quiz <área>`) saem numa página de caderno, publicada como **artifact
privado** (o link só abre para o dono), um por entrega, com a capacidade `db`: cada resposta fica no banco do artifact
em `prova/<id da questão>`. O visual mora nos modelos `.claude/skills/piloto-simulator/modelos/` (`mapa.html` e
`debrief.html`), que a sessão não edita; ela escreve o conteúdo e a prova, e o `node tools/caderno.mjs montar` os
encaixa. Antes de publicar, `node tools/caderno.mjs medir <página> [--fotos <pasta>]` abre a página no Chromium do
Playwright em 1440×900 e 390×844 e lista as linhas de texto fora da pauta (a correção é no conteúdo, nunca no CSS);
com `--fotos`, salva os prints e o `legendas.json` que o `comprovar-pr publicar <PR> --saida <pasta>` publica. A
página só leva código e dados da demonstração, nunca dado real. Ao publicar, a sessão manda o evento `artefato` com o
link (o painel da issue o mostra); depois de ler as respostas, o evento `prova`, e o App comenta o resultado e abre as
ideias do "o sistema está estranho".

**O debrief da entrega.** Quando a última etapa entra na entrega, o estado vai para **`debrief`** (o `[x]` e o painel),
e o Piloto pede a mesma tarefa "etapa", com o texto `Issue #N`: a skill `etapa` acha o que fazer pelo estado e roda o
`piloto-simulator debrief <N>`, que compara `origin/main...origin/entrega/<N>-<nome>`, lê os Handoffs do plano e
publica o caderno do debrief (o que mudou no modelo, as palavras que entraram e saíram, um caso concreto, o tour de
leitura com os prints dos PRs de etapa e a prova sobre o modelo novo; ADR-0051, item 1). A sessão manda o `artefato`
com `tipo: debrief`, sem `comecei`; ele leva a issue a `entrega_aberta`, com o PR final aberto e a seção `## Debrief`
(o link) logo depois do `Closes #N` (`corpoDoPrFinal` e `comDebrief` em `tools/piloto.mjs`), e a prova do debrief
`pendente`. Se o link não chega em 6 horas (`SEM_SINAL_HORAS`), o vigia abre o PR final sem ele, e não há outra
tentativa: a falha do debrief não trava a entrega. O link que chega depois entra no painel e no corpo do PR final já
aberto, uma vez só. Em `debrief`, o `/piloto pausar` é recusado (da `pausada` sem etapa pendente o `iniciar` não
volta). A issue de uma etapa só não passa pelo debrief (não tem entrega nem PR final).

**A prova depois de um bug.** No `/curta` (e no prompt de sessão), quando o corpo do bug cita uma issue ou um PR
fechado nos 14 dias anteriores, a sessão oferece a prova da área que o bug toca (`piloto-simulator quiz <área>`). É
oferta, não trava; aceita, o resultado vai pelo evento `prova` com `origem: bug`, e o App o comenta na issue.

**O discovery.** A skill `piloto-discovery` (era o `preparar`; [ADR-0051](adr/0051-entender-antes-de-decidir.md),
item 2) é a sessão interativa que leva a issue ao contrato: lê, entende a área, resolve o "Em aberto", fatia e escreve
o plano (`processo.md`, item 7). Para o "Entender", `node tools/area-quente.mjs [--dias <n>] [--ref <ref>]
[--sem-github] [--json]` lê o `git log` da `origin/main` (30 dias por padrão), pega as issues citadas no corpo dos
commits (`Closes`, `Fixes`, `Resolves`, `Refs #N`) e os arquivos mudados, e conta as issues distintas por área (o
contexto do back e o pacote abaixo da camada, `classification` e `classification/rule`, e a pasta de primeiro nível
de `front/src/app/`, `front/rule`; docs, tools, CI e o `front/src/app/api/`, gerado do contrato, não são área). Com o
`gh api` (uma consulta das issues com o rótulo `bug`), conta os bugs e sugere como quente a área com 3 bugs ou mais;
sem nenhuma, a de mais issues; sem o GitHub, diz que não viu os tipos. A decisão de a área ser quente é do usuário. No
clone raso (a nuvem), o script avisa quando a borda do clone cai dentro da janela e diz o `git fetch --shallow-since`
que traz o resto.

## Apêndice: os scripts

| Script | O que faz |
|---|---|
| `deploy/app.json` | O manifesto do app: id, `appId` do instalador, nome, ícone, porta, runtime, argumentos, pastas, banco, primeira instalação e a atualização pelo app (repositório, a API e a tela que a bandeja usa). O único lugar que cita o Cofre. |
| `deploy/DomusDeploy.psm1` | O motor: layout e `install.json`, registro no Domus, pastas e ACLs, portas, WinSW, serviço e o direito de iniciar/parar, Tailscale (`serve`), primeira cópia dos dados, atualização com volta, as tarefas e a atualização pelo app, limpeza, desinstalação. |
| `deploy/setup.ps1` | O motor pela linha de comando, com o protocolo do instalador (`##STAGE`, `##PROGRESS`, `##RESULT`, `##ERROR`). Modos: `Check`, `Install`, `Update`, `Rollback`, `Uninstall`, `Start`, `Stop`, `Tailscale` (só o estado dele, para a tela do instalador), `TailscaleInstall`, `AppUpdate` (a tarefa da atualização pelo app; `-InstallerPath` no ensaio). |
| `deploy/install.ps1`, `deploy/update.ps1` | Atalhos de console sobre o `setup.ps1` (a I1 instalava por eles; servem ao diagnóstico). |
| `deploy/tests/` | Pester 5 no Windows PowerShell 5.1; `Invoke-Pester deploy/tests` como administrador (os de ACL pulam sem elevação). Nada chama o Windows, o Tailscale ou a rede de verdade. |
| `installer/build-runtime.ps1`, `package.ps1`, `smoke-test.ps1` | Runtime `jlink`, a pasta da versão e a fumaça com o orçamento. |
| `installer/build.ps1`, `get-inno.ps1`, `domus.iss` | O instalador: telas no Inno Setup, lógica no motor. |
| `installer/tray/DomusTray.cs`, `Domus.manifest` | A bandeja (C# 5, PerMonitorV2). Lê só o registro do app, o health e o aviso de versão nova. |
| `installer/gen-icon.mjs` | O `deploy/app.ico` a partir do favicon. |
| `tools/piloto.mjs` | A orquestração do Piloto: portão, `[x]`, disparo, PR final e vigia, chamado pelo workflow `Piloto`. Veja [O Piloto](#o-piloto). |
| `tools/area-quente.mjs` | As issues e os bugs por área do código na janela, com a sugestão da área quente para o `piloto-discovery`. Veja [O Piloto](#o-piloto). |
| `tools/invariantes.mjs` | As invariantes do back (os `@Property` do jqwik, com o nome em palavras, o Javadoc e `arquivo:linha`) por área, de um commit (`--ref`) ou comparadas entre a base e a etapa (`--comparar`), para a `etapa` e o `conferir-contrato`. Veja [O Piloto](#o-piloto). |
| `tools/ja-testado.mjs` | O job `ja-testado` do CI: procura a árvore do commit num CI verde e diz se os testes pulam. Veja [O que o CI roda](#o-que-o-ci-roda). |
| `tools/nuvem/preparar.sh` | Prepara uma sessão do Claude Code na nuvem (e o job `nuvem` do CI): JDK, Node, npm e Chromium nas versões do pom e dos lockfiles. Veja [O Claude Code na nuvem](#o-claude-code-na-nuvem). |
