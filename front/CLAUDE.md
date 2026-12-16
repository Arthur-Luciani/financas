# CLAUDE.md do front

Vale junto com o `CLAUDE.md` da raiz, para o que se escreve em `front/`. As fronteiras estão no
[ADR-0047](../docs/adr/0047-fronteiras-do-front.md) e valem como o ArchUnit no back.

## Antes de escrever, procure

Boa parte dos bugs do front veio da mesma coisa escrita em dois lugares: a correção pegava um e o outro ficava. Antes
de escrever uma interação ou um componente:

1. Procure em `src/app/shared/` (e em `ledger/`, o que é do livro) e abra o catálogo: `shared/ui/components-page.html`,
   rota `/componentes`. Todo componente de `shared/ui/` está nele (o `tools/verificar.mjs` cobra).
2. No plano, diga o que de `shared/` vai usar e o que vai criar nele.
3. Se duas telas precisam da mesma coisa, ela vai para `shared/` (ou `ledger/`) **no mesmo PR**, em vez de uma tela
   importar a outra ou copiar. Componente novo em `shared/ui/` ganha uma seção no catálogo.
4. Corrigindo um bug, procure a mesma regra nos outros caminhos (grep pela função, pela mensagem, pelo seletor) e dê o
   destino de cada um no PR (`→ resolvida aqui`, `→ #N`).

## O que já existe

| Preciso de | Use |
|---|---|
| diálogo com véu, Esc e foco | `Dialog` (`shared/ui/dialog.ts`) |
| lista suspensa junto de um campo, clique fora e Esc | `Popover` |
| painel lateral (detalhe ao lado da lista) | `SidePanel` (o componente) e `SidePanels` (`shared/side-panels.ts`): quem tem painel é um `PanelOwner` e abre e fecha por ele, que cuida de um painel por vez, da alteração não salva (`waiting`), da transição, do foco de volta e do fechar ao mudar de tela. O da transação, `TransactionDrawerStore` (`shared/transaction-drawer-store.ts`). A pergunta da alteração não salva no pé (Salvar e ir, Descartar, Continuar editando), `UnsavedChoice` (`shared/ui/unsaved-choice.ts`) |
| ↑ ↓ e Esc numa lista com painel, "2 de 5" | `panelKey`, `positionOf`, `neighbor`, `revealActive` e `afterEachStep` (`shared/list-panel.ts`); os botões, `PanelPosition` (no `SidePanel`, com `panelNav`) |
| setas numa lista (a árvore do Mês) | `arrowKey` (`shared/list-panel.ts`): a seta sem modificador |
| escolher categoria (busca, setas, criar na hora) | `CategoryPicker` (`shared/ui/category-picker.ts`; com `sheet`, a lista sempre à vista para um diálogo de tela cheia, a "Outra categoria…" do celular); a busca, `shared/category-search.ts`; o motivo de um palpite em uma frase, `guessReason` (`shared/guess.ts`) |
| outra lista suspensa com busca (escolher um item: setas, ↵, Esc, mouse) | `ComboList` e `comboKey` (`shared/combobox.ts`), a base do `CategoryPicker` e do `PayeePicker` (`shared/ui/payee-picker.ts`) |
| escolher favorecido cadastrado; o nome de um favorecido pelo id | `PayeePicker` (busca no servidor, #573); `PayeeOptionsStore` (`shared/payee-options.ts`): os mais usados, a busca e o cache de nomes por id |
| filtro de opções | `Segmented`, `Chips`, `SearchField` |
| o filtro que veio de um link, com o × que o tira ("Favorecido: …", "Pendentes no banco") | `FilterChip` (`shared/ui/filter-chip.ts`) |
| estado vazio, sem dados do banco, carregando | `EmptyState`, `NoBankData`, `Skeleton` |
| paginação | `Pagination` e `shared/pagination.ts` (a página na URL) |
| lista em colunas (as colunas mudam com a largura) | `.list` e `.list-row` (`styles/content.css`): a tela só diz `--list-cols`, `--list-cols-medium` (lista até 720px) e `--list-cols-narrow` (até 520px), e marca a célula que não cabe com `.hide-medium`/`.hide-narrow`; o cabeçalho, `ColumnHead` com `hide` na `Column` (ou `.list-cols` num cabeçalho próprio). Nunca `@media` de largura |
| nome com etiquetas ao lado numa célula de lista (anotação, fora da rotina) | `.name-tags` (`styles/content.css`): as etiquetas cedem antes do nome e, na lista estreita, descem para a linha de baixo |
| o resto que muda com a largura (formulário, topo) | `@container page (max-width: …)`: o `.page` é contêiner, e o limite é o que o conteúdo pede |
| cabeçalho da tela, cabeçalho de coluna, dica, etiqueta, valor | `PageHeader`, `ColumnHead`, `Tip`, `Tag`, `Money` |
| trocar de mês; a visão geral e o "A fazer" | `MonthSwitcher` (`shared/month-switcher.ts`); `OverviewStore` e `todo.ts` (`shared/`) |
| abrir o diálogo de regra; uma lista de regras | `RuleDialogStore` (`shared/rule-dialog-store.ts`; o componente `RuleDialog` fica na casca); `RuleList` (`shared/ui/rule-list.ts`) e o formulário de regra (`shared/rule-form.ts`) |
| esconder os valores | `PrivacyToggle` e `valuesHidden` (`shared/privacy.ts`) |
| saber se é o celular (abaixo de 760px) | `Viewport.phone` (`shared/viewport.ts`): o sinal único; ninguém mais lê o `matchMedia` da largura. Nos testes, `fakeViewport` (`shared/viewport.testing.ts`) |
| o que muda em toda tela no celular (alvos de 44px, campos de 16px, sem `<kbd>`, os chips numa linha que rola) | `styles/phone.css`, sob o `data-phone` que a casca põe no `<html>`; o CSS de uma tela pergunta por `:host-context([data-phone])`. O que a lista estreita esconde volta embaixo, em `.phone-line` desenhada só com `phone()` |
| o voltar do Android fechar o que abriu por cima | `BackCloses.push` (`shared/back-closes.ts`): devolve o `release`, para quando fecha pelo ×; o `app-dialog`, o painel da transação e o `app-side-panel` com `heading` (que no celular ocupa a tela, com o ‹ no lugar do ×) já usam. Só no celular |
| puxar uma folha do celular para baixo para fechar (a folha segue o dedo; um terço da altura ou um movimento rápido fecha; com alteração não salva, volta ao lugar) | `SheetDrag` (`[appSheetDrag]`, `shared/sheet-drag.ts`) na faixa de arraste (a alça e o topo, nunca o corpo que rola), com `sheetDragCanClose` e `(sheetDragClose)`; a regra, `closesOnRelease`. O painel da transação já usa |
| um cartão do Explorar (nome da tela, informação viva, esqueleto, link) | `ExploreCard` (`shared/ui/explore-card.ts`) |
| "Sincronizar agora" (a casca, o Sistema e o Explorar) | `SyncService` (`shared/sync.ts`) |
| a casca do celular | `TopBar` (o seletor de mês compacto, o olho e, fora das abas, o ‹) e `TabBar` (`shared/ui/`); as abas, `PHONE_TABS` (`shared/navigation.ts`, com as Visões e os Cadastros) |
| formatar dinheiro, data, período, CNPJ | `shared/format.ts` |
| texto do aviso de uma decisão (correção, revisão, regra) | `outcomeNotice` (`shared/learned.ts`), com o `outcome` que o back devolve: nunca com o que a tela pediu |
| mostrar um aviso | `UndoService.offer` (`shared/undo.ts`): com a alteração, oferece Desfazer; com `changeSetId` nulo, é o aviso simples. Quem precisa saber de um desfazer ouve `undone` |
| a condição de uma regra em prosa, `normalize`, o limite do título | `shared/rule-text.ts` |
| o nome do favorecido e o nome informado pelo banco | `payeeName`, `reportedName` (`shared/payee.ts`); nome próprio, `ledger/names.ts` |
| contas, categorias, natureza, meio | `AccountStore` (`ledger/account-store.ts`), `ledger/accounts.ts`, `ledger/transactions.ts` |
| a cor de uma categoria no mês (a faixa e as barras do Mês, o quadrado do Mês e da Revisar no celular) | `categoryColors` e `colorOf` (`shared/category-colors.ts`): a ordem do gasto do dia a dia dá o `--chart-N` |
| tamanho de letra, canto, cor | os tokens de `src/styles/tokens.css` (o verificador cobra); no celular, o `--surface`, o `--field` e o `--surface-sunk` viram o papel médio (`--paper-mid`, `--paper-mid-open`, #646) sozinhos |

Teclado: o Esc e o Ctrl+Enter de um formulário (o diálogo e o editor de regra) vêm do `editKey`, e as teclas do cartão da Revisar, do `cardKey` (`shared/keys.ts`); `Dialog`, `Popover` e as listas suspensas com busca (`comboKey`) já tratam as teclas deles; a lista com painel lateral usa o `panelKey`
(`shared/list-panel.ts`), que decide quando ↑, ↓ e Esc valem (fora de campo de texto, sem modificador, sem lista
suspensa nem diálogo aberto), e cada tela só dá a lista dela. Tecla nova vai para `shared/`, com a regra de quando
ignorar num lugar só.

## As regras e o que fazer quando reprovam

- O `npm run lint` roda o ESLint, o Stylelint e o dependency-cruiser. Tela não importa outra tela; `shared/` não importa tela;
  tecla (`'Escape'`, `'Enter'`, `'Arrow…'`) e `toast.show(` só em `shared/`; nenhum `@media` de largura nos CSS de
  `src/app/` (só a casca, `app.css`). A mensagem de cada regra diz o que usar.
- Ao editar um `.ts` ou `.html` de `src/` (ou um `.css` de `src/app/`), o hook `PostToolUse` (`tools/lint-ao-editar.mjs`)
  roda o ESLint (ou o Stylelint) no arquivo e devolve o erro na hora. Corrija ali mesmo.
- **Não suprima** para passar: nada de `eslint-disable`, supressão nova em `eslint-suppressions.json` ou entrada
  nova no baseline do dependency-cruiser. Corrija o código, como se faz com o ArchUnit. Os dois arquivos só encolhem
  (o ADR-0047, item 4, diz como regenerá-los quando uma violação velha some).
