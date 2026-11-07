---
status: aceito
---

# ADR-0047: Fronteiras do front verificadas como o ArchUnit no back

## Status
Aceito (2026-11-07). Origem: [#475](https://github.com/Arthur-Luciani/financas/issues/475): a etapa 1 pôs as regras e
desfez o ciclo `transaction ↔ rule` (itens 1 a 5); a etapa 2, o que guia quem escreve (item 6).

## Contexto
Uma parte grande dos bugs do front vem de a mesma coisa estar escrita em mais de um lugar e as cópias se
descompassarem. A análise dos 45 bugs achou oito pares em que a correção resolveu um caminho e o mesmo defeito ficou
em outro (#33 → #63, #100 → #111, #231 → #240 → #328, #232 → #238, #407 → #424, #346 → #451, #261 → #264,
#343 → #472). Os focos: oito arquivos tratam teclas, cada um com a sua regra de quando ignorar; três montadores de
aviso; e peças genéricas que nasceram dentro de uma tela (`normalize`, o seletor de categoria, o nome do favorecido),
que a tela seguinte não acha e reescreve. `transaction/` e `rule/` importavam um do outro.

No back o ArchUnit impede isso. No front não havia nada.

## Decisão

### 1. As camadas de `front/src/app/`

| Pasta | O que é | Importa |
|---|---|---|
| `api/` | o contrato com o back (tipos gerados, clientes HTTP) | só `api/` |
| `ledger/` | o livro no front: contas, transações, nomes, o `AccountStore` | `api/`, `shared/`, ela mesma |
| `shared/` | o que mais de uma tela usa: `ui/` (componentes do catálogo `/componentes`), formatos, avisos, o texto das regras | `shared/`, `api/`, `ledger/` |
| telas: toda outra pasta (`account`, `review`, `rule`, `transaction`…) | uma tela ou seção e o que é só dela | ela mesma, `shared/`, `api/`, `ledger/` |
| a raiz (`app.ts`, rotas, `navigation.ts`) | monta tudo | qualquer uma |

Nenhum módulo importa em ciclo. Uma peça que duas telas precisam vai para `shared/` (ou `ledger/`, se é do livro) no
mesmo PR em que a segunda tela passa a precisar dela, em vez de uma tela importar a outra ou copiar.

### 2. O dependency-cruiser verifica as camadas
`front/.dependency-cruiser.cjs` tem uma regra por linha da tabela (`api-so-importa-api`, `ledger-nao-importa-tela`,
`shared-nao-importa-tela`, `tela-nao-importa-outra-tela`) e `sem-ciclo`; cada mensagem diz o que fazer e aponta este
ADR. Roda no `npm run lint` (portanto no `mvn install` e no CI), também sobre os testes.

### 3. O ESLint reprova teclado e aviso fora de `shared/`
`no-restricted-syntax` em `front/eslint.config.js`, fora de `shared/` e dos `*.spec.ts`:

- comparar a tecla (`=== 'Escape'`, `'Enter'`, `'Arrow…'`, ou num `case`): a regra de quando ignorar a tecla
  (campo de texto, modificadores, lista aberta) fica num lugar só;
- `toast.show(`: o texto do aviso sai de `shared/` e o aviso, com ou sem Desfazer, do `UndoService`
  (`shared/undo.ts`). Desde a [#476](https://github.com/Arthur-Luciani/financas/issues/476) (etapa 3), o aviso de uma
  decisão (correção, revisão, regra) é escrito por um montador só, `outcomeNotice` (`shared/learned.ts`), com o que o
  back diz que gravou (o `outcome` da resposta: a categoria de antes e a de agora, o nome, o fora da rotina, o
  favorecido, a regra e quantas transações o lote mudou junto), e não com o que a tela pediu.

### 4. O que existe fica congelado e só encolhe
As violações de hoje ficam no baseline do dependency-cruiser (`front/.dependency-cruiser-known-violations.json`,
o lint roda com `--ignore-known`) e nas *bulk suppressions* do ESLint (`front/eslint-suppressions.json`). Só a
violação nova reprova. O ESLint reprova a supressão que sobrou (corrigiu, rode `npx eslint . --prune-suppressions`);
o dependency-cruiser não acusa entrada velha do baseline, então o teste do item 5 acusa, e quem corrige uma
importação o regenera
(`npx depcruise src --config .dependency-cruiser.cjs --output-type baseline --output-to .dependency-cruiser-known-violations.json`).
Nunca se acrescenta entrada nova (nem `eslint-disable`) para passar: corrige-se o código, como com o ArchUnit.
A consolidação do que já está duplicado é de outra issue, e é ela que esvazia os dois arquivos.

### 5. Um teste mostra a violação nova reprovando
`front/fronteiras/fronteiras.test.mjs` (no `npm run lint`) passa código novo pelo ESLint e um exemplo
(`front/fronteiras/exemplo/`) pelo dependency-cruiser e confere que cada regra reprova, com a mensagem que aponta
este ADR, e que o permitido passa. Também reprova a entrada do baseline que não acontece mais.

### 6. Quem escreve acha o que existe antes de a regra reprovar
As regras reprovam a cópia depois de escrita; o resto faz a sessão do Claude (ou quem for) acertar já na geração:

- [`front/CLAUDE.md`](../../front/CLAUDE.md), que o Claude Code carrega ao trabalhar em `front/`: procurar em
  `shared/` e no catálogo antes de escrever, a tabela do que existe e quando usar, extrair para `shared/` em vez de
  copiar, não suprimir regra.
- O catálogo (`shared/ui/components-page.html`, rota `/componentes`) mostra todo componente de `shared/ui/`: o
  `tools/verificar.mjs` reprova o que ficar de fora (regra `front/catalogo`).
- O hook `PostToolUse` do `.claude/settings.json` roda o ESLint no `.ts` ou `.html` de `front/src` recém-editado
  (`tools/lint-ao-editar.mjs`) e devolve o erro à sessão na hora, não só no push ou no CI. O dependency-cruiser fica
  no lint completo, porque olha o grafo inteiro.
- Os prompts (`/curta`, `/longa`, a skill `etapa`, `docs/plan/prompt-de-sessao.md`) e o `processo.md` (itens 3 e 7)
  pedem, no plano, o que de `shared/` será usado e criado e, num bug, a mesma regra nos outros caminhos; a revisão e
  o template do PR perguntam se o PR duplica algo de `shared/` ou de outra tela.

## Alternativas consideradas
- **Só regra escrita (no `CLAUDE.md`)**: não reprova nada; o ArchUnit existe no back justamente porque a regra
  escrita não bastou.
- **`no-restricted-imports` do ESLint para as camadas**: pede um bloco por pasta e não acha ciclo; o
  dependency-cruiser expressa "tela importa só ela mesma" numa regra e tem o baseline.
- **Lista fixa das pastas de tela**: a tela nova ficaria fora da regra; tela é toda pasta que não é `shared/`, `api/`
  nem `ledger/`.
- **Consertar tudo antes de ligar as regras**: misturaria a mudança de comportamento (consolidar teclado e avisos) com
  a de estrutura. Congelar e encolher deixa a regra valer já para o código novo.

## Consequências
- Para desfazer o ciclo `transaction ↔ rule`, mudaram de lugar, sem mudar comportamento: `normalize`,
  `MAX_TITLE_LENGTH` e a condição em prosa (`shared/rule-text.ts`), os avisos e frases do aprendido
  (`shared/learned.ts`), o nome do favorecido (`shared/payee.ts`), o seletor de categoria (`shared/ui/category-picker`
  e `shared/category-search.ts`) e o `AccountStore` (`ledger/account-store.ts`, para o seletor em `shared/` não
  importar tela). O `PayeeOption` foi para o `rule/payee-picker.ts`, que importava o `rule-editor` que o importa.
- O front ganha uma dependência de desenvolvimento (`dependency-cruiser`) e o `npm run lint` fica uns segundos mais
  lento.
- Regra de seletor (`no-restricted-syntax`) acha a forma, não a intenção (a tecla é comparada sem caixa, mas por outra
  forma, como uma tabela de teclas, passa).
  Ela pega o caso comum; a revisão pega o resto.
