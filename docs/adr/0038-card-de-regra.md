---
status: aceito
---

# ADR-0038: Um card de regra só, em três contêineres, sobre um formato só de regra

## Status
Aceito (2026-10-27, no preparar da #295). Origem: a ideia #292 (os dois modelos de regra) e o "Em aberto" da
#295, decidido com o usuário. Complementa o [ADR-0027](0027-navegacao-historia-e-vocabulario.md) (onde a regra
abre em cada tela) e segue o [ADR-0036](0036-regras-por-especificidade.md) (um modelo só de regra). O contrato
das etapas está em [`card-de-regra.md`](../plan/card-de-regra.md).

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

### 2. Um componente, três contêineres
Um componente de regra (o `app-rule-editor`, sobre o `RuleForm`) edita o QUANDO e o ENTÃO, valida (`ruleOf`),
mostra **a** prévia, diz em uma frase o que a regra faz e desde quando vale, e mostra toda condição que a regra tem.
Não carrega transação nem sabe onde está. Dois modos:

- **autônomo**: grava pelo `/api/rules` e emite `saved` com o `batchId` do desfazer;
- **embutido**: não grava; devolve o rascunho válido (e o `adopt` e o "pôr acima" pedidos na prévia) para quem o
  hospeda gravar pela correção.

Onde ele aparece:

| Tela | Contêiner | Modo |
|---|---|---|
| Regras, O que o Cofre aprendeu | expande a linha da lista, como hoje | autônomo |
| Sidebar da transação (Mês, Transações, Recorrentes) | no "Lembrar: Sempre para", no lugar do bloco de hoje; o ENTÃO é o da sidebar | embutido |
| Revisão | **sidebar só de regra**, à direita, por cima da coluna "O mês" | embutido, com o ENTÃO no card; grava a correção da transação da vez com escopo de regra |

Uma apresentação só em todo lugar (a recomendação da #292) foi descartada: nas listas, expandir a linha mantém o
contexto; na revisão, a sidebar cobre a coluna secundária e deixa à vista a transação de onde a regra partiu.

### 3. Teclado na revisão
**R** abre a sidebar de regra com o foco na primeira condição. Aberta, os atalhos da fila ficam desligados (como hoje
com a sidebar). **Esc** fecha sem salvar; **Ctrl+Enter** salva (Enter puro fica para os campos). Ao fechar, o foco
volta ao "Definir uma regra…". Depois de salvar, a fila segue como depois de uma correção.

### 4. Celular
A sidebar (da transação e de regra) ocupa a tela inteira no celular, com Salvar e Cancelar fixos embaixo. Nas
listas, o card continua expandindo a linha.

## Alternativas consideradas
- **Sidebar em todo lugar**: Regras e Aprendeu também abririam a regra numa sidebar. Tira o contexto da lista.
- **Card dentro do card da revisão**: o editor (oito condições, o ENTÃO e a prévia) empurraria os palpites e
  quebraria o ritmo de teclado da fila.
- **Diálogo modal**: padrão novo no Cofre e esconde a transação de que a regra partiu.
- **Só front**: o card traduziria para o formato relativo da correção, com conta, sentido e favorecido presos à
  transação. Mantém os dois formatos na API, que é a causa dos dois modelos.

## Consequências
- `correction.ts` fica só com a decisão da transação; a parte de regra dele se funde ao `rule-form.ts`, com os
  testes de comportamento levados junto.
- A #291 (favorecidos que pedem regra) usa o mesmo componente.
- As etapas de tela andam no Piloto sem `### Desenho` e sem o `conferir-desenho` (que espera outra issue de tela),
  com prints e GIF no PR de cada etapa e a revisão do usuário só no PR final; os artifacts "Cofre — App" e "Cofre —
  Fundamentos" são atualizados no fim, a partir do que ficou.
