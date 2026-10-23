# Revisão e classificação previsível

Issue: [#262](https://github.com/Arthur-Luciani/financas/issues/262). Decisões:
[ADR-0033](../adr/0033-classificacao-previsivel.md). Desenho aprovado: canvas "Cofre — App", prancheta
**Revisar (#262)**, com a nota "Decidido (#262)" ao lado.

A revisão passa a escolher a categoria num passo só (palpite e busca), mostra o efeito do "Lembrar" antes
da escolha, lembra só a categoria, mostra o mês inteiro (a revisar e revisadas) e deixa mudar uma decisão
sem sair dela. No caminho, o "favorecido genérico" sai e mudar o cadastro deixa de reclassificar o que já
está classificado.

**Fora do escopo:** o celular; o componente de regras da sidebar (fica para depois); as heurísticas que
não são o genérico (#258); apontar favorecidos que talvez precisem de regra (#260).

## Como usar

Cada etapa é um PR e diz de qual issue é e como começar a sessão. As etapas com issue própria fecham a
issue delas (`Closes #N`) e citam a #262 (`Refs #262`); as etapas da #262 citam a #262, e a última a fecha.
Ao mergear, marque a etapa no checklist da #262 e preencha o Handoff aqui, no mesmo PR.

| # | Etapa | Issue | Depende de | Começar com |
|---|---|---|---|---|
| 1 | [Fora da rotina com Lembrar](#1-fora-da-rotina-com-lembrar) | [#261](https://github.com/Arthur-Luciani/financas/issues/261) | — | `/curta 261` |
| 2 | [A escolha num passo só](#2-a-escolha-num-passo-só) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | — | `/longa 262 2 docs/plan/revisao.md` |
| 3 | [Sem favorecido genérico](#3-sem-favorecido-genérico) | [#257](https://github.com/Arthur-Luciani/financas/issues/257) | — | `/longa 257 3 docs/plan/revisao.md` |
| 4 | [O nome é da transação e o Lembrar só lembra a categoria](#4-o-nome-é-da-transação-e-o-lembrar-só-lembra-a-categoria) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 1, 3 | `/longa 262 4 docs/plan/revisao.md` |
| 5 | [O cadastro não reclassifica o já classificado: o modelo](#5-o-cadastro-não-reclassifica-o-já-classificado-o-modelo) | [#259](https://github.com/Arthur-Luciani/financas/issues/259) | — | `/longa 259 5 docs/plan/revisao.md` |
| 6 | [O cadastro não reclassifica o já classificado: a prévia na sidebar](#6-o-cadastro-não-reclassifica-o-já-classificado-a-prévia-na-sidebar) | [#259](https://github.com/Arthur-Luciani/financas/issues/259) | 5 | `/longa 259 6 docs/plan/revisao.md` |
| 7 | ["Ao escolher": o efeito antes do clique](#7-ao-escolher-o-efeito-antes-do-clique) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 4 | `/longa 262 7 docs/plan/revisao.md` |
| 8 | [Marca de revisão e a lista do mês em dois blocos](#8-marca-de-revisão-e-a-lista-do-mês-em-dois-blocos) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 4 | `/longa 262 8 docs/plan/revisao.md` |
| 9 | [Mudar uma revisada na própria revisão](#9-mudar-uma-revisada-na-própria-revisão) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 5, 8 | `/longa 262 9 docs/plan/revisao.md` |
| 10 | [Palpite](#10-palpite) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 2 | `/longa 262 10 docs/plan/revisao.md` |

```mermaid
flowchart LR
    E1[1 · #261] --> E4
    E3[3 · #257] --> E4[4 · nome e Lembrar]
    E2[2 · escolha] --> E10[10 · palpite]
    E4 --> E7[7 · Ao escolher]
    E4 --> E8[8 · marca e lista]
    E5[5 · #259 modelo] --> E6[6 · #259 sidebar]
    E5 --> E9[9 · mudar revisada]
    E8 --> E9
```

As etapas 1, 2, 3 e 5 não dependem de nada e podem andar em qualquer ordem (a 1 serve à madrugada).

## 1. Fora da rotina com Lembrar

Issue [#261](https://github.com/Arthur-Luciani/financas/issues/261) (`bug`).

- **Escopo:** na revisão, Fora da rotina com "Lembrar para o favorecido" grava a categoria padrão e marca
  só esta transação como fora da rotina, no mesmo lote, em vez de dar erro. Back (`CorrectTransactionUseCase`,
  escopo de favorecido) e o aviso.
- **Fora:** o resto do Lembrar (etapa 4).
- **Pronto quando:** o da #261.

### Handoff

_A preencher no PR da etapa._

## 2. A escolha num passo só

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 2 da proposta. Só front.

- **Escopo:** na revisão, a grade de categorias, o 2º passo e os atalhos fixos `1`–`9` dão lugar a um campo
  de busca que acha categoria e subcategoria pelo caminho inteiro ("farm" → Saúde › Farmácia), com as
  recentes quando vazio, setas e `↵`, e "Criar …" quando não acha. Receitas e Suas contas entram na busca.
  A busca vira um componente que a sidebar pode reaproveitar (`transaction/category-picker`).
- **Fora:** o palpite (etapa 10); o Lembrar e o efeito (etapas 4 e 7).
- **Pronto quando:** escolher uma subcategoria é um gesto só (teste do front); criar categoria e
  subcategoria pela busca continua funcionando; a jornada da revisão em `tools/e2e/` atualizada, com axe sem
  violações; prints no PR.

### Handoff

_A preencher no PR da etapa._

## 3. Sem favorecido genérico

Issue [#257](https://github.com/Arthur-Luciani/financas/issues/257). ADR-0033, item 1.

- **Escopo:** o da #257: o conceito sai do domínio, da aplicação, das views, do front e das docs vivas.
- **Fora:** a heurística de pessoa e as outras (#258).
- **Pronto quando:** o da #257. No mesmo PR, o ADR-0002 e o ADR-0008 ganham "substituido-em-parte" pelo
  ADR-0033 (a parte do genérico), com a nota no Status e o índice atualizado.

### Handoff

_A preencher no PR da etapa._

## 4. O nome é da transação e o Lembrar só lembra a categoria

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), itens 3, 4 e 6 da proposta. ADR-0033,
item 2.

- **Escopo:** na revisão, o nome digitado é o título da transação com o Lembrar ligado ou não; o escopo de
  favorecido deixa de gravar o apelido e de apagar o título. O Lembrar vira "Só esta | Sempre para …",
  começa em "Sempre para" para qualquer favorecido, e "quando for R$ X" sai. O favorecido aparece embaixo do
  título. Fora da rotina e o nome dizem "só esta". "Definir uma regra…" (`R`) abre a sidebar. O padrão do
  Lembrar deixa de usar a heurística de pessoa (`ReviewUseCase.remembersByDefault`).
- **Fora:** a sidebar continua como está (o "Sempre para" dela segue gravando o apelido até a melhoria do
  componente de regras); o efeito antes do clique (etapa 7).
- **Pronto quando:** teste de fluxo: com o Lembrar ligado e um nome digitado, o apelido do favorecido não
  muda e o título da transação é o digitado; o aviso diz o que mudou. No mesmo PR, o ADR-0008 cita o
  ADR-0033 no item 5, e o vocabulário do Cofre — Fundamentos (Comportamentos › Revisar) é atualizado.

### Handoff

_A preencher no PR da etapa._

## 5. O cadastro não reclassifica o já classificado: o modelo

Issue [#259](https://github.com/Arthur-Luciani/financas/issues/259), 1ª etapa dela. ADR-0033, item 3.

- **Escopo:** a reaplicação no fechamento do lote passa a mexer só nas pendentes; as já classificadas
  (`RULE`, `AUTO`) ficam, inclusive quando a regra é desligada ou apagada. A correção ganha "aplicar
  também" para as já classificadas (como o `adopt` das manuais). A prévia (`RulePreview`, `PreviewReport`)
  separa pendentes de já classificadas. Migração nova: as datas de criação e mudança da regra e do
  favorecido.
- **Fora:** a tela (etapa 6).
- **Pronto quando:** os testes de fluxo e de propriedade da #259 (pendente muda, classificada não; editar e
  apagar a regra não mexem no que ela classificou; desfazer e idempotência com o enunciado novo). No mesmo
  PR, o ADR-0012 e o ADR-0017 ganham "substituido-em-parte" pelo ADR-0033 (a reaplicação).

### Handoff

_A preencher no PR da etapa._

## 6. O cadastro não reclassifica o já classificado: a prévia na sidebar

Issue [#259](https://github.com/Arthur-Luciani/financas/issues/259), 2ª etapa dela (a fecha).

- **Escopo:** a sidebar mostra, na prévia, as pendentes que mudam e, à parte, as já classificadas que
  mudariam, com "Aplicar também a estas N" e a escolha uma a uma. A tela de regras mostra desde quando a
  regra vale.
- **Fora:** o resto do componente de regras.
- **Pronto quando:** o da #259; prints no PR.

### Handoff

_A preencher no PR da etapa._

## 7. "Ao escolher": o efeito antes do clique

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 5 da proposta. ADR-0033, item 6.

- **Escopo:** o item da fila passa a trazer as pendentes iguais de todos os meses (quantas e em que meses),
  pelo mesmo critério que a decisão usa para levá-las junto. A revisão mostra "Ao escolher …" com esta, as
  pendentes, as próximas e "Nada já classificado muda", acompanhando o palpite ou a categoria sob o mouse;
  a lista marca "sai junto" e diz as de outros meses.
- **Fora:** as revisadas na lista (etapa 8).
- **Pronto quando:** teste de fluxo: o número de pendentes iguais do item bate com o `leftTheQueue` da
  decisão, com pendentes em outro mês. Contrato e `schema.d.ts` regenerados.

### Handoff

_A preencher no PR da etapa._

## 8. Marca de revisão e a lista do mês em dois blocos

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 8 da proposta. ADR-0033, item 4.

- **Escopo:** migração nova com a marca (o lote da revisão) na transação; a decisão da revisão grava a marca
  na escolhida e nas que saem junto. `GET /api/review?month=` devolve as pendentes e as revisadas do mês,
  cada revisada com a categoria e o como. A tela mostra "A revisar" e "Revisadas", na ordem da data; clicar
  leva à transação; escolher leva à próxima pendente depois da atual; "Pular" faz o mesmo sem decidir.
- **Fora:** mudar uma revisada (etapa 9): clicar numa revisada só a mostra.
- **Pronto quando:** teste de fluxo: a fila do mês traz as revisadas com o como certo (só esta, sempre
  para, saiu junto); desfazer tira a transação de "Revisadas". Contrato regenerado; prints no PR.

### Handoff

_A preencher no PR da etapa._

## 9. Mudar uma revisada na própria revisão

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 9 da proposta. ADR-0033, item 5.

- **Escopo:** um pedido de edição de uma decisão da revisão, com prévia: esta; as do mesmo lote de revisão,
  quando continua "Sempre para"; a categoria padrão (troca ou deixa de existir). Na tela, clicar numa
  revisada abre o mesmo cartão com a categoria atual, a busca, o Lembrar como estava e "Ao salvar"; "Salvar
  alteração" grava num lote novo; Esc volta às pendentes.
- **Fora:** mudar o nome do favorecido.
- **Pronto quando:** teste de fluxo: mudar uma revisada muda esta, as do mesmo lote (com "Sempre para") e a
  categoria padrão, e nenhuma outra já classificada; trocar para "Só esta" tira a categoria padrão e deixa
  as que saíram junto onde estão.

### Handoff

_A preencher no PR da etapa._

## 10. Palpite

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 2 da proposta (a parte do
palpite). Última etapa da #262 (`Closes #262`).

- **Escopo:** até 3 palpites para o item da fila, cada um com o motivo, só com dados que o Cofre já tem
  (as decisões anteriores do favorecido, favorecidos com nome parecido); nenhum quando não houver base. Na
  tela: o palpite em destaque (`↵`), duas alternativas (`1`, `2`) e a busca embaixo.
- **Fora:** guardar a categoria que o banco manda (seria trabalho em `sources`, em issue própria se valer).
- **Pronto quando:** teste de domínio do ranking (com e sem base); teste de fluxo do item com palpites;
  jornada em `tools/e2e/` e prints no PR. No mesmo PR, o ADR-0033 passa a aceito se todas as etapas
  estiverem feitas.

### Handoff

_A preencher no PR da etapa._
