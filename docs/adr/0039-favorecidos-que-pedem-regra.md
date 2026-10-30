---
status: substituido-em-parte
substituido-por: [40]
---

# ADR-0039: Favorecidos que pedem uma regra

## Status
Aceito (2026-10-28, no preparar da #291). Origem: a ideia #260 (decisões no comentário dela) e as perguntas
do preparar, decididas com o usuário. Estende as sugestões de regra do
[ADR-0012](0012-motor-de-regras.md), item 7, sobre o modelo de regras do [ADR-0036](0036-regras-por-especificidade.md)
e o diálogo de regra do [ADR-0038](0038-card-de-regra.md). É heurística ([ADR-0035](0035-heuristica-nova-so-com-adr.md)):
entra em [`heuristicas.md`](../heuristicas.md). O contrato das etapas está em
[`pede-regra.md`](../plan/pede-regra.md).

**Só com base (2026-10-30):** Substituído em parte pelo [ADR-0040](0040-sugestao-de-regra-so-com-base.md) nos itens 2, 3 e 4: a regra proposta nasce só de 3 ou mais escolhas à mão unânimes, sem a transação analisada (sem base, nem o cartão nem a etiqueta aparecem); a proposta sem categoria e o nome parecido saíram; dispensar um sinal deixa o próximo valer. Os sinais do item 1 continuam.

**A regra nasce no diálogo (2026-10-30, #376):** no item 4, a revisão mostra uma sugestão por vez com "Criar regra"
(R); o link sem sugestão passa a ser "Criar regra…" (R) e abre o diálogo a partir da transação, não com a proposta.
Plano: [`regra-no-dialogo.md`](../plan/regra-no-dialogo.md).

## Contexto
"Lembrar" grava só a categoria do favorecido. Os casos que precisam de condição (valor, descrição) pedem uma
regra, mas o Cofre não aponta quais favorecidos estão nesse caso: a pessoa tem que perceber sozinha. As sugestões
de hoje (correção repetida e nome parecido) só olham escolhas iguais; nenhuma olha escolhas que divergem.

## Decisão

### 1. Os sinais
Um favorecido (ou nome sem cadastro, pela identidade do `Classifier`) **pede regra** quando, nos **últimos 90 dias**
(do relógio, contando o dia de hoje e os 90 anteriores), tem **3 ou mais** transações classificadas à mão
(`ClassificationSource.MANUAL`) e vale um destes sinais, nesta ordem (o primeiro que valer é o motivo, um só):

1. **Categorias diferentes**: as classificadas à mão foram para 2 ou mais contas de contrapartida distintas.
2. **Mesmo valor repetido**: 3 ou mais classificadas à mão com o mesmo valor (absoluto), e alguma outra transação
   do favorecido na janela com valor diferente.
3. **Muitas trocas à mão**: o favorecido tem regra de categoria (a que dá a categoria dele no sentido da transação)
   e 3 ou mais classificadas à mão foram para outra conta.

Os limiares (3 e 90 dias) são constantes únicas. "Volta para a revisão todo mês" fica de fora.

### 2. Quem não aparece
- O favorecido "sou eu" (com regra para conta própria, `Classifier.hasRuleToOwnAccount`).
- O caso já coberto: todas as transações que o sinal contou já recebem, das regras de hoje, a conta que a pessoa
  escolheu à mão.
- O dispensado: "Não sugerir" grava a assinatura em `rule_suggestion_dismissed`, como as sugestões de hoje. A
  assinatura é do favorecido e do sinal (`NEEDS_RULE:<identidade>:<sinal>`), e vale para a revisão e para O que o
  Cofre aprendeu.

### 3. A regra proposta
A sugestão abre o diálogo de regra (ADR-0038) a partir de uma transação, e a regra tem de casar com ela. Para a
transação aberta:

- as transações classificadas do favorecido na janela (qualquer origem, com uma contrapartida só) se agrupam pela
  conta de contrapartida; cada grupo tem a faixa de valores (mínimo e máximo absolutos);
- se o valor da transação aberta cai na faixa de **um grupo só**, a regra é: QUANDO o favorecido desta transação,
  no sentido dela, e o valor entre o mínimo e o máximo do grupo (igual, se forem o mesmo) ENTÃO a conta do grupo,
  com o nome mais usado nele;
- se cai em nenhum ou em mais de um, a regra é: QUANDO o favorecido desta transação, no sentido dela, e o valor
  igual ao dela, com a categoria e o nome vazios, para a pessoa completar.

A descrição do banco não entra na proposta: achar um trecho comum seria mais adivinhação.

### 4. Onde aparece
- **Revisão**: no cartão de sugestão que já existe, que mostra uma sugestão por vez. As de hoje (correção repetida,
  depois nome parecido) vêm primeiro; "pede regra" aparece quando nenhuma vale. "Criar regra" (R) abre o diálogo
  com a proposta (mudado na #376: era "Criar regra" e "Definir uma regra… R"; sem sugestão, o link "Criar regra…"
  abre o diálogo a partir da transação).
- **O que o Cofre aprendeu**: a etiqueta curta "Regra sugerida" (tom de aviso, o motivo no `title`; era "Pede regra?", trocada a pedido do usuário porque a pergunta duvidava de uma sugestão que o Cofre já fazia) na linha do
  favorecido, sem quebrar a linha no celular; na linha aberta, o motivo inteiro ("3 à mão em 2 categorias
  diferentes nos últimos 90 dias"), com "Criar regra" e "Não sugerir". "Criar regra" abre o editor da página com a
  mesma proposta (sentido, faixa de valor, categoria e nome); sem transação aberta na tela, ela é calculada com a
  transação aberta mais recente do favorecido ou, sem aberta, a mais recente da janela (decidido com o usuário
  depois de ver a primeira versão, que abria o editor só com o favorecido).
- **Não** entra em "A fazer" nem na sidebar da transação.

## Alternativas consideradas
- **Só o favorecido e o valor da transação aberta, sem grupos**: mais simples, mas deixa à pessoa o que os dados já
  mostram (a faixa, a categoria e o nome que ela costuma usar).
- **Proposta com "descrição contém"**: pegaria mais casos, com mais heurística e mais erro; fica para quando o uso
  pedir.
- **"Pede regra" antes das sugestões de hoje**: as de hoje já trazem uma regra certa para aceitar; a nova é um
  convite a completar.

## Consequências
- Heurística nova no mapa (`heuristicas.md`), em `classification/domain/suggestion`, com as constantes no código.
- A lista de favorecidos (`/api/payees`) e as sugestões de regra (`/api/rules/suggestions`) ganham campos; o
  contrato e o `schema.d.ts` mudam.
- Os casos de uso que leem a janela recebem o `Clock` injetado.
