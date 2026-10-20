---
fase: M3
issue: 28
status: nao-iniciada
depende: [M1, N1]
---

# M3 — Celular: casca e telas do dia a dia

## Objetivo
Usar o Cofre no celular para o que se faz todo dia: ver quanto há (Conta), para onde foi no mês (Mês),
achar uma transação (Transações), corrigir uma classificação (sidebar de correção) e ver o que falta
("A fazer"). Abaixo de 760 px de largura; o desktop não muda. Decisão:
[ADR-0023](../../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md), item 5.

## O que quebra hoje (análise pelo código, R6/R7)

| Onde | Arquivo | Problema no celular |
|---|---|---|
| Casca | `app.html`, `app.css` | Abaixo de 760 px a barra lateral (`.sidebar`, 236 px) vira um bloco no topo: marca, 10 links, a lista inteira do "A fazer" (13 meses a revisar com os dados reais) e "Sincronizar agora" antes do conteúdo. É preciso rolar a navegação toda para chegar à tela. |
| Seletor de meses | `shared/month-switcher.ts` | Os 6 meses quebram em 2 ou 3 linhas (`flex-wrap`); ocupa meia tela no Mês e nas Transações. |
| Sidebar de correção | `transaction/transaction-drawer.css` | Já ocupa a largura toda (`max-width: 100%`), mas o corpo **não rola** (`.body { overflow: hidden }`, "tudo precisa caber na altura"): com o teclado virtual aberto (nome, anotação, busca de categoria), a parte de baixo e os botões somem. Altura em `100vh` implícito (`top: 0; bottom: 0`), sem margens seguras. |
| Seletor de categoria | `transaction/category-picker.*` | Lista suspensa posicionada dentro do corpo da sidebar, com atalhos `kbd` (1–9, 0, -, `/`); no celular os atalhos não existem e a lista fica espremida acima do teclado. |
| Voltar do Android | `TransactionDrawerStore` | A sidebar é estado do store, não da URL: no app instalado, o "voltar" sai da tela em vez de fechar a sidebar. |
| Gráfico de saldo | `account/balance-chart.ts` | O valor do dia só aparece com `mousemove`; no toque não há nada. |
| Dica "?" | `shared/ui/tip.ts` | Abre no hover e no foco; o balão tem 270 px fixos e posição absoluta: no canto direito sai da tela. |
| Atalhos | `kbd` em vários lugares | Aparecem no celular sem servir para nada. |
| Alvos de toque | linhas de Transações (`padding: 6px 12px`), itens da navegação (~36 px) | Abaixo dos ~44 px recomendados. |
| Campos | `.name-input`, `.note-input`, busca | `font-size` 13–14 px: o Safari do iPhone dá zoom ao focar (no Android não). |
| Aviso (toast) | `shared/toast.ts` | Fica no rodapé, onde vai entrar a barra de navegação. |
| Mês | `month-page.css` | Já tem ajustes em 760 px (cartões em uma coluna, colunas de barra mais estreitas, destaques em duas linhas); falta conferir com dados reais e o seletor de meses. |
| Transações | `transactions-page.css` | Já reduz as colunas em 760 px (`44px 1fr 84px`, sem a categoria); a busca e o filtro de categoria (`min-width: 220px`) quebram linha; o filtro por natureza precisa caber numa linha que rola. |
| Conta | `account-page.css` | Já tem ajustes (herói em uma coluna, livro com 2 colunas); falta o toque no gráfico e conferir as contas e a conferência com o banco. |

## Escopo
- **`shared/viewport.ts`**: sinal `isMobile` a partir de `matchMedia('(max-width: 760px)')`, o mesmo
  ponto de quebra do CSS, para onde o comportamento muda (casca, sidebar, seletor), não só o estilo.
- **Casca no celular** (`app.html`, `app.css`, `app.ts`):
  - barra do topo compacta: a fechadura, o título da tela, o olho de esconder valores;
  - barra de navegação embaixo, fixa, com margem segura: **Início · Mês · Transações · Mais**
    (pergunta em aberto 9, respondida pelo [ADR-0027](../../adr/0027-navegacao-historia-e-vocabulario.md)
    e pelo protótipo "Cofre — App"); o Mês com o número de pendências (`overview.todo()`); antes da N3 o
    Início é a Conta;
  - rota nova `/mais`: o "A fazer", as Visões que não estão nas abas (Recorrentes, Tendências), os
    Cadastros, o Sistema, "Sincronizar agora" e a última sincronização, na ordem da N1. Rota, e não
    folha solta, para o "voltar" do Android funcionar; no desktop ela redireciona para a página inicial
    (o conteúdo já está na barra lateral);
  - a barra lateral some abaixo de 760 px; a Revisão continua imersiva.
- **Seletor de meses**: resolvido na [#144](https://github.com/Arthur-Luciani/financas/issues/144): uma tira com setas, que no celular mostra 3 meses (o aberto no meio) e nunca quebra linha, e um calendário com a grade do ano.
- **Sidebar de correção** no celular:
  - tela cheia em `100dvh`, corpo que rola, ações fixas no pé com margem segura;
  - `interactive-widget=resizes-content` na `viewport` (o teclado encolhe a área, e o pé sobe junto);
  - o seletor de categoria abre como lista de tela cheia dentro da sidebar, com a busca no topo;
  - as abas (Transação, Como veio do banco, Histórico) numa linha que rola; o JSON de "Como veio do
    banco" rola dentro do bloco;
  - abrir a sidebar entra no histórico do navegador (parâmetro na URL, ex.: `?transacao=<id>`, ou um
    `history.pushState`; escolher na sessão), e o "voltar" a fecha.
- **Gráfico de saldo**: eventos de ponteiro (`pointerdown`/`pointermove`) no lugar do `mousemove`, para o
  toque mostrar o dia; a busca do ponto mais próximo vira função pura testada.
- **Dica "?"**: abre e fecha no toque; o balão cabe na tela (largura `min(270px, 100vw - 32px)`).
- **Global** (só abaixo de 760 px ou em `(hover: none)`): `kbd` escondido; alvos de toque de ~44 px nas
  linhas e na navegação; campos com 16 px; aviso (toast) acima da barra de navegação; margens seguras
  (`env(safe-area-inset-*)`) no topo e embaixo.
- **Mês, Transações e Conta**: conferir com dados reais em 360 e 412 px e acertar o que sobrar (filtros
  de Transações em coluna; filtro por natureza numa linha que rola).

**Testes**
- Vitest: `isMobile` com `matchMedia` falso (muda ao cruzar 760 px); itens da navegação de baixo e o
  número do "A fazer" na aba do Mês a partir do `todo`; `/mais` redireciona no desktop; a sidebar abre e
  fecha pela URL (ou pelo histórico) e o "voltar" a fecha; ponto mais próximo do gráfico; a dica abre e
  fecha no toque. Os specs da sidebar (`transaction-drawer.spec.ts`) continuam verdes.
- Conferência visual: Chrome headless (protocolo DevTools) em 360×800, 412×915 e 1280×800, antes e
  depois, nas rotas desta fase; as capturas ficam fora do repositório (dados reais).
- Celular de verdade: o roteiro do critério de pronto, no handoff.

## Fora do escopo
Revisar, Tendências, Recorrentes e as telas de Ajustes no celular (M4, só não podem ficar
inacessíveis: o "Mais" leva a elas como estão); gestos (deslizar para classificar); modo escuro;
desenho novo no Claude Design (pergunta em aberto 3).

## Checklist
- [ ] `shared/viewport.ts` + spec
- [ ] casca: barra do topo, navegação de baixo, `/mais`
- [x] seletor de meses em uma linha (#144)
- [ ] sidebar de correção: tela cheia, rolagem, teclado, seletor de categoria, "voltar" do Android
- [ ] gráfico de saldo no toque
- [ ] dica "?" no toque
- [ ] `kbd`, alvos de toque, campos de 16 px, aviso, margens seguras
- [ ] Mês, Transações e Conta conferidos em 360 e 412 px
- [ ] desktop igual (capturas em 1280 px)
- [ ] testes do front

## Critério de pronto
- No app instalado (Android), em Início (ou Conta), Mês, Transações, Mais e na sidebar: nada cortado e
  nenhuma rolagem horizontal da página.
- Fluxo completo só no toque: abrir o Mês, trocar de mês, tocar numa categoria, abrir uma transação,
  trocar a categoria pela busca, escrever uma anotação com o teclado aberto, salvar, "Desfazer" no
  aviso; o "voltar" do Android fecha a sidebar.
- O "A fazer" do Mais mostra o mesmo que a barra lateral do desktop e leva aos mesmos lugares; "Sincronizar
  agora" funciona do celular.
- O desktop em 1280 px igual ao de antes (capturas).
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
