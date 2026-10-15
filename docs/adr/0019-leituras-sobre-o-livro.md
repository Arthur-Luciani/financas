---
status: aceito
---

# ADR-0019: Leituras sobre o Livro: cobertura, médias e o que fica de fora

## Status
Aceito (2026-10-10). Implementado na R5. Detalha o ADR-0014 (item 11, os meses saem da cobertura) e
muda o ADR-0013 (onde a média e a variação são calculadas).

## Contexto
No v0, "os meses que existem" eram os extratos importados: mês sem extrato ficava fora das médias
das Tendências e da janela dos Recorrentes, e o "A fazer" listava os meses a importar. Com o Livro
(ADR-0014) não há extrato: o Pluggy traz 12 meses de uma vez e, a cada sincronização, grava uma
âncora de saldo da véspera (ADR-0018). O saldo de abertura é calculado pela primeira âncora (o
`pad`).

O `Coverage` da R2 cobria só os dias entre duas âncoras que batem. Com os dados reais isso cobriria
um dia (a primeira âncora do Pluggy), e os 12 meses ficariam "sem dados" até acumular âncoras. E o
primeiro mês do Pluggy é parcial (começa em 09/10/2025): contá-lo inteiro puxaria a média para baixo.

Faltava decidir também onde fazer as contas das Tendências, o que entra no patrimônio e como o
"A fazer" sabe que uma conta parou de receber dados, já que as leituras (`insights`) não podem
depender das Fontes (ADR-0015, item 4).

## Decisões

### 1. Cobertura: da abertura até a última âncora que bate
Escolha do usuário.
- Numa conta acompanhada, uma âncora que bate cobre o seu dia; duas seguidas que batem cobrem o
  intervalo; a que não bate interrompe (como na R2).
- **A primeira âncora que bate cobre também o que vem antes dela, desde o primeiro lançamento da
  conta**: a abertura foi calculada por ela, então esse trecho está conferido por construção.
  `Coverage.of(checks, start)` no Livro; o `coverage` de `GET /api/accounts/{id}/anchors` muda junto.
- Um dia está coberto se **alguma** conta acompanhada o cobre.
- **Folga de 3 dias** (escolha do usuário, com os dados reais): a âncora do Pluggy é a da véspera de um
  retrato que chega de madrugada, então fica uns dois dias atrás de hoje. O mês está coberto quando a
  cobertura chega a 3 dias atrás (a mesma folga do "sem dados desde" do item 5). Assim o mês corrente
  não aparece sempre parcial, e o recém-fechado não sai das médias enquanto a fonte alcança.
- Cada mês fica `COVERED` (todos os dias até 3 dias atrás), `PARTIAL` (parte) ou `NONE`. Os meses que
  existem vão do primeiro com dado até o corrente.

### 2. Mês parcial aparece, mas fica fora das médias
Escolha do usuário. O mês `PARTIAL` mostra os números, marcado; a média das Tendências usa só os meses
`COVERED` anteriores ao último (o `NONE` fica nulo, como o mês sem extrato do v0). Nos Recorrentes, o
mês parcial conta como mês da janela (os últimos 6 com dado).

### 3. Média e variação no back
O ADR-0013 deixava média, variação e relevância no front (`trends.ts`). Elas passam para o domínio
(`Comparison`, porte do `compare` do v0, com o item 2), calculadas para as duas visões (dia a dia e
com extraordinários). O mês de hoje, em andamento, nunca é "relevante" (meio mês contra meses
inteiros), e sem `to` a janela termina no último mês fechado. A troca de visão continua sem chamar o
back, o critério "mês sem cobertura fora das médias" fica testado no fluxo via HTTP, e o Mês
(destaques, na R6) e as Tendências usam a mesma conta. Os rótulos ("↑ 40%", "nova", "média de 5
meses") continuam no front.

### 4. Patrimônio só das contas acompanhadas
Escolha do usuário. Patrimônio = ativos − passivos das contas acompanhadas. "Contas próprias não
acompanhadas" fica de fora: o saldo dela só acumula o que foi mandado para "sou eu", não é um saldo
conhecido.

### 5. Conta parada sai das âncoras, não das conexões
O `insights` lê só o Livro e a Classificação. "Contas sem dados desde uma data" é a conta acompanhada
(aberta) cuja última âncora tem mais de 3 dias (a folga do item 1), ou que tem lançamentos e nunca
foi conferida. A última âncora que não bate é uma divergência. O estado da conexão (erro de login,
atualizando) continua em `GET /api/connections`; a R6 mostra os dois juntos.

### 6. O que cada leitura conta
- **Mês** (porte do v0, pela classe das contas): despesa no gasto da categoria de topo (a entrada
  numa categoria de gasto, o reembolso, abate); receita nas entradas; a saída em "A classificar" em
  "Sem categoria" (sempre por último), a entrada ainda pendente fora até ser revisada; transferência,
  pagamento de dívida, ajuste e estorno fora. Pela data da operação; lançamento removido não conta;
  pendente de status conta e é marcado. "Sobrou" = entradas − gasto.
- **Conta**: saldo, curva e livro pela data de cada lançamento, no sinal da classe. A curva e o livro
  usam os efetivados; o saldo com pendentes vem à parte. A abertura é o saldo da véspera do primeiro
  lançamento, não uma entrada.
- **Recorrentes**: os candidatos são as transações que gastam (pela mesma regra do Mês), sem
  extraordinário e sem favorecido genérico salvo regra de nome, agrupadas pelo `groupKeyOf` da
  Classificação. O dia é o da data da operação.

### 7. "Não é recorrente" fora do histórico
Como as sugestões dispensadas da R3, é preferência da tela, não decisão sobre o Livro: tabela
`recurring_dismissed` (V6), sem lote. Dispensar e restaurar são idempotentes.

## Consequências
- O Mês, as Tendências e os Recorrentes mostram os 12 meses do Pluggy desde a primeira sincronização,
  com o primeiro mês marcado como parcial.
- Uma âncora que não bate tira os dias dela da cobertura: os meses afetados saem das médias até a
  diferença ser resolvida (o lançamento que faltava chegar recalcula a conferência).
- A cobertura é recalculada a cada leitura, lendo as transações de cada conta acompanhada. Com os
  dados reais é rápido (ver a medição no handoff da R5); se crescer, guardar as faixas.
- A R6 recebe média e variação prontas; o `trends.ts` do v0 vira só formatação.
