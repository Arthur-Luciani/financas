---
fase: M1
issue: 27
status: nao-iniciada
depende: [I1, I2]
---

# M1 — PWA instalável

## Objetivo
Abrir o Cofre no celular por `https://<pc>.<tailnet>.ts.net:7320` e instalá-lo na tela inicial. O
Cofre já roda instalado (plano de instalação, I1 e I2): serviço na 7320, só em `127.0.0.1`, com o
filtro de `Host`, e o `tailscale serve` ligado pelo instalador. Esta fase é o PWA. As telas ainda são as
de hoje (o layout do celular é a M3). Decisões:
[ADR-0023](../../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md), itens 1 a 3, e
[ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md).

## Antes de começar
1. Ler o handoff da I1 e da I2 do plano de instalação e o `docs/operacao.md`.
2. **Verificar no PC** (só leitura): `tailscale status` (o PC e o celular no tailnet) e
   `tailscale serve status` (a 7320 → `http://127.0.0.1:7320`, ligada pelo instalador). Se não estiver,
   resolver pelo instalador (I2), não à mão.
3. **Verificar o `Host` que chega pelo `tailscale serve`**: abrir pelo celular e conferir no log que o
   filtro de `Host` da I1 aceita o que chega (e o `X-Forwarded-Host`, se vier). Se não aceitar, o ajuste
   é no filtro, com teste.
4. Ler, no repositório `stemma`, o handoff da F5 (pegadinhas do PWA) e a seção "App no celular" do
   `docs/operacao.md`.

## Escopo

**Back** (`boot`)
- O bind em `127.0.0.1` e o filtro de `Host` já vêm da I1 do plano de instalação.
- `Cache-Control: no-store` em `/api/**` (um filtro, junto do `SpaNoCacheFilter` ou nele).
- `SpaNoCacheFilter`: `no-cache` também em `ngsw-worker.js`, `ngsw.json`, `safety-worker.js` e
  `manifest.webmanifest` (hoje um arquivo com ponto não recebe nada).
- Conferir o tipo do `manifest.webmanifest` (`application/manifest+json`); se o Spring não souber,
  registrar o tipo.

**Front**
- `@angular/service-worker` (versão do Angular do projeto); `provideServiceWorker` no `app.config.ts`
  com `enabled: !isDevMode()` e `registerWhenStable:30000`.
- `front/ngsw-config.json`: `assetGroups` "casca" (`index.html`, `*.js`, `*.css`, `favicon.svg`,
  manifest; `prefetch`) e "arquivos" (ícones e fontes; `lazy`); **sem `dataGroups`**;
  `navigationUrls` com `!/api/**`. `serviceWorker` no `angular.json`. Confirmar que o build gera os
  arquivos em `back/target/classes/static`.
- `front/public/manifest.webmanifest`: `id` e `start_url` `/`, `scope` `/`, `name`/`short_name` "Cofre",
  `description`, `lang: pt-BR`, `display: standalone`, `background_color` = `--bg` (`#f6f2ea`),
  `theme_color` = `--bg-sidebar` ou `--bg` (escolher pela captura), ícones.
- Ícones: `pwa-192x192.png`, `pwa-512x512.png` (any), `maskable-icon-512x512.png` (fundo cheio, a
  fechadura dentro da zona segura), `apple-touch-icon-180x180.png`, `favicon-32x32.png`. Gerados por
  `front/scripts/gen-icons.mjs` (porte do script do Stemma, com `sharp` chamado por `npx`, fora das
  dependências do build) a partir do `public/favicon.svg` e de um `front/icons/icon-maskable.svg` novo.
  Os PNGs são commitados.
- `index.html`: `<link rel="manifest">`, `theme-color`, `viewport` com `viewport-fit=cover`,
  `apple-touch-icon`, `mobile-web-app-capable`, `apple-mobile-web-app-*` (título "Cofre").
- **Fontes no próprio app**: Hanken Grotesk (400–700) e Libre Caslon Text (400, 700) em `woff2` em
  `front/public/fonts`, com `@font-face` em `styles/` e a licença OFL junto; sai o Google Fonts do
  `index.html`. (Pergunta em aberto 8.)
- **Aviso de versão nova**: `shared/update-prompt.ts` ouve o `SwUpdate.versionUpdates` e, no
  `VERSION_READY`, mostra "Nova versão disponível" com "Recarregar" (`document.location.reload()`
  depois do `activateUpdate`). O `ToastStore` ganha um aviso persistente, que não some sozinho nem é
  trocado por outro aviso; ou o aviso de versão é um componente à parte. Checagem de hora em hora
  (`checkForUpdate`) e ao voltar para o app (`visibilitychange`). `VERSION_INSTALLATION_FAILED` e
  `unrecoverable` → recarregar com aviso.
- **Sem conexão**: o `apiMessage` distingue "o Cofre não respondeu" (status 0, ou 502/503/504 do
  `tailscale serve` com o jar parado) e diz o que conferir ("Confira se o PC está ligado e o Tailscale
  do celular conectado."). A casca mostra um estado "sem conexão" com "Tentar de novo" quando a
  primeira carga (`OverviewStore`, `AccountStore`) falha assim, em vez de telas vazias.
- **Modo app** (pergunta em aberto 4): `shared/standalone.ts` (porte do `standaloneMode.ts` do Stemma)
  e o CSS em `styles/base.css` sob `[data-standalone]`; `touch-action: manipulation` em tudo.

**Operação**
- `docs/operacao.md` (já existe, da I2): seção "App no celular": endereço
  (`https://<pc>.<tailnet>.ts.net:7320`, também no QR da bandeja e da página `/celular`), instalar no
  Android (Chrome → ⋮ → Instalar app), o que fica no celular e o que não fica, e o que fazer com o
  celular perdido.

**Testes**
- Fluxo (`FlowTest`): `/api/health` com `Cache-Control: no-store`; `ngsw-worker.js`,
  `ngsw.json` e `manifest.webmanifest` com `no-cache` (arquivos de teste em `src/test/resources/static`,
  como o `index.html` do `SpaFlowTest`); tipo do manifest.
- Vitest: aviso de versão nova com um `SwUpdate` falso (aparece no `VERSION_READY`, não some com outro
  aviso, "Recarregar" ativa e recarrega); `apiMessage` para status 0, 502 e 504; o estado "sem conexão"
  da casca; `isStandalone` e o modo app com `matchMedia` falso.
- Instalabilidade: Chrome ou Edge headless pelo protocolo DevTools com o jar servindo o build,
  `Page.getInstallabilityErrors` vazio e o service worker ativo (como no Stemma). Registrar no handoff.

## Fora do escopo
Layout do celular (M3, M4), bind, filtro de `Host`, `tailscale serve` e atualizar pelo app (plano de
instalação),
identidade do Tailscale, iPhone em aparelho.

## Checklist
- [ ] verificações do "Antes de começar" (`serve` na 7320, `Host` aceito pelo filtro da I1)
- [ ] `no-store` na API e `no-cache` nos arquivos do `ngsw` e no manifest + testes
- [ ] service worker, `ngsw-config.json` sem `dataGroups`
- [ ] manifest, ícones (script + PNGs), metas do `index.html`
- [ ] fontes no próprio app
- [ ] aviso de versão nova (persistente) + testes
- [ ] estado "sem conexão" + testes
- [ ] modo app quando instalado
- [ ] seção "App no celular" no `docs/operacao.md`
- [ ] instalabilidade conferida (headless) e instalação no celular

## Critério de pronto
- No celular (Android, Chrome), `https://<pc>.<tailnet>.ts.net:7320` abre o Cofre com os dados do PC;
  "Instalar app" põe o ícone da fechadura na tela inicial, e o app abre em tela cheia com a cor do
  papel.
- Com o Tailscale do celular desligado, o app instalado abre a casca e mostra "sem conexão"; religado,
  "Tentar de novo" carrega.
- Depois de uma versão nova instalada no PC, o app instalado mostra "Nova versão disponível ·
  Recarregar", e recarregar traz a versão nova.
- No Cache Storage do celular (DevTools remoto) ou do headless só há a casca; nenhuma resposta de
  `/api`.
- Outro aparelho da mesma Wi-Fi, fora do tailnet, não abre `http://<ip-do-pc>:7320` (conferência da
  proteção da I1).
- O desktop em `http://localhost:7320` continua igual (e também mostra o aviso de versão nova).
- `npm test`, `mvn clean install` e CI verdes.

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
