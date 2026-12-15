# O Cofre no celular: abas Mês, Revisar e Explorar, folha de correção e app instalável

Issue: [#627](https://github.com/Arthur-Luciani/financas/issues/627). Decisões: [ADR-0023](../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md)
(revisto: item 1, o app instalável; item 5, as abas e a folha) e [ADR-0027](../adr/0027-navegacao-historia-e-vocabulario.md)
(os tipos de tela). Desenho: o protótipo **Cofre — Celular** (#625, rodada 2), telas de 390 × 800. Processo:
[`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto). Substitui as fases M1, M3 e M4 de
[`mobile/`](mobile/README.md), que ficam como registro (o detalhe do PWA na M1 e a lista do que quebra no celular na M3
continuam valendo como consulta).

Abaixo de 760 px, o Cofre vira um app de celular. Ele fica instalável pela tela inicial e ganha três abas embaixo
(**Mês**, **Revisar** com o número de pendências e **Explorar** com um ponto quando há versão nova). A correção da
transação passa a ser uma folha que sobe, com "Para onde foi?" no topo. O Mês ganha atalhos para as outras telas, a
Revisar funciona no toque, e o Explorar vira um painel com busca e um cartão vivo por tela. **O computador não muda.**
As etapas andam na branch `entrega/627-celular`.

**Fora do escopo:** modo offline e dados guardados no celular (ADR-0023, itens 1 e 6); notificações; "aplicar a" com
alcance crescente na folha (ADR-0038); uma consulta de resumo para o Explorar (só se a medição pedir, com issue nova);
palpite novo de categoria ou a data da próxima cobrança das recorrentes (seriam heurísticas novas); iPhone em
aparelho; `deploy/` e `installer/` (o `tailscale serve` e o filtro de `Host` já vêm do ADR-0025).

| # | Etapa | Revisar |
|---|---|---|
| 1 | [App instalável](#1-app-instalável) | não |
| 2 | [Back: palpites para qualquer transação, pendentes do banco na busca e regras da semana](#2-back-palpites-para-qualquer-transação-pendentes-do-banco-na-busca-e-regras-da-semana) | não |
| 3 | [Casca do celular: abas Mês, Revisar e Explorar](#3-casca-do-celular-abas-mês-revisar-e-explorar) | sim |
| 4 | [Folha de correção no celular](#4-folha-de-correção-no-celular) | sim |
| 5 | [Mês no celular, com os atalhos](#5-mês-no-celular-com-os-atalhos) | não |
| 6 | [Revisar no toque](#6-revisar-no-toque) | não |
| 7 | [Explorar: busca e cartões vivos](#7-explorar-busca-e-cartões-vivos) | não |
| 8 | [As outras telas cabem no celular](#8-as-outras-telas-cabem-no-celular) | não |

## 1. App instalável

**Revisar:** não — o desenho está no ADR-0023, item 1, e na M1; os testes de fluxo e as specs dizem se a casca ficou
só com a casca.

### Objetivo
O Cofre pode ser instalado pela tela inicial do celular (e como app no Chrome ou no Edge do PC). O aparelho guarda só a
casca, nenhum dado. Quando sai versão nova, aparece "Nova versão disponível · Recarregar". Sem o PC, aparece "Não
consegui falar com o Cofre" com "Tentar de novo".

### Onde mexe
Back (`boot`):
- `back/src/main/java/dev/financas/boot/web/spa/SpaNoCacheFilter.java`: `no-cache` também em `ngsw-worker.js`,
  `ngsw.json`, `safety-worker.js` e `manifest.webmanifest`. Um filtro (nele ou ao lado) põe `Cache-Control: no-store`
  em `/api/**`. O tipo do manifest é `application/manifest+json`.
- Testes de fluxo no `FlowTest`, com arquivos de teste em `src/test/resources/static`, como o `index.html` do
  `SpaFlowTest`.

Front:
- `@angular/service-worker` na versão do Angular do projeto. `provideServiceWorker('ngsw-worker.js', { enabled:
  !isDevMode(), registrationStrategy: 'registerWhenStable:30000' })` no `app.config.ts`. `serviceWorker` no
  `angular.json`.
- `front/ngsw-config.json`:
  - `assetGroups` "casca" (prefetch: `index.html`, `*.js`, `*.css`, `favicon.svg`, o manifest) e "arquivos" (lazy:
    ícones e fontes);
  - **sem `dataGroups`**;
  - `navigationUrls` exclui `/api/**`.
- `front/public/manifest.webmanifest`:
  - `id`, `start_url` e `scope` em `/`;
  - `name` e `short_name` "Cofre", `lang: pt-BR`, `display: standalone`;
  - `background_color` e `theme_color` dos tokens (`--bg`);
  - os ícones.
- Ícones:
  - `pwa-192x192.png`, `pwa-512x512.png`, `maskable-icon-512x512.png`, `apple-touch-icon-180x180.png` e
    `favicon-32x32.png`;
  - gerados por `front/scripts/gen-icons.mjs` (com `sharp` por `npx`, fora das dependências do build) a partir do
    `public/favicon.svg` e de um `front/icons/icon-maskable.svg` novo;
  - os PNGs entram no commit.
- `front/src/index.html`:
  - o `<link rel="manifest">`, `theme-color` e `apple-touch-icon`;
  - o viewport com `viewport-fit=cover`;
  - sai o Google Fonts.
- Fontes no próprio app: Hanken Grotesk (400 a 700) e Libre Caslon Text (400 e 700) em `woff2` em `front/public/fonts`,
  com `@font-face` em `front/src/styles/` e a licença OFL junto.
- `front/src/app/shared/sw-update.ts` (novo): ouve o `SwUpdate.versionUpdates`.
  - No `VERSION_READY`, um sinal `ready`; "Recarregar" chama `activateUpdate` e depois `document.location.reload()`.
  - Confere de hora em hora e ao voltar para o app (`visibilitychange`).
  - Com `unrecoverable`, recarrega com aviso.
  - É diferente do `shared/update-store.ts`, que é a atualização pelo instalador (ADR-0025, item 8): os dois
    convivem.
- O aviso "Nova versão disponível · Recarregar" fica persistente, na casca (`app.html`): não some sozinho e não é
  trocado por outro aviso do `toast`.
- Sem conexão:
  - o `apiMessage` distingue "o Cofre não respondeu" (status 0, ou 502/503/504 do `tailscale serve` com o jar parado);
  - quando a primeira carga da casca (`OverviewStore`) falha assim, a casca mostra o estado "Não consegui falar com o
    Cofre. Confira se o PC está ligado e o Tailscale do celular conectado.", com "Tentar de novo".
- Modo app:
  - `shared/standalone.ts` (novo) marca `data-standalone` no `<html>` com `display-mode: standalone`;
  - o CSS em `front/src/styles/` sob `[data-standalone]`: sem seleção e sem menu ao segurar (campos continuam
    normais), `touch-action: manipulation` e as margens seguras.
- `docs/operacao.md`, seção "App no celular": o endereço (`https://<pc>.<tailnet>.ts.net:7320`), instalar no Android
  (Chrome → ⋮ → Instalar app), o que fica no celular e o que fazer com o celular perdido.

Não mexe: bind, filtro de `Host` e `tailscale serve` (ADR-0025), o `update-store.ts`, as telas.

### Comportamentos
- Fluxo:
  - `/api/health` sai com `Cache-Control: no-store`;
  - `ngsw-worker.js`, `ngsw.json`, `safety-worker.js` e `manifest.webmanifest` saem com `no-cache`;
  - o manifest sai com `application/manifest+json`;
  - um arquivo com hash no nome continua sem `no-cache`.
- Vitest:
  - com um `SwUpdate` falso, o aviso aparece no `VERSION_READY`, não some com outro aviso, e "Recarregar" ativa e
    recarrega;
  - `apiMessage` para os status 0, 502 e 504;
  - o estado "sem conexão" da casca, e "Tentar de novo" recarrega a primeira carga;
  - o `standalone` com `matchMedia` falso.
- Build: o `ngsw-config.json` não tem `dataGroups` (um teste do `node --test` ou uma spec lê o arquivo).

### Decidido
- O aviso da casca e o do instalador são coisas diferentes. O do instalador instala o Cofre novo no PC. O da casca
  troca a casca guardada no aparelho depois disso. Os dois ficam, cada um com o seu texto.
- A casca não recarrega sozinha: o usuário pode estar no meio de uma correção (ADR-0023, item 1).
- Fontes locais, sem Google Fonts: a casca abre igual sem internet, e nenhuma requisição sai para terceiros.

### Parar se
- O build do Angular não gerar o `ngsw-worker.js` e o `ngsw.json` em `back/target/classes/static` sem mudar o
  `pom.xml` além de copiar arquivos.
- Algum teste de fluxo ou jornada existente quebrar por causa do service worker. Ele não pode valer em `isDevMode()`
  nem nas jornadas; se valer, pare.
- Os ícones pedirem uma dependência nova no build (o `sharp` fica fora, por `npx`).

### Pronto quando
- `mvn clean install` verde (back e front, com os fluxos novos).
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- `node tools/verificar.mjs` verde.
- No handoff: a instalabilidade conferida no Chrome headless (`Page.getInstallabilityErrors` vazio, service worker
  ativo) ou, sem como, o motivo.

### Handoff

**Feito.**
- Back (`boot`): o `SpaNoCacheFilter` põe `no-cache` também em `ngsw-worker.js`, `ngsw.json`, `safety-worker.js` e
  `manifest.webmanifest`, e `no-store` em `/api/**` (inclusive nos erros); o `HostFilter` também põe `no-store` na
  recusa do `Host`. O tipo do manifest (`application/manifest+json`) vem de `server.mime-mappings` no `cofre.yml`.
  Fluxos novos no `SpaFlowTest` (com arquivos de teste em `src/test/resources/static`) e no `HostFilterFlowTest`.
- Front: `@angular/service-worker` 22.3.2, `provideServiceWorker` só fora do `isDevMode()`, `ngsw-config.json` com
  "casca" (prefetch) e "arquivos" (lazy: ícones e fontes), **sem `dataGroups`**, `navigationUrls` sem `/api`.
  `public/manifest.webmanifest`, os cinco PNGs gerados por `front/scripts/gen-icons.mjs` (o `sharp-cli` pelo `npx`) a
  partir do `favicon.svg` e do `front/icons/icon-maskable.svg` novo. `index.html` com manifest, `theme-color`,
  `apple-touch-icon`, `viewport-fit=cover` e sem Google Fonts; as fontes em `public/fonts` (woff2, só o subconjunto
  latino, com as licenças OFL) e `@font-face` em `styles/fonts.css`.
- `shared/` criado: `sw-update.ts` (`ShellUpdateStore` e o aviso `ShellUpdateNotice`, no topo da casca e
  persistente), `standalone.ts` (`watchStandalone`, com o CSS em `styles/standalone.css`); `api/errors.ts` ganhou
  `cofreUnreachable` (status 0, e 502/503/504 sem o corpo da API). Usado: `OverviewStore` (o `unreachable` da
  primeira carga), `EmptyState` (a tela "Não consegui falar com o Cofre", com "Tentar de novo").
- `tools/app-instalavel.test.mjs`: sem `dataGroups`, `/api` fora da navegação, manifest instalável, ícones existem,
  `index.html` sem fonte de fora.
- `docs/operacao.md`, "No celular" → "App no celular".
- Instalabilidade conferida no Chromium headless sobre a demonstração do jar: `Page.getInstallabilityErrors` vazio,
  `Page.getAppManifest` sem erros, service worker registrado e ativando, `/api/health` com `no-store`, nenhuma
  requisição para fora de `localhost`.

**Verificado.** `mvn clean install` (front e back), `npm test` (668), `npm run lint`, `npm run format:check`,
`node --test tools/*.test.mjs` (485), `node tools/e2e/rodar.mjs` (57 jornadas, 0 falhas) e `node tools/verificar.mjs`,
todos verdes.

**Decisões.**
- As jornadas (`tools/e2e/suporte.mjs`) e os prints (`tools/comprovar-pr.mjs`) abrem o navegador com
  `serviceWorkers: 'block'`: o contrato diz que o service worker não vale nas jornadas, e o build delas é de produção.
  Os prints mostram a casca do jar da branch, nunca uma guardada.
- O aviso da casca fica no topo (o `app-toast` fica embaixo), para os dois não se cobrirem.
- `unrecoverable` mostra "A cópia do Cofre guardada no aparelho falhou. Recarregando…" e recarrega em 3 s.

**Pegadinhas.**
- O orçamento do bundle inicial (550 kB) já estourava na `main` (629 kB); o service worker soma ~9,5 kB (638 kB). É
  aviso, não erro.
- `SwUpdate` não existe sem o `provideServiceWorker` (testes): o `ShellUpdateStore` o injeta como opcional.

**Pendências.**
- `/code-review`: depois da atualização pelo instalador, o `UpdateStore.reload()` (um `location.reload()`) volta na
  casca velha guardada pelo service worker, e só o aviso da casca nova leva à versão certa → #629 (o contrato diz
  "Não mexe: o `update-store.ts`").
- `/code-review`: a tela "sem conexão" ficava se o "Tentar de novo" recebesse um erro que não é de conexão → resolvida
  aqui (`OverviewStore`); o `no-store` faltava na recusa do `HostFilter` → resolvida aqui; o `gen-icons.mjs` quebrava no
  Windows com espaço no caminho → resolvida aqui.
- `/code-review`: o padding das margens seguras no `body` não cobre os elementos fixos (toast, painéis) e soma ao
  `100vh` da barra lateral → descartada aqui (a barra lateral some no celular e a casca do celular, com as abas e a
  folha, é das etapas 3 e 4, que cuidam das margens dos fixos).
- `/code-review`: `user-select: none` impede copiar texto no app instalado → descartada (é o que o contrato pede; os
  campos continuam selecionáveis).
- `/code-review`: a tela "sem conexão" não tenta de novo sozinha ao voltar para o app → descartada (o contrato pede o
  "Tentar de novo"; se o uso pedir, vira issue).
- A limpeza da pasta da demo no fim de `tools/e2e/rodar.mjs` às vezes falha com `ENOTEMPTY` no Linux (as jornadas
  passam, a saída é 0) → descartada (só a pasta temporária em `/tmp` fica para trás; nada desta etapa mexe na limpeza).

## 2. Back: palpites para qualquer transação, pendentes do banco na busca e regras da semana

**Revisar:** não — três acréscimos pequenos na API, cobertos por fluxos HTTP, sem heurística nova.

### Objetivo
A API dá o que as telas do celular pedem e ainda não existe:
- os palpites de categoria para qualquer transação (a folha de correção);
- a busca só com os lançamentos pendentes no banco (o atalho do Mês);
- quantas regras nasceram nos últimos 7 dias (o cartão do Explorar).

### Onde mexe
Back, `back/src/main/java/dev/financas/`:
- `classification/application/guess/GuessesUseCase.java` (novo):
  - recebe o que hoje é o `ReviewUseCase.guesses(List<Transaction>)` (os `tallies.classified()`, o classificador e as
    classes de CNAE);
  - `forTransactions(List<Transaction>)` devolve um `CategoryGuesses`, e `forTransaction(long id)` devolve a
    `List<Guess>` de uma transação;
  - o `ReviewUseCase` passa a usá-lo, sem mudar o que a revisão devolve.
- `classification/web/correction/CorrectionController.java`: `GET /api/transactions/{id}/guesses` devolve a lista
  de `Guess` (o mesmo record do `ReviewItem`, que vai para um lugar comum do pacote `web`) e 404 para a transação que
  não existe.
- `insights/web/search/SearchController.java` e `insights/application/.../SearchTransactionsUseCase`:
  - parâmetro `provisional` (`Boolean`, opcional), que deixa só as transações com algum fato `EntryStatus.PENDING`;
  - é o mesmo critério do `provisionalCount` do `MonthResponse`; reusar a mesma função, não copiar;
  - combina com os outros filtros.
- `classification/application/rule/EditRulesUseCase.java` (`Counts`) e `classification/web/rule/RuleController.java`
  (`RuleCounts`):
  - componente `recent`: regras com `stamp().createdAt()` nos últimos 7 dias pelo `Clock`;
  - a regra antiga, sem data, não conta.
- Testes:
  - `classification/web/` (fluxo novo ou o da correção): palpites de uma classificada e de uma pendente;
  - `insights/web/` (fluxo da busca): `provisional=true`;
  - fluxo das regras: `recent`, com o `Clock` fixo do `FlowTest`.

Docs:
- `docs/api.md`: a rota nova e os parâmetros novos;
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados;
- o front só recompila.

Não mexe: o `CategoryGuesses` (nem o `MAX`, nem a ordem, nem as bases), migrações, o Mês.

### Comportamentos
- Palpites:
  - `GET /api/transactions/{id}/guesses` de uma saída de um favorecido com histórico devolve a categoria mais usada
    dele primeiro (base `PAYEE`), no máximo 3;
  - de uma transação sem base, devolve a lista vazia;
  - o `GET /api/review` devolve os mesmos palpites de antes (os fluxos da revisão continuam verdes sem mudar).
- Busca:
  - `provisional=true` traz só as transações com fato pendente no banco;
  - `provisional=false`, ou sem o parâmetro, traz o que trazia;
  - o total da página bate com o `provisionalCount` do mês na demonstração do teste.
- Regras: `counts.recent` conta a regra criada hoje e não conta a criada há 8 dias nem a sem data.

### Decidido
- **Rota própria para os palpites**, sem um campo novo no `ResolutionView`. A resolução aparece em toda correção e
  na resposta de cada edição; o palpite só a folha do celular pede, e só ao abrir.
- O palpite é o da revisão (até 3, só com base; #627, "Em aberto" 1). Mudar isso seria heurística nova.
- "Regras da semana" são 7 dias corridos, não a semana do calendário: o texto do cartão diz "esta semana", e 7 dias
  não zeram na segunda-feira.

### Parar se
- Tirar os palpites do `ReviewUseCase` mudar o número de leituras do banco que os sensores contam (ADR-0052). Se um
  sensor reprovar, pare.
- O `provisionalCount` do Mês não sair de uma função que a busca possa reusar sem mudar o Mês.
- A regra não tiver `stamp` na leitura do `EditRulesUseCase` (mudar o repositório além de ler a coluna é decisão).

### Pronto quando
- `cd back; mvn install -Dskip.installnodenpm -Dskip.npm` verde, com os fluxos novos.
- `contrato/openapi.json` e `schema.d.ts` regenerados no PR (`OpenApiContratoTest` verde).
- `cd front; npm test` verde.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- Palpites: `classification/application/guess/GuessesUseCase` (novo) recebeu o palpite que estava no `ReviewUseCase`
  (`forTransactions`, o mesmo código, as mesmas leituras) e ganhou `forTransaction(id)`. O `ReviewUseCase` passa a
  usá-lo. `GET /api/transactions/{id}/guesses` no `CorrectionController` devolve a lista de `Guess` (o record saiu do
  controller para `classification/web/correction/Guess.java`, usado pela revisão e pela rota nova) e 404 sem a
  transação.
- Busca: `Transaction.isProvisional()` no Livro (algum fato `PENDING`) é o critério único; o `MonthSummary`
  (`provisionalCount`) e o `ReviewUseCase` (`statusPending`) passaram a usá-lo, sem mudar o que devolvem.
  `TransactionFilter` ganhou `provisional` (só `true` filtra), e o `SearchController`, o parâmetro `provisional`. Sem
  período, o filtro vai pelo caminho em lotes do Java, como a busca por texto.
- Regras: `counts.recent` (`EditRulesUseCase.Counts` e `RuleCounts`), as criadas nos últimos `RECENT_DAYS` = 7 dias
  pelo `Clock`; a sem `created_at` não conta.
- `docs/api.md` (a rota e os parâmetros), `docs/dominio.md` (a busca), `docs/heuristicas.md` (o palpite também para
  qualquer transação), `contrato/openapi.json` e `schema.d.ts` regenerados; no front, só o nome do schema do `Guess`
  em `api/types.ts` e a contagem nova no spec das regras.

**Verificado.** `mvn install -Dskip.installnodenpm -Dskip.npm` (1623 testes), `cd front; npm test` (668),
`npm run lint`, `npm run format:check` e `node tools/verificar.mjs`, todos verdes. Fluxos novos: palpites de uma
pendente, de uma classificada e sem base, iguais aos da fila (`ReviewFlowTest`); `provisional` na busca com e sem
período (`TransactionSearchFlowTest`) e o total igual ao `provisionalCount` de outubro na demonstração
(`DemoFlowTest`); `recent` com o relógio da classe (`CadastroDatesFlowTest`, que já tem o `MutableClock`; o
`FlowTest` não tem relógio fixo).

**Decisões.**
- A classificada não conta a si mesma no palpite: sai do grupo dela (o número cai; a data da mais recente, que só
  desempata, fica a do banco). Sem isso, a folha abriria sugerindo a categoria errada que se quer corrigir, "de 1 do
  favorecido". Para a pendente nada muda: ela nunca entra na contagem. O `CategoryGuesses` não mudou.
- As três contagens da lista das regras (todas, desligadas e as da semana) saem numa consulta só
  (`RuleRepository.totals`, que substituiu o `countEnabled`): uma contagem a mais estourava o orçamento de 4 comandos do
  `GET /api/rules` no `ScaleFlowTest`. A comparação de datas é por `julianday`, não pelo texto ISO.
- O critério "pendente no banco" foi para o Livro (`Transaction.isProvisional`), ao lado do `isPending`: é o que o
  Mês, a revisão e a busca usam.

**Pegadinhas.**
- O nome do schema do palpite no contrato mudou de `…CorrectionController.Guess` para `…correction.Guess`; quem usa
  os tipos pega pelo `ReviewGuess` de `api/types.ts`.
- Depois do merge da etapa 1, o `front/node_modules` local pode não ter o `@angular/service-worker`: `npm ci`.

**Pendências.**
- `/code-review`: a classificada contava a si mesma no palpite → resolvida aqui.
- `/code-review`: o "7 dias" escrito no Javadoc do `RuleCounts` → resolvida aqui (`{@value}` do `RECENT_DAYS`); o
  `docs/api.md` continua dizendo 7 dias.

## 3. Casca do celular: abas Mês, Revisar e Explorar

**Revisar:** sim — é a primeira etapa que o usuário sente no celular; os prints de celular e de desktop vão no PR antes
de entrar na entrega.

### Objetivo
Abaixo de 760 px, a barra lateral sai:
- no topo ficam o seletor de mês compacto e o olho;
- embaixo, as abas Mês, Revisar (com o número de pendências) e Explorar (com um ponto quando há versão nova);
- no celular, o app abre no Mês;
- o voltar do Android fecha o que estiver aberto antes de sair da tela.

No computador nada muda.

### Onde mexe
Front, `front/src/app/`:
- `shared/viewport.ts` (novo): sinal `phone` com `(max-width: 760px)`, a mesma consulta do `PHONE` do
  `shared/month-switcher.ts`, que passa a vir daqui. Fica num lugar só; o resto do código lê o sinal, não a consulta.
- `app.html`, `app.ts`, `app.css` (a casca):
  - com `phone()`, a barra lateral não é desenhada;
  - entram um topo (`shared/ui/top-bar.ts`, com o seletor de mês compacto do `month-switcher` e o olho do
    `shared/privacy.ts`) e as abas (`shared/ui/tab-bar.ts`);
  - os dois componentes entram no catálogo (`/componentes`).
- `navigation.ts`: as abas do celular (`PHONE_TABS`), definidas uma vez: Mês (`/mes`), Revisar (`/revisar`) e Explorar
  (`/explorar`).
- Contador do Revisar: a soma de `toReview[].count` do `OverviewStore` (o mesmo número da revisão no "A fazer"),
  escondido com zero.
- Ponto do Explorar: `shared/sw-update.ts` com versão pronta **ou** o `UpdateStore` com versão disponível.
- `app.routes.ts`:
  - rota `explorar` (`explore/explore-page.ts`, pasta nova): nesta etapa, uma lista simples de links para as Visões,
    os Cadastros e o Sistema; a etapa 7 a troca pelos cartões;
  - no celular, `''` leva a `/mes`, e no computador continua `/inicio`; a escolha é feita no redirecionamento, pelo
    `viewport`.
- `shared/toast.ts` e o aviso de versão da etapa 1: no celular, ficam acima das abas e dentro das margens seguras.
- Voltar do Android:
  - `shared/back-closes.ts` (novo): quem abre por cima (o painel da transação, o `app-dialog`, as folhas) empilha um
    estado no histórico, e o `popstate` fecha o de cima;
  - fechar pelo × tira o estado;
  - nesta etapa, ligado ao `app-dialog` e ao painel da transação de hoje.
- `front/src/styles/`: as margens seguras (`env(safe-area-inset-*)`) na casca do celular.
- Jornada `tools/e2e/celular.e2e.mjs` (nova), com o viewport de celular (o `VIEWPORT_CELULAR` do `comprovar-pr`, 390 ×
  844, `hasTouch`).

Não mexe: as telas (Mês, Revisar e o resto continuam como estão dentro da casca nova), o back.

### Comportamentos
- Specs:
  - `viewport` com `matchMedia` falso;
  - a casca com `phone` mostra topo e abas, e sem `phone` mostra a barra lateral (igual a hoje);
  - o contador soma as pendências e some com zero;
  - o ponto aparece com versão pronta ou disponível;
  - `''` leva a `/mes` no celular e a `/inicio` no computador;
  - o `back-closes` fecha o de cima no `popstate` e não deixa estado sobrando ao fechar pelo ×.
- Jornada `celular.e2e.mjs`:
  - em 390 px, as três abas levam às três telas;
  - o contador do Revisar bate com o `GET /api/overview`;
  - abrir uma transação e dar "voltar" fecha o painel sem sair do Mês;
  - o axe passa na casca.
- As jornadas de desktop continuam verdes sem mudar.

### Decidido
- **Desenho**: a casca **A · Abas embaixo** do protótipo (#625):
  - topo com o seletor de mês compacto e o olho;
  - três abas com ícone e rótulo, a do lugar atual marcada;
  - alvos de 44 px ou mais.
  - Os artboards da seção "Casca A" e os de "Estados" (valores escondidos, sem pendências) valem para o viewport
    390 × 800.
- A aba se chama **Explorar** (o "Mais" do protótipo virou painel, rodada 2), e Início não é aba (#627, "Em aberto"
  4).
- O contador é o total de pendências, não o do mês aberto: é o que o "A fazer" já mostra, e a aba leva para a Revisar
  de onde há pendência (o `/revisar` sem mês de hoje).
- `/explorar` existe também no computador (sem link na barra lateral, que já é o Explorar de lá), para um link do
  celular aberto no PC não cair no Início.

### Parar se
- Esconder a barra lateral no celular exigir mudar uma tela (o conteúdo de alguma tela depender da largura da barra).
- O voltar do Android não puder ser ligado ao `app-dialog` sem mudar a API dele para as telas que já o usam.
- Alguma jornada de desktop precisar mudar para passar.

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes, sem supressão nova.
- `node tools/e2e/rodar.mjs` verde, com a `celular.e2e.mjs`.
- `node tools/comprovar-pr.mjs checar` com prints: o Mês com as abas (celular), o Explorar provisório (celular) e o
  Mês no desktop (igual a antes).
- `node tools/verificar.mjs` verde (o catálogo com o `top-bar` e o `tab-bar`).

### Handoff

**Feito.**
- `shared/viewport.ts` (novo): `Viewport.phone`, o sinal com `PHONE_QUERY` = `(max-width: 760px)`. O `month-switcher`,
  o painel da transação e o diálogo de regra passaram a lê-lo (cada um tinha a sua consulta). Nos testes,
  `fakeViewport` (`shared/viewport.testing.ts`), um sinal que o teste muda a qualquer hora.
- `shared/back-closes.ts` (novo): `BackCloses.push(close)` empilha uma entrada no histórico (a mesma URL, o estado do
  roteador junto) e devolve o `release`. O `popstate` fecha as camadas acima da entrada a que se voltou. O `release` (o
  ×) volta uma entrada, mas só se ela ainda é a da camada e não há navegação a caminho. A entrada que fica órfã (a tela
  mudou com o painel aberto) é pulada pelo voltar seguinte. Só no celular. Ligado ao `app-dialog` (que se rearma se
  quem abriu não fechar, como o diálogo de regra salvando) e ao painel da transação.
- Casca (`app.ts`, `app.html`, `app.css`): com `phone()`, sem a barra lateral. Em cima, `app-top-bar` (parado no topo,
  abaixo da faixa da demonstração); embaixo, `app-tab-bar` (fixo, com a margem segura). As abas vêm de `PHONE_TABS`.
  O número do Revisar é a soma de `toReview[].count`, e o ponto do Explorar sai do `ShellUpdateStore.ready()` ou do
  `UpdateStore.available()`.
  O seletor do topo aparece nas telas por mês: em Mês e Transações, sempre (sem mês na URL, o `lastMonth`); em
  Tendências e Recorrentes, só com o mês na URL, porque sem ele o mês vem da resposta da tela. Com o seletor no topo, o
  do cabeçalho da tela some (`.top-months`, pela casca, sem mexer na tela).
- `shared/ui/top-bar.ts` e `shared/ui/tab-bar.ts` (novos), com seção no catálogo; tokens `--z-bar` e `--tab-bar-height`.
- `navigation.ts` foi para `shared/navigation.ts`: a casca e o Explorar usam as listas, e a raiz não é importável por
  tela (ADR-0047).
- Rotas: `''` e `'**'` levam a `/mes` no celular e a `/inicio` no computador (`toStart`, pelo `Viewport`); `explorar`
  (`explore/explore-page.ts`) é uma lista de links para as Visões (sem o Mês), os Cadastros e o Sistema.
- `app-toast` sobe acima das abas (`--tabs-space`, que a casca põe) e da margem segura de baixo.
- `tools/e2e/suporte.mjs`: `jornadas({ celular: true })` (390 × 844, toque). `tools/e2e/celular.e2e.mjs` (nova): abre
  no Mês com o topo e as abas (alvos de 44 px, nada mais largo que a tela), as três abas levam às três telas, o número
  do Revisar bate com o `/api/overview`, o voltar fecha o painel sem sair do Mês e o × não deixa entrada, e o axe passa
  na casca e no Explorar.
- `front/CLAUDE.md`, "O que já existe": `Viewport`, `BackCloses`, `TopBar`, `TabBar` e `PHONE_TABS`.

**Verificado.** `cd front; npm test` (689), `npm run lint`, `npm run format:check`, `node tools/verificar.mjs` e
`node tools/e2e/rodar.mjs` (63 jornadas, com as 6 da `celular.e2e.mjs`), todos verdes; as jornadas de desktop não
mudaram.

**Decisões.**
- A Revisar continua em tela cheia no celular, sem as abas: o topo e o aviso dela são dela, e a etapa 6 a refaz no
  toque. A aba leva a `/revisar`, e o "← Mês" dela volta.
- O aviso da casca nova (etapa 1) fica no topo, dentro da margem segura, por cima do topo do celular; o `app-toast` é que
  sobe acima das abas. Os dois não se cobrem.
- O voltar só mexe no histórico no celular: no computador, o voltar do navegador continua mudando de tela.

**Pegadinhas.**
- O `Viewport` lê o `matchMedia` só ao nascer: num spec, mude o `fakeViewport`, não o `window.matchMedia`.
- A casca troca o `router-outlet` quando a janela cruza 760 px (barra lateral ↔ abas): a tela aberta é recriada.
- Na primeira rodada completa, a jornada de desktop "Mês: com a página estreita, o cartão…" (`listas.e2e.mjs`) falhou
  uma vez: ela encolhe a janela para 360 px 300 ms depois do Esc, e a saída do painel ainda estava na tela. Passou
  sozinha duas vezes e nas duas rodadas completas seguintes. Se voltar a falhar no CI, a causa é a troca da casca no
  meio da saída do painel.

**Pendências.**
- `/code-review`: o × durante a navegação de um link do painel voltava por cima dela → resolvida aqui (sem `back` com
  navegação a caminho); a entrada órfã depois de trocar de tela com o painel aberto → resolvida aqui (o voltar pula);
  o voltar com o diálogo que não fecha gastava a entrada → resolvida aqui (o diálogo se rearma); o seletor do topo sem
  mês em Tendências e Recorrentes → resolvida aqui (fica o da tela); o `?conta=abc` escondia o seletor → resolvida aqui
  (o mesmo teste de id das Transações); "1 pendentes" → resolvida aqui; o `'**'` levava ao Início no celular →
  resolvida aqui.
- `/code-review`: no celular, o aviso de versão do instalador, o "Sincronizar agora" e os itens do "A fazer" que não
  são revisão ficaram sem lugar (eram da barra lateral) → etapas 5 (os avisos no Mês) e 7 (Sistema, "Sincronizar
  agora" e o aviso de versão no Explorar); até lá, o Explorar leva ao Sistema, que tem a seção Versão e a conexão.

## 4. Folha de correção no celular

**Revisar:** sim — é o gesto mais usado no celular; o usuário confere os prints e os dois toques antes de entrar na
entrega.

### Objetivo
No celular, tocar numa transação abre uma folha que sobe sobre a tela. No topo, "Para onde foi?" com os palpites de
categoria em botões grandes: o caso comum se resolve em dois toques (tocar a transação e tocar a categoria). O resto da
correção fica embaixo, rolando, e o Salvar fica fixo no pé.

### Onde mexe
Front, `front/src/app/`:
- `transaction/transaction-drawer.ts`, `.html` e `.css`. Com `phone()`, o painel vira folha:
  - ocupa quase a tela inteira, com a alça e o × no topo, e o corpo rola;
  - o pé fica fixo com Salvar ("Nada mudou" enquanto nada mudou);
  - o aviso com Desfazer fica acima do pé;
  - no computador, o painel continua igual.
- "Para onde foi?":
  - os palpites do `GET /api/transactions/{id}/guesses` (etapa 2), com o mesmo texto de motivo da revisão
    (`review/guess.ts`, que vai para `shared/` se a folha e a revisão o usarem);
  - "Outra categoria…" abre a busca em dois níveis numa folha própria, o `shared/ui/category-picker` em tela cheia no
    celular;
  - tocar num palpite marca a categoria e salva na hora (é o "dois toques"), com o aviso e o Desfazer de sempre.
- O resto da folha, na ordem do protótipo:
  - nome com lápis e o favorecido sem cortar (quebra a linha);
  - Dividir (o `split-dialog`, em tela cheia no celular) e Anotação;
  - Regra: a sugestão que já existe para a transação (`GET /api/rules/suggestions?transactionId=`), com "Criar
    regra…" (abre o diálogo da regra, ADR-0038) e "Não sugerir" (`POST /api/rules/suggestions/dismiss`);
  - Fora da rotina;
  - "Como veio do banco" (`source-record`) e Histórico, recolhidos.
- `shared/back-closes.ts` (etapa 3): a folha e a folha da categoria entram no histórico, e o voltar fecha a de cima.
- Campos com 16 px no celular (o iOS não dá zoom).
- `tools/e2e/celular.e2e.mjs`: os casos da folha.

Não mexe: o back (tudo veio na etapa 2), as regras do diálogo, o computador.

### Comportamentos
- Specs:
  - com `phone`, a folha mostra os palpites na ordem da API, até 3;
  - sem palpite, mostra só "Outra categoria…";
  - tocar num palpite chama a correção com a categoria e mostra o aviso com Desfazer;
  - "Nada mudou" até a primeira mudança;
  - a sugestão de regra aparece quando a API devolve uma, e "Não sugerir" a tira;
  - "Criar regra…" abre o diálogo e não grava regra pela folha.
- Jornada:
  - em 390 px, abrir uma pendente da demonstração e tocar no primeiro palpite classifica (o Mês atualiza e a pendência
    some do contador);
  - o voltar fecha a folha da categoria e depois a folha;
  - o axe passa na folha aberta.

### Decidido
- **Desenho**: a correção **A · Folha que sobe** do protótipo (#625, rodada 2):
  - "Para onde foi?" no topo com os palpites em botões grandes e "Outra categoria…";
  - depois, nome com lápis, favorecido, Dividir, Anotação, Regra, Fora da rotina, "Como veio do banco" e Histórico
    recolhidos;
  - Salvar fixo no pé.
  - Os artboards da seção "Correção A" e os de "Estados" (lista de categorias longa, nome de favorecido muito longo, a
    entrada automática) valem para o viewport 390 × 800.
- Até 3 palpites, só com base (#627, "Em aberto" 1). Com menos, a linha mostra os que houver, e "Outra categoria…"
  fica sempre.
- Tocar num palpite **salva na hora**: o protótipo promete dois toques, e o Desfazer cobre o engano. Trocar a categoria
  por "Outra categoria…" também salva ao escolher, como o seletor da revisão.
- A folha decide só a transação. A regra sai pelo diálogo (ADR-0038), e "aplicar a" com alcance crescente está fora.

### Parar se
- O painel da transação não puder virar folha só pelo `phone()` e CSS, e for preciso um componente novo para o celular
  (duas versões da correção é decisão).
- Salvar ao tocar no palpite pedir uma rota nova (a correção de hoje deve bastar).
- A sugestão de regra por transação não existir para uma saída classificada à mão (a regra "pede" outra base).

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde, com os casos da folha.
- Prints no PR (`comprovar-pr`, celular):
  - a folha com palpites;
  - a folha sem palpite;
  - a folha da categoria;
  - o aviso com Desfazer;
  - o painel no desktop, igual a antes.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- O painel da transação (`transaction/transaction-drawer.*`) vira folha com `phone()`: o mesmo componente, com ramos
  `@if (phone())` no template e a classe `.sheet` no `app-side-panel` (o CSS é do painel, sem `@media`). A folha começa
  em `--sheet-top` (abaixo da faixa da demonstração e da margem segura), sobe de baixo (`sheet-up`/`sheet-down` em
  `styles/motion.css`), tem a alça, o × de 44 px, o valor numa linha própria acima do nome com lápis e o favorecido sem
  cortar. As abas viram dois `details` no fim ("Como veio do banco" e Histórico); o "2 de 5" e o atalho `R` não
  aparecem. No pé, só o Salvar ("Nada mudou" enquanto nada mudou), de largura toda.
- "Para onde foi?": os palpites de `GET /api/transactions/{id}/guesses` (pedidos só no celular, e só na que se
  classifica aqui), até 3, na ordem da API, com o motivo do `guessReason`; "Outra categoria…" sempre (com "Agora: …"
  quando a categoria atual não é um palpite). Tocar num palpite chama `choose`: marca a categoria e salva na hora pela
  correção de sempre (`POST …/correction`), com o aviso e o Desfazer; a mesma categoria sem outra mudança só fecha. Com
  outra mudança por salvar (nome, anotação, fora da rotina), ou na que segue uma regra (salvar a tiraria dela), o toque
  só marca: o aviso "deixa de seguir a regra" aparece embaixo de "Para onde foi?", e o Salvar do pé decide.
- "Outra categoria…" abre um `app-dialog phone` com o `CategoryPicker` no modo novo `sheet` (a busca e a lista em
  dois níveis sempre à vista, linhas de 44 px, campo de 16 px, sem atalhos); escolher fecha a folha e salva, como o
  palpite. O `app-dialog` já empilha o voltar (`BackCloses`): o voltar fecha a folha da categoria e depois a folha.
- Na ordem do desenho: Dividir (linha própria, abre o `split-dialog` em tela cheia), Anotação, Pedido, a sugestão de
  regra (o mesmo bloco, agora num `ng-template`, com "Criar regra" e "Não sugerir"), a linha Regra com "Criar regra…"
  (abre o diálogo da regra, ADR-0038), Fora da rotina (no corpo, não no pé) e os recolhidos.
- `shared/`: `review/guess.ts` foi para `shared/guess.ts` (a revisão e a folha o usam); `ClassificationApi.guesses`;
  `CategoryPicker` ganhou `sheet` (com a nota no catálogo); o `app-toast` quebra a linha quando estreito, e sobe acima
  do pé da folha aberta (`--sheet-foot-height`, `styles/content.css`).
- Specs (`transaction-drawer.spec.ts`, "no celular, a folha que sobe"): no computador nada de palpite nem folha; até 3
  na ordem da API; sem palpite, só "Outra categoria…"; os recolhidos e o "Nada mudou"; tocar salva com o Desfazer;
  "Outra categoria…" salva ao escolher; a que segue regra e a que tem outra mudança só marcam; o mesmo palpite fecha;
  a dividida não pede palpite; o Esc da busca vazia fecha a folha da categoria; a sugestão e o "Não sugerir"; "Criar
  regra…" abre o diálogo sem gravar regra.
- Jornadas (`tools/e2e/celular.e2e.mjs`): em 390 px, a primeira pendente com palpite do Mês, o primeiro palpite
  classifica (a transação sai da fila, o número do Revisar cai um, o aviso diz a categoria) e o Desfazer a devolve; o
  voltar fecha a folha da categoria e depois a folha, sem sair do Mês; o axe passa na folha aberta.
- `front/CLAUDE.md`, "O que já existe": o `sheet` do `CategoryPicker` e o `guessReason`.

**Verificado.** `cd front; npm test` (702; com a ressalva do #633), `npm run lint`, `npm run format:check`, `node tools/verificar.mjs` e
`node tools/e2e/rodar.mjs` (as jornadas todas, com as 9 da `celular.e2e.mjs`), verdes. Prints do `comprovar-pr` no PR.

**Decisões.**
- Uma versão só da correção (o "Parar se" 1 não se aplicou): o painel e a folha são o mesmo componente, e o que muda é
  o template por `phone()` e o CSS por `.sheet`.
- Os palpites só se pedem quando "Para onde foi?" aparece (celular, fora da abertura, da juntada e da dividida), uma
  vez por transação aberta e por recarga, também se a janela estreitar com o painel aberto: o computador não faz uma
  consulta que não mostra.
- O "dois toques" vale para o caso comum (a pendente, sem nada editado). Salvar junto um nome pela metade, ou tirar a
  transação da regra sem o aviso que o computador dá, seria pior que um toque a mais.
- O título "Para onde foi?" é um `h2` (o axe aponta `heading-order` com `h3` sem `h2` no painel).
- Dentro dos `details` recolhidos, a entrada `anim-fade-in` fica desligada: a animação de um elemento recolhido não
  anda até abrir, e o `getAnimations().finished` das jornadas ficava esperando para sempre.

**Pegadinhas.**
- O `answerReads` do spec do painel consome todas as requisições (`http.match(() => true)`), inclusive os `POST`: o
  teste pega o `POST` com `expectOne` antes do `render()` seguinte.
- O fechar pelo × no celular chama `history.back()`, que chega depois: os specs do celular esperam um pouco no
  `afterEach`, senão o `popstate` cai no teste seguinte (NG0953).
- O `back-closes.spec.ts` (etapa 3) falha de vez em quando no `npm test` completo (4 de 7 rodadas), também na
  entrega sem esta etapa; sozinho, passa sempre. Nada desta etapa mexe nele.

**Pendências.**
- O aviso (`app-toast`) espremia o texto em colunas no celular → resolvida aqui (`flex-wrap`).
- `/code-review`: o palpite salvava na hora mesmo na que segue uma regra (sem o aviso) e levava junto o nome ou a
  anotação pela metade → resolvida aqui (só marca; o Salvar decide); o Esc na busca vazia da "Outra categoria…" não
  fechava a folha → resolvida aqui; a dividida pedia palpite que não mostra e a janela que estreitava com o painel
  aberto ficava sem palpite → resolvida aqui; a `--sheet-top` da demonstração perdia a margem segura → resolvida aqui.
- `/code-review`: a janela que cruza 760 px com o painel aberto não empilha a entrada do voltar → descartada (é do
  `BackCloses` da etapa 3, que empilha ao abrir; o caso pede girar um tablet com o painel aberto).
- O `back-closes.spec.ts` (e, uma vez, o `dialog.spec.ts`, o voltar do Android) instável no `npm test` completo → #633.

## 5. Mês no celular, com os atalhos

**Revisar:** não — os dados são os do Mês de hoje; os atalhos levam a telas que já existem, e os prints vão no PR final.

### Objetivo
No celular, o Mês abre no gasto do dia a dia e no que sobrou, e cada bloco leva ao lugar certo:
- "Fora do normal" leva a Tendências;
- a categoria aberta tem "Ver em Transações" e, com gasto recorrente, a etiqueta "recorrente" e o link "Recorrentes";
- o aviso de lançamentos pendentes no banco leva a Transações só com eles;
- o de mês incompleto leva à conexão com o banco;
- o de pendências leva à Revisar.

### Onde mexe
Front, `front/src/app/`:
- `transaction/month-page.ts`, `.html` e `.css`:
  - no celular, a ordem do protótipo: dia a dia e sobrou; depois fora da rotina, total, entradas, "Fora do normal" e as
    categorias (que abrem as transações, Dia a dia | Tudo);
  - os avisos ficam no topo;
  - os atalhos são links (`routerLink`) nas duas larguras.
- A etiqueta "recorrente":
  - nas linhas da categoria aberta, cruzando no front o `transactionId` com as `occurrences` de
    `GET /api/recurring?period=`;
  - a consulta só sai quando uma categoria é aberta, uma vez por mês.
- `transaction/transactions-page.ts`: parâmetros de consulta novos, ao lado do `favorecido` e do `conta` de hoje:
  - `?categoria=<id>`: o filtro de categoria do mês, com o período;
  - `?provisorios=1`: o `provisional=true` da etapa 2, com o período e um chip "Pendentes no banco" que limpa.
- `recurring/recurring-page.ts`: `?categoria=<id>` filtra os recorrentes pela `categoryId`, com um chip que limpa.
- Os destinos:
  - "Fora do normal" → `/tendencias`;
  - "Ver em Transações" → `/transacoes/<mês>?categoria=<id>`;
  - "Recorrentes" → `/recorrentes/<mês>?categoria=<id>`;
  - pendentes no banco → `/transacoes/<mês>?provisorios=1`;
  - mês incompleto → `/sistema#conexao`;
  - pendências → `/revisar/<mês>`.
- `tools/e2e/mes.e2e.mjs` e `celular.e2e.mjs`: os atalhos.

Não mexe: o back, os números do Mês, a Revisar.

### Comportamentos
- Specs:
  - cada atalho tem o destino da lista acima;
  - a etiqueta "recorrente" aparece só nas linhas que estão nas `occurrences`;
  - Transações com `?categoria=` filtra a categoria no mês, e com `?provisorios=1` pede `provisional=true` e mostra o
    chip;
  - Recorrentes com `?categoria=` filtra e mostra o chip;
  - sem parâmetro, as duas telas ficam iguais a hoje.
- Jornada:
  - em 390 px e em 1440 px, "Ver em Transações" mostra as mesmas transações da categoria aberta (contra
    `GET /api/transactions/search`);
  - o aviso de pendentes leva à lista com o mesmo número do `provisionalCount`;
  - o axe passa.

### Decidido
- **Desenho**: o Mês do protótipo (#625, rodada 2), com os atalhos.
  - Valem os artboards da seção "Mês" e os de "Estados": mês incompleto, valores escondidos e "Tudo em dia ✓" sem
    pendências.
  - Viewport 390 × 800. No computador, só os links novos aparecem; a ordem e o layout ficam.
- Os atalhos valem nas duas larguras: são links para telas que já existem, e o mesmo link no PC não atrapalha.
- Parâmetros em português, como o `favorecido` e o `conta` que já existem.

### Parar se
- A busca com `categoryId` e período não trouxer as mesmas transações que a categoria aberta mostra no Mês (a diferença
  é de regra do Mês, não de tela).
- Os recorrentes não tiverem a `categoryId` para filtrar (pede mudar o back).
- O cruzamento da etiqueta "recorrente" precisar de mais de uma consulta por mês.

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- Prints no PR (`comprovar-pr`):
  - o Mês no celular, com uma categoria aberta, a etiqueta e os atalhos;
  - Transações com o chip "Pendentes no banco".
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- Mês (`transaction/month-page.*`):
  - no celular (`Viewport.phone`), a ordem do protótipo: em cima, o gasto do dia a dia e, embaixo dele, o que sobrou
    no dia a dia, com a faixa das categorias (`.phone-hero`); depois o livro-caixa (fora da rotina, total, entradas e
    o que sobrou com o fora da rotina, `.phone-ledger`), o "Fora do normal" e as categorias. Os dois números lado a
    lado não cabiam em 390 px. No computador, os dois cartões de sempre (a faixa virou um `ng-template` usado pelos
    dois).
  - os avisos ganharam o atalho, nas duas larguras: "Ver os pendentes →" (`/transacoes/<mês>?provisorios=1`), "Ver a
    conexão →" (`/sistema#conexao`) e o "Revisar agora →" e o "Revisar →" da "Sem categoria" viraram links para
    `/revisar/<mês>` (eram botões com `router.navigate`).
  - a categoria aberta tem "Ver em Transações →" (`/transacoes/<mês>?categoria=<id>`) e, quando alguma linha é de um
    recorrente da mesma categoria (ou de uma filha), "Recorrentes →" (`/recorrentes/<mês>?categoria=<id>`).
  - a etiqueta "recorrente" (tom `ok`) nas linhas que estão nas `occurrences` de `GET /api/recurring?period=`. A
    consulta só sai quando uma categoria abre, uma vez por mês e por visão geral (uma correção, um desfazer ou uma
    sincronização pedem de novo).
- Transações: `?categoria=<id>` começa o filtro de categoria (`linkedSignal`; as opções marcam a escolhida com
  `[selected]`, porque chegam depois do parâmetro); `?provisorios=1` pede `provisional=true`, com o chip "Pendentes no
  banco", cujo × tira só esse parâmetro. `SearchFilter.provisional` em `api/types.ts`.
- Recorrentes: `?categoria=<id>` filtra pela `categoryId` (ela ou uma filha dela), com o chip "Categoria: …" e
  "Nenhum recorrente em …" quando nada sobra.
- `shared/ui/filter-chip.ts` (novo, `FilterChip`): o chip do filtro que veio de um link, com o × de 44 px de alvo. Usado
  nas Transações (favorecido, conta e pendentes, no lugar do `.payee-chip` de lá) e nos Recorrentes. Seção no
  catálogo e linha no `front/CLAUDE.md`.
- Jornadas: `tools/e2e/atalhos-do-mes.mjs` (novo) registra as duas jornadas nas duas larguras (`mes.e2e.mjs` em
  1440 px, `celular.e2e.mjs` em 390 px com toque): "Ver em Transações" mostra o mesmo número de transações que a
  categoria do `/api/month` e a busca da API (e a busca traz os mesmos ids da categoria), o aviso de pendentes leva à
  lista com o `provisionalCount`, o × tira o filtro, e o axe passa no Mês com a categoria aberta e na lista dos
  pendentes. O `racha.e2e.mjs` e o `listas.e2e.mjs` acompanharam o chip novo e o link do "Revisar agora".

**Verificado.** `cd front; npm test` (724, 12 rodadas completas seguidas sem falha depois da correção do #633),
`npm run lint`, `npm run format:check`, `node --test tools/*.test.mjs` (485), `node tools/e2e/rodar.mjs` (70 jornadas) e
`node tools/verificar.mjs`, verdes. Na demonstração, a busca com `categoryId` e o período bate com a categoria do Mês em
todos os meses e categorias (o "Parar se" 1 não se aplicou).

**Decisões.**
- "Fora do normal" continua levando a `/tendencias/<mês>` (o link já existia, com o mês): o contrato diz
  `/tendencias`, e o mês na URL só põe Tendências no mesmo mês. O spec do Mês confere esse destino.
- O atalho "Recorrentes" só aparece quando o destino mostra algo: o recorrente da linha tem de ser da categoria
  aberta (ou de uma filha), a mesma regra do filtro dos Recorrentes. A etiqueta "recorrente" vale para qualquer
  ocorrência.
- O chip "Pendentes no banco" tira só o `provisorios` (`queryParamsHandling: 'merge'`) e fica no mês; o de favorecido
  e o de conta continuam voltando a `/transacoes`.

**Pegadinhas.**
- O `HttpTestingController` entrega no `flush` o mesmo objeto: para o `OverviewStore` ver uma visão geral "nova" no
  spec, o teste manda uma cópia (`{ ...overview }`).
- A tela de Transações só põe a categoria no `select` quando as opções chegam: o `[value]` do `select` não se reaplica
  depois, por isso o `[selected]` em cada opção.
- Na linha estreita do Mês no celular, a etiqueta "recorrente" virava "re…" (as etiquetas de `.name-tags` cedem antes
  do nome): ela tem `min-width: max-content`, e o nome é que corta. As outras etiquetas da linha seguem a regra geral
  (o que ainda corta em 390 px é da etapa 8).

**Pendências.**
- O CI do PR caiu no `back-closes.spec.ts` e no `dialog.spec.ts` (#633) → resolvida aqui. A causa era do `BackCloses`:
  os ids das camadas recomeçam em 1 a cada instância, e o voltar que caía numa entrada deixada por outra instância (no
  jsdom, outro teste do mesmo worker; no app, uma carga anterior da página) com um id que esta não tinha aberto a
  tomava por órfã e passava direto, sem fechar a camada. As entradas agora levam a marca da instância
  (`cofreCamadaDe`), e a de outra conta como uma entrada comum. Os dois specs começam numa entrada limpa no fim do
  histórico (o `length` dependia de onde o teste anterior tinha parado), e um caso novo cobre a entrada de outra
  carga. O #633 fecha no PR final.
- `/code-review`: o "Recorrentes →" levava a uma lista vazia quando o recorrente era de outra categoria → resolvida
  aqui; a etiqueta ficava velha depois de uma correção ou sincronização → resolvida aqui; o alvo de 44 px do × cobria o
  fim do texto do chip → resolvida aqui (cresce para fora do chip).
- `/code-review`: trocar de mês nas Transações ou nos Recorrentes perde o `?categoria=` (o `MonthSwitcher` não leva a
  consulta) → descartada (o atalho é do mês aberto; o de favorecido já se comporta assim, e manter pediria mudar o
  `MonthSwitcher` de todas as telas).
- `/code-review`: com o Mês em "Dia a dia", "Ver em Transações" lista também as fora da rotina da categoria →
  descartada (o contrato fixa o destino `?categoria=<id>`, e a jornada confere que são as transações da categoria; a
  lista marca as "fora da rotina").
- `/code-review`: com `?categoria=`, o resumo dos Recorrentes ("Comprometido todo mês") continua sendo de todos →
  descartada (o resumo é do mês, e o chip diz que a lista está filtrada).
- `/code-review`: `?categoria=` de uma categoria que não está nas opções (arquivada, apagada) filtra sem mostrar no
  `select` → descartada (só um link velho chega a isso; a lista vazia diz "Nada encontrado com esses filtros").

## 6. Revisar no toque

**Revisar:** não — a Revisar já tem palpite, Pular e Desfazer; a etapa troca o teclado pelo toque no celular.

### Objetivo
No celular, a Revisar mostra um cartão por vez: o palpite em destaque, duas alternativas e "Outra categoria". Ao
classificar, a próxima entra sozinha. Há progresso, aviso com Desfazer e "Tudo revisado." no fim.

### Onde mexe
Front, `front/src/app/review/`:
- `review-page.ts`, `.html` e `.css`. Com `phone()`:
  - um cartão por vez (a transação, o favorecido sem cortar, o valor);
  - o primeiro palpite em botão grande, os outros dois menores e "Outra categoria…" (o `category-picker` em tela
    cheia);
  - "Pular" sem a tecla (`<kbd>` escondido no celular);
  - o progresso ("3 de 7");
  - "Tudo revisado." quando a fila acaba.
- Os atalhos de teclado continuam no computador.
- `shared/back-closes.ts`: a folha da categoria entra no histórico.
- `tools/e2e/revisar.e2e.mjs` e `celular.e2e.mjs`.

Não mexe: o back (os palpites já vêm no `GET /api/review`), a Revisar no computador.

### Comportamentos
- Specs:
  - com `phone`, um cartão por vez, e o próximo depois de classificar;
  - o progresso conta as revisadas;
  - Desfazer volta o cartão;
  - sem palpite, só "Outra categoria…";
  - o `<kbd>` não aparece no celular.
- Jornada:
  - em 390 px, zerar um mês da demonstração só tocando no palpite ou em "Pular";
  - o contador da aba Revisar acompanha;
  - "Tudo revisado." no fim;
  - o axe passa.

### Decidido
- **Desenho**: a Revisar do protótipo (#625).
  - Um cartão por vez, palpite em destaque, duas alternativas, "Outra categoria", progresso, aviso com Desfazer e
    "Tudo revisado.".
  - Valem os artboards da seção "Revisar", no viewport 390 × 800.
- Sem gesto de arrastar: o protótipo não tem, e botões de 44 px bastam.

### Parar se
- O cartão único pedir uma fila diferente da que o `GET /api/review` devolve (ordem ou paginação).
- Desfazer no celular não voltar o cartão sem mudar o `shared/undo.ts`.

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- Prints no PR (`comprovar-pr`, celular):
  - o cartão com palpites;
  - o aviso com Desfazer;
  - "Tudo revisado.".
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- Revisar (`review/review-page.*`), com `Viewport.phone` (a classe `phone` no host; o CSS é `:host(.phone)`, sem
  `@media`):
  - o progresso ("3 de 7 revisados" e a barra) desce do topo para cima do cartão (`.phone-progress`);
  - o cartão da vez, um por vez: o palpite em botão grande (com ✓ no lugar do ↵), o motivo, as duas alternativas
    em duas colunas e "Outra categoria…" (`.other`), que abre um `app-dialog phone` com o `CategoryPicker` no modo
    `sheet`; escolher fecha a folha e grava pela classificação de sempre (`choose`). Sem palpite, a dica "Ainda não
    tenho palpite… Escolha na lista." e só "Outra categoria…";
  - a revisada aberta troca a categoria pela mesma folha ("Trocar a categoria…"): a escolha vai para o "Ao salvar",
    e o Salvar grava, como no computador;
  - nenhum `<kbd>` no celular (os atalhos de teclado continuam valendo, mas não aparecem);
  - a lista do mês ("A revisar" e "Revisadas") recolhida num `details` embaixo do cartão, com o resumo "A revisar · N
    · Revisadas · M"; o conteúdo é o mesmo `ng-template` do computador;
  - alvos de 44 px (voltar, links, Fora da rotina, Pular, alternativas, linhas da lista) e o aviso acima da margem
    segura.
- O que vem depois de classificar (a próxima pendente, o aviso com Desfazer, "Tudo revisado.") é o que a tela já
  fazia: a fila do `GET /api/review` e o desfazer pelo histórico da própria Revisar (o "Parar se" não se aplicou: nem
  a fila nem o `shared/undo.ts` mudaram).
- `shared/`: usados `Viewport`, `Dialog` (que já empilha o voltar pelo `BackCloses`) e o `CategoryPicker` com
  `sheet`. Nada criado; `shared/back-closes.ts` não precisou mudar.
- Specs (`review-page.spec.ts`, "no celular, o cartão no toque"): um cartão por vez com o progresso e a lista
  recolhida; o palpite, as alternativas e "Outra categoria…" sem a busca no cartão; nenhum `<kbd>`; tocar no palpite
  classifica e a próxima entra com o progresso andando e o aviso com Desfazer; a alternativa; Desfazer volta o
  cartão; sem palpite, a folha grava ao escolher; o Esc na folha não volta para o mês; a revisada pela folha só muda
  o "Ao salvar"; no computador nada muda.
- Jornadas (`tools/e2e/celular.e2e.mjs`, 390 px com toque): zerar o mês com menos pendentes só no toque, com o
  progresso a cada uma, "Tudo revisado.", o axe nele, e o número da aba Revisar menor ao voltar ao Mês; Pular leva à
  próxima, o palpite classifica e o Desfazer do aviso volta o cartão, com os alvos de 44 px e o axe no cartão; o axe
  na folha da categoria e o voltar que a fecha sem sair da Revisar. Cada jornada desfaz o que gravou.

**Verificado.** `cd front; npm test` (735), `npm run lint`, `npm run format:check`, `node --test tools/*.test.mjs`
(485), `node tools/e2e/rodar.mjs` (73 jornadas) e `node tools/verificar.mjs`, verdes. As invariantes do back não se
aplicam (a etapa é só do front).

**Decisões.**
- A jornada de zerar o mês toca no palpite quando há e, sem ele, em "Outra categoria…" e numa categoria: nenhum mês
  da demonstração tem palpite em todas as pendentes (novembro não tem nenhum), e "Pular" não zera. Continua só no
  toque, como o "Pronto quando" da issue pede ("A Revisar zera um mês só no toque").
- A revisada aberta no celular usa a mesma folha da categoria, não a busca embutida: a busca embutida abria a lista
  suspensa por cima do cartão, que no celular não cabe.
- Com a folha da categoria aberta, as teclas da Revisar não respondem (o Esc dela fecha a folha, não volta ao mês).
- O toast continua o da Revisar (não o `app-toast`): a tela é imersiva no celular, sem as abas (etapa 3), e o desfazer
  dela devolve o cartão.

**Pegadinhas.**
- No celular, a categoria se escolhe numa folha com os grupos fechados: a jornada abre o primeiro grupo e toca na
  primeira subcategoria.
- O `front/node_modules` velho (sem `@angular/service-worker`) quebra o build: `npm ci` em `front/`.

**Pendências.**
- O resumo do `details` repete o "A revisar · N" do título do bloco logo abaixo → descartada (o título nomeia o bloco
  e é o mesmo do computador; tirá-lo pediria outro template para a lista).
- `/code-review`: tocar numa linha da lista recolhida trocava o cartão fora da vista → resolvida aqui (a tela volta
  ao topo, com o progresso e o cartão); a folha ficava aberta e as teclas mudas quando a janela passava de 760 px → resolvida aqui (a folha só vale
  no celular e fecha); a escolha na folha valia para a transação da vez, mesmo que a fila tivesse mudado com ela
  aberta → resolvida aqui (só vale para a de quando a folha abriu); o resumo do `details` perdia o marcador ▸ →
  resolvida aqui; a jornada achava a pendente com palpite só pelo nome e supunha um grupo com subcategorias e uma
  pendente por toque → resolvida aqui.
- Nos prints, a barra do topo da Revisar (fixa no topo) passava por baixo da faixa da demonstração ao rolar, também no
  computador → resolvida aqui (`styles/content.css`: com a faixa, ela para embaixo dela, como o painel lateral).
- `revisar.e2e.mjs`, citado em "Onde mexe", não mudou: as jornadas dele são de computador e continuam passando; as de
  390 px ficam no `celular.e2e.mjs`, que já abre o navegador como celular → resolvida (aqui, no `celular.e2e.mjs`).

## 7. Explorar: busca e cartões vivos

**Revisar:** não — cada cartão lê uma rota que já existe; os prints vão no PR final.

### Objetivo
A aba Explorar vira um painel: busca no topo (o termo cai em categorias ou em transações) e um cartão por tela, cada
um com uma informação viva. Depois vêm Sistema, "Sincronizar agora" e o aviso de versão nova. Os valores respeitam o
olho.

### Onde mexe
Front, `front/src/app/explore/` (a pasta da etapa 3):
- `explore-page.ts`, `.html` e `.css`: a busca, os cartões e o bloco do Sistema.
- Busca:
  - as categorias que casam com o termo (`GET /api/accounts/options/search?q=`, a busca pelo caminho que o seletor já
    usa) levam a `/transacoes/<mês>?categoria=<id>`;
  - as transações do mês que casam (`GET /api/transactions/search?from=&to=&q=&limit=5`) abrem a folha da etapa 4;
  - "Ver todas em Transações" leva a `/transacoes/<mês>?busca=<termo>` (parâmetro novo em `transactions-page.ts`, que
    preenche a busca de lá).
- Os cartões. Cada um carrega sozinho e em paralelo, com o próprio esqueleto (`shared/ui/skeleton.ts`); o que falhar
  mostra só o nome da tela.

  | Cartão | Informação viva | De onde vem |
  |---|---|---|
  | Transações | o total gasto no mês | `GET /api/month/{period}` (`spent.total`) |
  | Recorrentes | "Faltam R$ X de R$ Y este mês" | `GET /api/recurring?period=` (`committed` menos a soma dos `paidAmount`, nunca abaixo de zero) |
  | Tendências | mini linha do gasto dos últimos 6 meses | `GET /api/trends` (`months[].spent`) |
  | Início | "Você tem hoje" | `GET /api/net-worth` (`total`) |
  | Categorias | quantas categorias | o `total` de `GET /api/accounts?klass=EXPENSE&limit=1` (nunca o plano inteiro, #558) |
  | O que o Cofre aprendeu | "+N regras esta semana" (ou "N regras", com zero) e "Juntar? N" quando houver | `GET /api/rules` (`counts.recent`, etapa 2) e `GET /api/payees` (`mergeCount`) |

- Bloco do Sistema:
  - a última sincronização (`lastSyncAt` das conexões) e "Sincronizar agora" (`system/sync.ts`);
  - a versão, e o aviso de versão nova (o da casca, da etapa 1, e o do instalador, do `UpdateStore`) com o botão de
    cada um.
- `shared/ui/explore-card.ts` (novo, no catálogo): título, informação viva, esqueleto e link.
- `tools/e2e/celular.e2e.mjs`: o Explorar.

Não mexe: o back (nenhuma rota de resumo), as telas de destino.

### Comportamentos
- Specs:
  - cada cartão mostra o valor da rota dele (com dados inventados nas specs);
  - um cartão que falha não derruba os outros;
  - com o olho fechado, os valores somem e os números de contagem ficam;
  - "Faltam" nunca fica negativo;
  - a busca acha a categoria sem acento ("mercado" acha "Mercado") e mostra até 5 transações;
  - "Ver todas" leva com o termo.
- Jornada:
  - em 390 px, cada cartão leva à tela dele;
  - o total do cartão Transações bate com o `GET /api/month/{period}`;
  - a busca de um termo da demonstração acha a categoria e a transação;
  - o axe passa.
- No handoff: o tempo até o último cartão aparecer na jornada de celular. Se passar de 1 s, a pendência vira issue
  (a rota de resumo), não código nesta etapa.

### Decidido
- **Desenho**: o "Mais como painel" do protótipo (#625, rodada 2), no viewport 390 × 800.
  - Busca no topo, um cartão por tela com a informação viva, depois Sistema, "Sincronizar agora" e o aviso de versão
    nova.
  - Valem os artboards da seção "Mais" e os de "Estados" (sem conexão, valores escondidos).
- Os textos que mudam do protótipo:
  - Recorrentes diz "Faltam R$ X de R$ Y este mês", no lugar de "próxima: amanhã", que o Cofre não sabe (#627, "Em
    aberto" 2);
  - Início diz "Você tem hoje", não "patrimônio" nem "o que sobrou", que é do Mês (ADR-0027; #627, "Em aberto" 4);
  - "Juntar?" é de favorecidos, não de regras.
- Sem rota de resumo (#627, "Em aberto" 3): seis cartões pequenos em paralelo, cada um com esqueleto, e a medida no
  handoff.

### Parar se
- Alguma informação viva da tabela não sair da rota indicada sem mudar o back.
- O `GET /api/payees` não der o `mergeCount` sem trazer a lista inteira (o `limit` pequeno tem que bastar).
- A busca de transações no mês precisar de algo que o `q` de hoje não faz.

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- Prints no PR (`comprovar-pr`, celular):
  - o Explorar carregado;
  - o Explorar com o olho fechado;
  - a busca com resultado.
- `node tools/verificar.mjs` verde (o catálogo com o `explore-card`).
- O tempo do Explorar no handoff.

### Handoff

**Feito.**
- Explorar (`explore/explore-page.*`): a busca no topo (`SearchField`) e, sem termo, o aviso de versão nova, os seis
  cartões em duas colunas e o bloco do Sistema.
  - A busca (com a pausa do `debouncedSearch`) pede ao mesmo tempo as categorias (`GET /api/accounts/options/search`,
    só as que são categoria, até 5, "Mãe › Filha") e as transações do último mês com dado
    (`GET /api/transactions/search?from=&to=&q=&limit=5`; com período o back devolve todas e o `total`, e a tela mostra
    as 5 primeiras). A categoria leva a `/transacoes/<mês>?categoria=<id>`; a transação abre a folha da etapa 4
    (`TransactionDrawerStore`); "Ver todas as N em Transações" leva a `/transacoes/<mês>?busca=<termo>`. Com termo, os
    cartões saem (como no protótipo). A busca que falha diz "Não deu para buscar agora" e não para as próximas; ela
    refaz quando o mês chega ou muda.
  - Os cartões (`ExploreCard`), cada um com a sua consulta, em paralelo, e o próprio esqueleto; o que falha mostra só o
    nome e continua sendo link. Transações: `spent.total` do `GET /api/month/{mês}`, "gasto em <mês>". Recorrentes:
    "Faltam R$ X" / "de R$ Y este mês", `committed` menos a soma dos `paidAmount`, nunca abaixo de zero. Tendências: a
    mini linha do `spent.total` dos meses com gasto de `GET /api/trends?months=6` (sem linha, e "Ainda cedo…", com menos
    de dois). Início: "Você tem hoje", o `total` de `GET /api/net-worth`, com o sinal quando negativo. Categorias: as de
    despesa ativas, de `GET /api/accounts/options/tops?klass=EXPENSE` (a decisão da parada, em "Pendências"). O que o Cofre aprendeu: "+N regras esta semana" (ou "N regras"), de `GET /api/rules?limit=1`
    (`counts`), e "Juntar? N" de `GET /api/payees?limit=1` (`mergeCount`). Os valores passam pelo `formatMoney`: o olho
    os troca por "••••" sem pedir nada de novo; as contagens ficam.
  - Uma visão geral nova (sincronização, correção, desfazer) pede os cartões de novo; o pronto fica com o valor até a
    resposta nova, e os do mês voltam ao esqueleto quando o mês muda.
  - Sistema: "Conexão com o banco e versão" (link para `/sistema`) com a última sincronização e a versão, e
    "Sincronizar agora" quando há conexão. O aviso de versão nova: o da casca (etapa 1, "Recarregar") ou o do
    instalador (`UpdateStore`, "Ver" abre o painel da atualização).
- Transações: `?busca=<termo>` preenche a busca (`linkedSignal`), com spec.
- `shared/`: novo `ui/explore-card.ts` (`ExploreCard`, com seção no catálogo); `system/sync.ts` foi para `shared/sync.ts`
  (o Sistema, a casca e o Explorar usam). Usados: `SearchField`, `Skeleton`, `Tag`, `debouncedSearch`, `OverviewStore`,
  `TransactionDrawerStore`, `UpdateStore`, `ShellUpdateStore`. `front/CLAUDE.md`, "O que já existe": as duas linhas.
- Specs (`explore/explore-page.spec.ts`, 17): cada cartão com o valor e o link da rota dele; o `limit=1` das regras e
  dos favorecidos; o que falha mostra só o nome e não derruba os outros; o esqueleto enquanto espera; o olho; "Faltam"
  nunca negativo; a mini linha; a busca sem acento com até 5 transações; "Ver todas" com o termo; a folha ao tocar; a
  busca vazia e a que falha; o sinal do Início; a visão geral nova recarrega; o Sistema.
- Jornadas (`tools/e2e/celular.e2e.mjs`, 390 px com toque): cada cartão (e o Sistema) leva à tela dele, com alvo de
  44 px; o total do cartão Transações bate com o `GET /api/month/{mês}`, nada passa da largura, e o olho esconde os
  valores e deixa as contagens; a busca acha a categoria digitada sem acento e a transação por uma palavra do nome, o
  axe passa com o resultado, e "Ver todas" chega às Transações com o termo no campo; o axe no Explorar carregado. A
  jornada "o Explorar provisório…" saiu (a do axe nova a substitui), e a das três abas procura o cartão e o link do
  Sistema.

**Tempo do Explorar.** Na jornada de celular sobre a demonstração (o jar local, Chromium headless), o último cartão
apareceu em 202 a 256 ms (quatro rodadas) desde o `goto`: abaixo de 1 s, sem issue da rota de resumo.

**Verificado.** `cd front; npm test` (753), `npm run lint`, `npm run format:check`, `node tools/verificar.mjs` e
`node tools/e2e/rodar.mjs` (76 jornadas antes das correções do `/code-review`; depois delas, as 17 do
`celular.e2e.mjs` com o jar refeito), verdes. As invariantes do back não se aplicam (a etapa é só do front).

**Decisões.**
- O mês do Explorar é o último com dado (`OverviewStore.lastMonth`), o mesmo em que o Mês e as Transações abrem.
- Os cartões em duas colunas (`auto-fill`, mínimo de 150 px), como no protótipo; o aviso de versão nova fica acima
  deles.
- O texto do cartão Transações é "gasto em <mês>" (o protótipo dizia "63 lançamentos": o `GET /api/month` não dá essa
  contagem sem a lista).

**Pegadinhas.**
- O `HttpTestingController` entrega no `flush` o mesmo objeto (a do handoff 5): o spec da visão geral nova manda uma
  cópia.
- A busca usa o `combineLatest` do termo com o mês: aberta direto, sem a visão geral, a primeira busca sai só com as
  categorias e refaz quando o mês chega.
- O `front/node_modules` velho (sem `@angular/service-worker`) quebra o build: `npm ci` em `front/`.

**Pendências.**
- O cartão Categorias: a rota do contrato (`GET /api/accounts?klass=EXPENSE&limit=1`) devolve uma lista, sem `total`
  ("Parar se" 1) → resolvida (parada da etapa; o usuário respondeu `/seguir A` em 2026-12-14): a contagem sai de
  `GET /api/accounts/options/tops?klass=EXPENSE` (as de topo de despesa e a soma das filhas ativas de cada uma), sem
  mudar o back.
- `/code-review`: a busca que falhava parava as próximas → resolvida aqui; o Início perdia o sinal do negativo →
  resolvida aqui; os cartões ficavam com o número velho depois de "Sincronizar agora" ou de um desfazer → resolvida
  aqui; a busca antes da visão geral ficava sem transações → resolvida aqui; o cartão do mês mostrava o valor do mês
  velho com o nome do novo → resolvida aqui; as consultas não se cancelavam ao sair da tela → resolvida aqui;
  "últimos 1 meses" → resolvida aqui.
- `/code-review`: "Faltam" pode sair menor que o devido quando um recorrente foi pago acima do típico (o excesso
  esconde um que não foi pago) → descartada aqui (o contrato fixa a conta: `committed` menos a soma dos `paidAmount`,
  nunca abaixo de zero; mudá-la é decisão, e cabe na mesma pergunta se o usuário quiser).
- A jornada "na Revisar, Pular leva à próxima…" (etapa 6) falhou uma vez no axe por contraste (`.skip`, `.payee-line`)
  no meio da animação de entrada do cartão, e passou nas rodadas seguintes → descartada (nada desta etapa mexe na
  Revisar; se voltar no CI, a jornada espera as animações antes do axe).

## 8. As outras telas cabem no celular

**Revisar:** não — ajustes de layout das telas que o Explorar abre; os prints vão no PR final, onde o usuário ensaia
tudo no celular.

### Objetivo
Transações, Recorrentes, Tendências, Início, Categorias, O que o Cofre aprendeu (e Todas as regras) e Sistema funcionam
em 390 px:
- nada cortado nem com rolagem de lado;
- nada que dependa de passar o mouse ou de teclado;
- alvos de 44 px ou mais;
- o ‹ do topo volta ao Explorar.

### Onde mexe
Front, `front/src/app/`:
- as telas das Visões e dos Cadastros e o Sistema: `transaction/transactions-page.*`, `recurring/recurring-page.*`,
  `trend/trends-page.*`, `account/account-page.*`, `account/balance-chart.ts`, `category/`, `learned/`, `rule/`,
  `system/`.
- O que a M3 listou e ainda vale (`docs/plan/mobile/M3-celular-dia-a-dia.md`, "o que quebra"):
  - o `balance-chart` com `mousemove` passa a responder ao toque;
  - o `shared/ui/tip.ts` abre no toque;
  - os `<kbd>` somem no celular;
  - as tabelas viram listas;
  - os painéis laterais (`app-side-panel`) ocupam a tela, com ‹;
  - os campos ficam com 16 px.
- O topo da etapa 3 mostra ‹ (volta pelo histórico) nas telas que não são aba.
- `tools/e2e/celular.e2e.mjs`: uma passada por tela.

Não mexe: o back, o computador (cada mudança fica abaixo de 760 px).

### Comportamentos
- Specs: o `balance-chart` mostra o valor do ponto tocado (`pointerdown`), e o `tip` abre no toque.
- Jornada:
  - em 390 px, cada tela abre a partir do Explorar sem rolagem de lado (`scrollWidth` igual a `clientWidth`);
  - o ‹ volta ao Explorar;
  - o axe passa em cada uma.
- As jornadas de desktop continuam verdes sem mudar.

### Decidido
- O desenho das telas fora do protótipo segue os padrões dele (#625):
  - o topo com ‹;
  - listas no lugar de tabelas;
  - os painéis em tela cheia;
  - alvos de 44 px;
  - os tokens e componentes do Fundamentos.
- Nenhuma tela nova e nenhuma informação a menos: o celular mostra o mesmo que o computador, empilhado.

### Parar se
- Uma tela precisar perder uma função no celular para caber (decisão do usuário).
- O `balance-chart` precisar trocar de biblioteca ou de técnica de desenho.

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde, com a passada por tela em 390 px.
- Prints no PR (`comprovar-pr`, celular): uma de cada tela.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- `styles/phone.css` (novo): tudo o que vale em toda tela no celular, sob o `data-phone` que a casca põe no `<html>`
  (um `effect` do `Viewport.phone`, o mesmo sinal): os `<kbd>` (e o `.kbd` do seletor de categoria) somem; campos com
  16 px (`--text-xl`) e 44 px de altura; `.btn`, `.link-btn`, `.icon-btn`, `.list-row`, os botões do `Chips` e do
  `Segmented`, a posição no cabeçalho do painel (↑ ↓) e os itens de menu com 44 px; os chips numa linha só, que rola
  dentro dela. O CSS de uma tela pergunta por
  `:host-context([data-phone])` (Recorrentes, Início, Categorias, `RuleList`, `Tip`).
- O que a lista estreita esconde (`.hide-narrow`, `.hide-medium`) volta no celular numa linha embaixo (`.phone-line`,
  desenhada só com `phone()`, para o DOM do computador não mudar): a categoria nas Transações; o saldo inicial, as
  entradas e as saídas no mês a mês do Início; a categoria e o número de transações em O que o Cofre aprendeu; a
  causa e as contagens no Histórico do Sistema; a média e o "quem mais pesa" nas Tendências; os meses (pontinhos com a
  inicial) nos Recorrentes.
- Tendências: no celular, os meses um embaixo do outro (`.phone-months`, a barra deitada, o gasto, as entradas e o que
  sobrou; o mês aberto em destaque), no lugar das colunas que rolavam de lado dentro do cartão.
- Categorias: sem hover, as ações ficam sempre à vista, numa linha embaixo do nome; a dica dos atalhos 1–9 (teclado)
  não aparece no celular.
- `TopBar`: o ‹ (`back`, `backed`) nas telas que não são aba; o nome do Cofre virou alvo de 44 px. A casca volta à
  última aba aberta (com a query), ou ao Explorar quando a tela abriu direto.
- `SidePanel` com `heading` (o favorecido e as Regras gerais em O que o Cofre aprendeu, a atualização): no celular,
  tela cheia, o ‹ à esquerda do título no lugar do × e o voltar do Android fecha (`BackCloses`).
- `balance-chart`: `pointerdown`/`pointermove` no lugar do `mousemove` (o dedo que toca ou arrasta de lado mostra o
  dia; `touch-action: pan-y`), o dia sob o ponteiro numa função pura (`pointAt`), o balão dentro do gráfico na tela
  estreita; o mouse (ou a caneta) que sai apaga, o dedo que solta deixa à vista.
- `Tip`: abre e fecha no toque (o dedo e a caneta), o toque fora fecha, alvo de 44 px num `::before`; o hover só com
  `@media (hover: hover)`. O clique do mouse e a tecla seguem como antes.
- Specs: `balance-chart.spec.ts` (o `pointAt`, o toque mostra o saldo do dia e fica, o mouse que sai apaga) e
  `tip.spec.ts` (o toque abre, fecha e tira o foco; o toque fora fecha; o clique do mouse não prende).
- Jornadas (`tools/e2e/celular.e2e.mjs`, 390 px com toque): uma por tela que o Explorar abre (Transações, Recorrentes,
  Tendências, Início, Categorias, O que o Cofre aprendeu e Sistema): sem rolagem de lado, nenhum alvo abaixo de 44 px
  no conteúdo e no topo, nenhum `<kbd>`, nenhum campo abaixo de 16 px, o axe sem achado grave e o ‹ que volta ao
  Explorar. Mais: Todas as regras (aberta direto, o ‹ leva ao Explorar) e o favorecido aberto em tela cheia (axe no
  painel, alvos de 44 px nele, o voltar o fecha), e o toque no gráfico do Início mostra o saldo do dia.
- `front/CLAUDE.md`, "O que já existe": o `styles/phone.css` e a `.phone-line`, o ‹ do `TopBar` e o `SidePanel` no
  `BackCloses`. O catálogo mostra o topo com o ‹.

**Verificado.** `cd front; npm test` (758), `npm run lint`, `npm run format:check`, `node tools/verificar.mjs` e
`node tools/e2e/rodar.mjs` (85 jornadas, com as 26 do `celular.e2e.mjs`), verdes; as jornadas de desktop não mudaram.
As invariantes do back não se aplicam (a etapa é só do front).

**Decisões.**
- Uma marca no `<html>` e um CSS global para o que vale em toda tela (o mesmo caminho do `data-standalone` da etapa
  1), em vez de um `phone` em cada componente; o corte continua sendo o do `Viewport`.
- O ‹ volta à última aba, não pelo histórico: trocar o mês ou o filtro na tela empilha entradas, e o ‹ pararia em cada
  uma. O voltar do Android continua andando pelo histórico.
- Nas listas, o nome comprido continua com reticências (como no computador); o nome inteiro está no painel.
- "As tabelas viram listas": o Cofre já não tinha `<table>`; a única grade de colunas que rolava de lado (os meses das
  Tendências) virou lista.

**Pegadinhas.**
- A `.phone-line` repetiria a coluna quando a lista é larga (o celular deitado): ela some acima de 520 px de lista
  (`@container list`, em `styles/phone.css`). Entre 521 e 720 px, o número de transações de O que o Cofre aprendeu
  (`.hide-medium`) não aparece, como no computador com a lista nessa largura.
- No toque, o "?" fica com o foco, e o foco também mostra a dica: fechar pelo toque tira o foco.
- O `SidePanel` empilha o voltar ao abrir; trocar entre "Regras gerais" e um favorecido recria o painel (dois ramos do
  `@if`), e a entrada do voltar troca junto.

**Pendências.**
- `/code-review`: a dica não fechava no segundo toque (o foco e o hover grudado) → resolvida aqui; a linha de baixo
  repetia as colunas com o celular deitado → resolvida aqui; o ‹ voltava mês a mês em vez de ir ao Explorar →
  resolvida aqui (volta à última aba); a caneta deixava o balão do gráfico preso → resolvida aqui; o "?" anunciado
  como botão sem responder ao teclado → resolvida aqui (sem o papel de botão; o teclado segue pelo foco); o JSDoc do
  seletor do topo fora do lugar → resolvida aqui.
- Prints de cada tela em 390 px: no PR desta etapa (`comprovar-pr`) → resolvida aqui.
- Nos prints, as setas ↑ ↓ do cabeçalho do painel do favorecido ficavam abaixo de 44 px → resolvida aqui (e a
  jornada do painel confere os alvos dele).
