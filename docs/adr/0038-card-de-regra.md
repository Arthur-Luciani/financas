---
status: substituido-em-parte
substituido-por: [46]
---

# ADR-0038: Um card de regra só, na lista ou num diálogo, sobre um formato só de regra

## Status

**Depois do ADR-0046:** o item 2 (a tabela de contêineres) foi substituído em parte; a lista de regras não abre mais o card embaixo da linha, e a página Regras e O que o Cofre aprendeu abrem o mesmo diálogo, também sem transação.

Aceito (2026-10-27, no preparar da #295). Origem: a ideia #292 (os dois modelos de regra) e o "Em aberto" da
#295, decidido com o usuário. Complementa o [ADR-0027](0027-navegacao-historia-e-vocabulario.md) (onde a regra
abre em cada tela) e segue o [ADR-0036](0036-regras-por-especificidade.md) (um modelo só de regra). O contrato
das etapas está em [`card-de-regra.md`](../plan/card-de-regra.md); o desenho, no artifact
[Cofre — App](https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz), seção "Card de regra (#295)", escolhido pelo usuário
entre alternativas e revisto por uma crítica de design.

**A regra nasce no diálogo (2026-10-30, #376):** na revisão, "Definir uma regra… R" vira o link "Criar regra…" (R),
que só aparece sem sugestão, e o título do diálogo sem regra seguida passa a "Criar regra"; a semente sem sugestão
é o favorecido e o sentido da transação, sem valor e sem meio, também na sidebar
([ADR-0033](0033-classificacao-previsivel.md), item 2).

## Contexto
Criar e editar regra tem dois desenhos e dois modelos:

- o `app-rule-editor` (Regras e O que o Cofre aprendeu), sobre o `RuleForm` (`rule-form.ts`), que fala a regra
  **absoluta** de `/api/rules`: favorecido cadastrado (`payeeId`), conta (`accountId`), sentido (`direction`) e
  o ENTÃO próprio; grava sozinho;
- o bloco QUANDO … ENTÃO … da sidebar da transação, sobre o `Draft` (`correction.ts`), que fala a regra
  **relativa à transação** da correção (`/api/transactions/{id}/correction`): `byPayee` ("o favorecido desta"),
  `sameAccount` ("só nesta conta"), o sentido sempre o da transação e o ENTÃO igual à categoria e ao nome dela;
  grava junto com a decisão da transação, num lote só.

As duas validações divergem, e a sidebar esconde condições que a regra tem (conta, documento, sentido): quem edita
ali pode gravar uma regra diferente da que vê. Na revisão, "Criar regra" e "Definir uma regra… R" abrem a sidebar
da transação inteira (nome, anotação, categoria) quando a pessoa só queria a regra.

## Decisão

### 1. Um formato de regra na API
Os dois endpoints continuam (criar só a regra; corrigir a transação e criar a regra no mesmo lote), mas a correção
passa a receber **a mesma regra de `/api/rules`** (`RuleRequest`): saem `byPayee` e `sameAccount`.

- O ENTÃO da regra, na correção, continua vindo da própria correção (`accountId`, `title`, `extraordinary`): uma
  fonte só. Os campos de ação, `id` e `enabled` da regra na correção são recusados.
- "O favorecido desta transação, cadastrado se ainda não for" fica num campo da correção, fora da regra
  (`payeeOfTransaction`), porque sem cadastro não há `payeeId` para mandar.
- O sentido deixa de ser forçado ao da transação; a regra continua tendo de casar com a transação (a conferência
  de hoje).
- `adopt` e `aboveRuleId` ficam na correção. As sugestões de regra saem no formato novo, com o mesmo efeito.

### 2. Um componente, dois contêineres
Um componente de regra (o `app-rule-editor`, sobre o `RuleForm`) edita o QUANDO e o ENTÃO, valida (`ruleOf`),
mostra **a** prévia e diz no topo, em uma frase, o que a regra faz ("Quando favorecido é Pessoa A e valor R$ 55,00 →
Hobbies › Futebol.") e desde quando vale. Mostra só as condições em uso, cada uma com × para tirar, e acrescenta as
outras por um "+ Condição ▾"; uma regra com conta, documento ou sentido mostra essas condições. Não carrega transação
nem sabe onde está. Dois modos:

- **autônomo**: grava pelo `/api/rules` e emite `saved` com o `batchId` do desfazer;
- **embutido**: não grava; devolve o rascunho válido (e o `adopt` e o "pôr acima" pedidos na prévia) para quem o
  hospeda gravar pela correção.

Onde ele aparece:

| Tela | Contêiner | Modo |
|---|---|---|
| Regras, O que o Cofre aprendeu | expande a linha da lista, como hoje | autônomo |
| Revisão ("Criar regra", "Definir uma regra… R") | **diálogo de regra** | embutido; grava a correção da transação da vez com escopo de regra |
| Sidebar da transação ("Editar a regra…", "Criar regra…") | **diálogo de regra**, por cima da sidebar | embutido, idem |

O diálogo mostra de onde a regra parte: a transação (data, meio, favorecido, valor) e o que veio do banco (descrição e
conta), porque a condição de descrição depende desse texto e o véu esconde a tela de trás.

### 3. A sidebar da transação decide só a transação
Saem da sidebar o "Lembrar: Só esta | Sempre para" e o bloco QUANDO … ENTÃO …: categoria, nome e anotação valem só
para esta transação. Fica uma linha "Regra" com a regra que ela segue e "Editar a regra…" ou "Criar regra…", que abre o
diálogo. A regra nasce da sugestão, do "Sempre para" da revisão, da tela de Regras e do diálogo; na sidebar, ela
inflava a tela. O diálogo abre por cima da sidebar, que a #327 torna um painel não modal (sem véu, a lista clicável,
↑/↓ trocam de transação): um modal sobre um painel, não dois modais empilhados.

O princípio dos contêineres sobrepostos: **painel** para olhar e corrigir itens de uma lista; **diálogo** para tarefa
curta e focada que cria ou edita algo derivado; **página** para destino próprio.

### 4. Teclado
**R** abre o diálogo com o foco na primeira condição (na revisão e na sidebar, fora de campo de texto). Aberto, o
foco fica nele e os atalhos da tela de trás ficam desligados. **Esc** fecha sem salvar; **Ctrl+Enter** (⌘+Enter no Mac)
salva; Enter puro fica para os campos. Ao fechar, o foco volta ao botão que o abriu. Depois de salvar, a revisão
segue como depois de uma correção, e a sidebar recarrega a transação.

### 5. Celular
O diálogo ocupa a tela inteira, com Salvar e Cancelar fixos embaixo, os controles do card com alvo de 44px e o ‹
voltando para a origem. Nas listas, o card continua expandindo a linha.

## Alternativas consideradas
- **Sidebar só de regra na revisão**: deixava a transação da vez à vista, mas criava um segundo painel lateral com
  papel parecido com o da sidebar da transação. O usuário preferiu o diálogo.
- **Card dentro do card da revisão**: o editor empurraria os palpites e quebraria o ritmo de teclado da fila.
- **Card embutido no "Sempre para" da sidebar da transação**: inflava a sidebar com uma tarefa que tem caminhos
  melhores (sugestão, revisão, Regras).
- **O diálogo trocando de lugar com a sidebar**: evitava empilhar, mas fazia o contexto ir e voltar; com a sidebar
  como painel não modal (#327), abrir por cima resolve.
- **As oito condições sempre à vista**: o editor de Regras de hoje; longo no diálogo e no celular.
- **Só front**: o card traduziria para o formato relativo da correção, com conta, sentido e favorecido presos à
  transação. Mantém os dois formatos na API, que é a causa dos dois modelos.

## Consequências
- `correction.ts` fica só com a decisão da transação; a parte de regra dele se funde ao `rule-form.ts`, com os
  testes de comportamento levados junto.
- A #291 (favorecidos que pedem regra) usa o mesmo componente e o diálogo.
- As etapas de tela andam no Piloto sem `### Desenho` (o `conferir-desenho` ainda não existe): o "Decidido" de cada
  uma descreve o desenho e cita os artboards, os PRs levam prints e GIF, e o usuário compara com o canvas no PR final.
  O Cofre — App já foi atualizado no preparar; o Cofre — Fundamentos ganha os dois componentes na última etapa.
