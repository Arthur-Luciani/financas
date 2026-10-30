---
status: aceito
---

# ADR-0040: Sugestão de regra só com base nas escolhas à mão

## Status
Aceito (2026-10-30), decidido com o usuário na conversa da ideia [#372](https://github.com/Arthur-Luciani/financas/issues/372)
depois da verificação do motor; aplicado pela [#379](https://github.com/Arthur-Luciani/financas/issues/379). Substitui em
parte o [ADR-0012](0012-motor-de-regras.md), item 7 (correção repetida e nome parecido), e o
[ADR-0039](0039-favorecidos-que-pedem-regra.md), itens 2, 3 e 4 (a regra proposta e a ordem). É heurística
([ADR-0035](0035-heuristica-nova-so-com-adr.md)): o mapa está em [`heuristicas.md`](../heuristicas.md).

## Contexto
A verificação do motor (os testes de `RuleSuggestions` e `RuleHints` e a demonstração) mostrou que a sugestão de regra
adivinhava mais do que os dados mostravam:

- O "pede regra" propunha uma faixa a partir de **um grupo de 1** ("Cafeteria, R$ 18,50 → Doces" vinha de uma ida só) e,
  numa transação classificada à mão, de um grupo que era **a própria transação**. Os grupos incluíam as classificadas
  pela regra, que engoliam as faixas das escolhas à mão e deixavam a proposta sem categoria.
- A correção repetida contava 2 escolhas iguais e **calava as que discordavam** (2 em Lanches e 1 em Café viravam
  "sempre Lanches"), e escondia o "pede regra" do mesmo favorecido.
- Aceitar uma sugestão em forma de regra (pede regra, ou correção repetida de pessoa) passa pela correção `RULE`, que
  **edita a regra que a transação segue**: a regra padrão da padaria viraria "R$ 13,28 → Café", e as compras seguintes
  cairiam em "A classificar".
- O nome parecido propunha "nome começa com MERCADO" e o nome de outro favorecido **sem nenhuma escolha à mão**.
- Dispensar o primeiro sinal do "pede regra" escondia os outros.

## Decisão

### 1. A base
O Cofre só propõe uma regra que as escolhas à mão anteriores já provam: a regra precisa casar **pelo menos 3**
transações classificadas à mão (`MIN_BASE = 3`), **sem contar a transação analisada**, e **todas na mesma conta**. Uma
escolha à mão discordante que a regra casaria basta para não propor. Sem base, não há sugestão.

### 2. Correção repetida
Vale com 3 ou mais escolhas à mão anteriores da mesma contraparte na mesma conta e nenhuma em outra conta (se a
transação analisada foi classificada à mão, a escolha dela também tem de concordar). Para pessoa, só contam as do mesmo
valor (o futebol, sem o churrasco), como antes. Continua sem janela de tempo.

### 3. Pede regra
Os sinais (ADR-0039, item 1) não mudam. A regra proposta nasce só das escolhas à mão do favorecido na janela de 90 dias,
sem a transação analisada, agrupadas por conta: o valor da transação cai na faixa de **um grupo só**, o grupo tem **3 ou
mais** e **nenhuma escolha de outra conta** cai na faixa. Então: QUANDO o favorecido desta transação, no sentido dela, e
o valor entre o mínimo e o máximo do grupo ENTÃO a conta do grupo, com o nome mais usado nele. Senão, **nada**: nem o
cartão na revisão, nem a etiqueta "Regra sugerida" em O que o Cofre aprendeu (lá a proposta é calculada com a
transação aberta mais recente do favorecido, ou a mais recente da janela). A proposta "só o valor, sem categoria" sai.

### 4. Nunca reescrever uma regra
A sugestão em forma de regra não sai para uma transação que segue uma regra (`Classifier.followedRule`): aceitar
editaria essa regra em vez de criar outra. A correção repetida de estabelecimento (a categoria padrão do favorecido)
continua: é a mudança que ela promete.

### 5. Nome parecido sai
A sugestão "X parece Y: tudo cujo nome começa com …" deixa de existir (`Kind.SIMILAR`, `MIN_SIMILAR`). O palpite de
categoria da revisão por nome parecido (`CategoryGuesses`) não muda: ele só ordena categorias, não cria regra.

### 6. Dispensar
Dispensar um sinal do "pede regra" deixa o próximo sinal valer, como dispensar a correção repetida deixa o "pede regra"
aparecer.

## Alternativas consideradas
- **Base de 2** (o critério do protótipo da #372): aceita mais cedo; o usuário preferiu 3, mais rígido.
- **Mostrar o motivo sem regra pronta** quando não há base: o usuário preferiu não mostrar nada.
- **Nome parecido só com o nome inteiro mais um sufixo** (marca + cidade): o usuário preferiu tirar a sugestão.
- **Corrigir a correção `RULE` para nunca editar a regra seguida**: mudaria o "corrigir a regra" da sidebar, que é
  intencional; o problema era só a sugestão levar até lá.

## Consequências
- As sugestões aparecem menos e mais tarde, mas cada uma é sustentada por 3 escolhas que concordam.
- O enum `kind` de `/api/rules/suggestions` perde `SIMILAR` (contrato e `schema.d.ts` mudam); o formato do
  `SuggestionView` fica o mesmo.
- A demonstração passa a mostrar um "pede regra" com base: a cafeteria tem 3 cafés de R$ 8,50 a R$ 9,00 em Café e 2
  lanches em Lanches, e o café que ficou na fila recebe "R$ 8,50 a R$ 9,00 → Café". A padaria (2 em Lanches, 1 em Café)
  deixa de pedir regra.
