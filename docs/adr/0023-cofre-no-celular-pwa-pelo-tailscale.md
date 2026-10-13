# ADR-0023: O Cofre no celular: PWA pelo Tailscale, sem login

## Status
Proposto (2026-10-12). Plano em [docs/plan/mobile/](../plan/mobile/README.md) (fases M1 a M4). Não muda
o domínio; completa o ADR-0020 (o front) e o ADR-0022 (o jar na 8081) com o acesso pelo celular.

## Contexto
O Cofre roda no PC Windows do usuário: o jar na 8081, o SQLite em `~/.financas/cofre.db`, sem login,
com os dados reais do Pluggy. O usuário quer abri-lo no celular como já faz com o **Stemma**, outro app
pessoal do mesmo PC, instalado como PWA (no repositório `stemma`: `docs/plan/F5-runtime-pwa.md`,
`F5b-instalador.md`, `docs/operacao.md` e as decisões 0002 e 0005).

O que o Stemma fez e funcionou:
- o backend escuta só em `127.0.0.1` e serve a SPA; o acesso de fora é só pelo
  `tailscale serve --bg --https=443 http://127.0.0.1:<porta>`, com o certificado `*.ts.net` que o
  Tailscale emite (o service worker exige HTTPS fora de `localhost`);
- PWA com service worker **só da casca** (HTML, JS, CSS, ícones); API e arquivos de dados nunca no
  cache; aviso "Nova versão disponível · Recarregar" que espera o toque do usuário;
- manifest `standalone`, ícones 192/512, maskable 512, apple-touch 180, gerados de um SVG e
  commitados; "modo app" (sem seleção ao segurar, sem pinça) só quando instalado;
- sem login: a fronteira é o tailnet do usuário.

O que é diferente no Cofre:
- **Os dados são financeiros**, e o app não tem login. Hoje o `cofre.yml` não define
  `server.address`: o Spring escuta em **todas as interfaces**, e qualquer aparelho da mesma rede chega
  em `http://<ip-do-pc>:8081` se o firewall do Windows deixou o `java.exe` passar.
- O front é **Angular 21** (o do Stemma é React com `vite-plugin-pwa`): o equivalente é o
  `@angular/service-worker` (`ngsw`).
- A **443 do tailnet já é do Stemma** neste PC.
- As telas são desktop-first (barra lateral de 236 px, sidebar de correção que não rola, atalhos de
  teclado na Revisão), com alguns ajustes em `max-width: 760px` já feitos.
- O Cofre não precisa de GPU, de Python nem de instalador: é um jar e um JDK. O Stemma virou serviço
  do Windows (WinSW, LocalSystem) por razões que o Cofre não tem.
- O Cofre lê dados e credenciais pelo `user.home` (`~/.financas/cofre.db`, `~/.financas/pluggy.properties`).

## Decisões

### 1. PWA com o `@angular/service-worker`, só da casca
- `provideServiceWorker('ngsw-worker.js', { enabled: !isDevMode(), registrationStrategy:
  'registerWhenStable:30000' })`, `ngsw-config.json` com um `assetGroup` da casca (prefetch) e outro
  dos ícones e fontes (lazy). **Nenhum `dataGroup`**: nada de `/api` passa pelo cache do service worker.
  `navigationUrls` exclui `/api/**`.
- `manifest.webmanifest`: nome "Cofre", `display: standalone`, `start_url` e `scope` em `/`,
  `lang: pt-BR`, cores do papel dos tokens (`--bg`, `--bg-sidebar`), ícones gerados do
  `favicon.svg` (a fechadura) e de um SVG maskable com fundo cheio.
- **Sem dados offline.** O celular não guarda lançamento nenhum: sem `dataGroup`, a API sai com
  `Cache-Control: no-store` (nem o cache HTTP do navegador guarda), e o que fica no aparelho é a casca e
  a preferência de "esconder valores" (`localStorage`). Sem o PC, a casca abre e diz que não alcança o
  Cofre ("Não consegui falar com o Cofre. Confira se o PC está ligado e o Tailscale do celular
  conectado."), com "Tentar de novo".
- **Versão nova**: o `SwUpdate` avisa (`VERSION_READY`) num aviso persistente "Nova versão disponível ·
  Recarregar"; não recarrega sozinho (o usuário pode estar no meio de uma correção). O `index.html`, o
  `ngsw-worker.js`, o `ngsw.json`, o `safety-worker.js` e o `manifest.webmanifest` saem com
  `no-cache`; os arquivos com hash no nome continuam em cache.
- As fontes (Hanken Grotesk e Libre Caslon Text, licença OFL) passam a ser servidas pelo próprio app,
  no lugar do Google Fonts: a casca abre igual sem internet e nenhuma requisição sai para terceiros.
- "Modo app" como o do Stemma, só com `display-mode: standalone`: sem seleção e sem menu ao segurar
  (campos de texto continuam normais), sem zoom de pinça; `viewport-fit=cover` com as margens seguras.
- O desktop em `http://localhost:8081` também ganha o service worker (`localhost` é contexto seguro):
  o mesmo aviso de versão nova e a opção de instalar como app no Chrome ou no Edge.

### 2. Acesso só pelo tailnet, em HTTPS na 8443
- O jar escuta só em `127.0.0.1` (`server.address` no `cofre.yml`). Corrige a exposição de hoje na
  rede local.
- O celular chega pelo `tailscale serve --bg --https=8443 http://127.0.0.1:8081`:
  `https://<pc>.<tailnet>.ts.net:8443`. A 443 é do Stemma; uma porta HTTPS por app, nunca por caminho
  (`/cofre` quebra a SPA, como o Stemma registrou). O `--bg` deixa a configuração gravada no Tailscale,
  e ela volta sozinha depois de reiniciar o PC.
- O certificado é o do Tailscale (`*.ts.net`, renovado por ele). O HTTPS do tailnet já está ligado
  por causa do Stemma.
- Nunca `tailscale funnel` (internet aberta) e nunca porta aberta no roteador.

### 3. Sem login: a fronteira é o tailnet, com três travas baratas
O Cofre tem um usuário, e os aparelhos dele são os únicos no tailnet. Login, token ou PIN trariam
sessão, tela de entrada e recuperação, sem proteger nada que o tailnet já não proteja. As travas:
1. **Bind em `127.0.0.1`** (item 2): só o próprio PC e o `tailscale serve` alcançam a porta.
2. **Filtro de `Host`** no `boot.web`: a requisição só é atendida com `Host` igual a `localhost`,
   `127.0.0.1` ou um nome `*.ts.net` (lista em `cofre.web.allowed-hosts`); qualquer outro recebe 403.
   Fecha o *DNS rebinding*: uma página maliciosa aberta no navegador do PC que faz um nome dela
   resolver para `127.0.0.1` e lê a API como se fosse a mesma origem.
3. **`Cache-Control: no-store` em `/api/**`** (item 1).

A API já não habilita CORS, e as escritas são JSON (um POST de outra origem com JSON exige *preflight*,
que falha): sem trabalho a mais contra CSRF.

Fica para depois, se o tailnet ganhar aparelhos de outras pessoas: conferir o cabeçalho de identidade
que o `tailscale serve` injeta (`Tailscale-User-Login`) contra uma lista, ou uma ACL no painel do
Tailscale limitando a porta 8443 aos aparelhos do usuário. Celular perdido: remover o aparelho no
painel do Tailscale corta o acesso (o celular não guarda dado nenhum, item 1).

### 4. O Cofre continua no PC, sempre no ar enquanto o PC estiver ligado
- O PC precisa estar **ligado e acordado**. Com ele dormindo ou desligado, o celular abre a casca e vê o
  aviso de "não consegui falar com o Cofre". O servidor caseiro (notebook com Ubuntu) continua em
  espera e é o que tira essa dependência; nada deste ADR o impede: só troca a forma de subir o jar.
- O Cofre sobe sozinho por uma **tarefa agendada do Windows** com a conta do usuário (o `user.home`
  continua o mesmo, sem caminhos explícitos): na inicialização do PC sem precisar de login (tarefa
  S4U, sem guardar senha), se a verificação da M2 confirmar que funciona; senão, no logon. `javaw`
  sem console, log em arquivo com rotação, reinício na falha, sem o limite de 72 h que o Agendador põe
  por padrão.
- O jar em uso fica **fora de `back/target`** (`~/.financas/app/cofre.jar`): no Windows o jar em uso
  fica travado, e o `mvn clean install` do desenvolvimento quebraria. Um script copia o jar novo, troca,
  espera o `/api/health` com a versão nova e, se ele não responder, volta o jar anterior.
- Descartado: serviço do Windows (WinSW como LocalSystem, o caminho do Stemma). Pede administrador,
  um binário a mais e caminhos explícitos para dados e credenciais (o `user.home` do LocalSystem é outro),
  para ganhar só a subida sem login, que a tarefa S4U também dá.

### 5. Um front só, responsivo
- O celular usa o mesmo front, com um ponto de quebra só, o de 760 px que as telas já usam, lido por
  um sinal (`shared/viewport.ts`) onde o comportamento muda (não só o CSS).
- Abaixo dele, a casca troca a barra lateral por uma barra no topo (marca, esconder valores) e uma
  barra de navegação embaixo (Conta, Mês, Transações, A fazer com o número de pendências, Mais).
- A sidebar de correção vira tela cheia que rola, com as ações no pé; o botão "voltar" do Android a
  fecha (ela entra no histórico do navegador).
- O desktop não muda.
- Ordem: casca, Mês, Transações, sidebar e Conta primeiro (M3); Revisar, Tendências, Recorrentes e
  Ajustes depois (M4).

### 6. Fora
Atualizar o Cofre de dentro do app (a F5c do Stemma), instalador `.exe`, ícone na bandeja, webhook do
Pluggy (o `tailscale serve` é só do tailnet: continua sem URL pública, ADR-0018), modo offline,
notificações push e app nativo.

## Alternativas descartadas
- **Rede local por IP** (`http://192.168.x.x:8081`): sem HTTPS não há service worker nem instalação, e
  qualquer aparelho da Wi-Fi veria as finanças.
- **Certificado próprio** (mkcert, CA instalada no celular): trabalho por aparelho, renovação manual, e
  continua exposto na rede local.
- **Tailscale Funnel**: põe o Cofre, sem login, na internet.
- **Login, token ou PIN no app**: ver item 3.
- **Guardar dados no celular para uso offline** (IndexedDB, `dataGroup` do ngsw): dado financeiro num
  aparelho que se perde, e sincronização de escrita offline com o histórico (lotes, desfazer) é um
  projeto à parte.

## Consequências
- Celular e PC passam a usar o mesmo Cofre ao mesmo tempo; o histórico e o "Desfazer" valem para os
  dois (os lotes já são por requisição).
- O `/api/**` fica um pouco mais restrito: um `Host` fora da lista recebe 403. O `npm start` (proxy do
  Angular, `Host: localhost`) e os testes de fluxo (`localhost`) continuam passando.
- A mudança de `server.address` é a única mudança de comportamento para quem usa só o desktop.
- O ensaio de cada fase com o celular é manual e fica no handoff; o CI cobre o filtro, os cabeçalhos,
  o build do service worker e as funções puras do front (ADR-0015, item 3).
