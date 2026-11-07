---
status: aceito
---

# ADR-0048: Contas a receber para o racha

## Status
Aceito (2026-11-07). Origem: a ideia [#284](https://github.com/Arthur-Luciani/financas/issues/284), decidida na
sessão de preparar; implementação na [#483](https://github.com/Arthur-Luciani/financas/issues/483)
([plano](../plan/racha.md)). O perdão do saldo não pago ficou na ideia
[#484](https://github.com/Arthur-Luciani/financas/issues/484).

## Contexto
Quando o usuário paga uma conta dividida com amigos (pizza de R$ 90 em três), o Cofre registra o valor inteiro como
gasto, e os Pix de volta viram receita ou reembolso, às vezes no mês seguinte. O Mês fica errado no tempo e ninguém
vê quem ainda deve.

O livro já tem o que falta pela metade: a transação aceita várias contrapartidas (`Transaction.split`, com
`Allocation`), a natureza é derivada das contas (ADR-0014, item 5: contrapartida de ativo é transferência e fica fora
do gasto) e as regras por favorecido classificam o Pix que chega (ADR-0036). Faltam uma conta que represente "o que me
devem" e a tela para dividir.

## Decisão

### 1. Um tipo de conta novo: `RECEIVABLE`
`AccountType.RECEIVABLE` ("valor a receber"), classe **ativo**, **não acompanhada**: `isTracked()` é falso, então ela
não recebe lançamento de fato e fica fora de patrimônio, cobertura, âncoras e do "Você tem hoje". O saldo representa
um direito contra terceiros. Não é uma conta de sistema (as de sistema não têm filhas) nem uma transitória: a
transitória do Cofre continua sendo "A classificar". O tipo é gravado como `TEXT` sem `CHECK` (`V2__livro.sql`): não há
migração.

### 2. Uma conta por devedor
Uma mãe "A receber" (de topo, criada na primeira divisão) e uma filha por **devedor**. Devedor é uma pessoa ou um grupo
("Ana e Bruno", quando não se sabe qual dos dois vai pagar). O saldo do devedor é o saldo da conta, sem campo novo no
lançamento: o que ele deve sai do mesmo invariante "saldo = soma dos lançamentos".

### 3. Dividir é classificar com várias contrapartidas
O racha é um `split` `MANUAL` da saída: a parte do usuário numa categoria e uma parte por devedor na conta dele. Pizza
de 90 em três, o casal paga junto: `Corrente −90 / Comida +30 / A receber: Ana e Bruno +60`. Soma zero; o Mês conta
30 de gasto, e os 60 são transferência. A divisão é por partes, com o valor editável, e o centavo que sobra fica na
parte do usuário.

### 4. Conciliação pelo saldo
O Pix do devedor é `Corrente +X / A receber: <devedor> −X`, ativo com ativo: transferência, fora do Mês. Não se casa
o Pix com um racha específico: qualquer valor abate o saldo (parcial, dois rachas somados). Pagou a mais, o saldo fica
negativo e o Cofre mostra "você deve a …".

### 5. A regra do Pix vale sempre e nasce sozinha
"Favorecido X, entrada → A receber: <devedor>", uma regra comum por pessoa (ADR-0036), sem condição de saldo (uma
condição de saldo faria a classificação depender da ordem dos fatos). Ela nasce no racha para o favorecido cadastrado
que o usuário escolhe na linha do devedor; para quem ainda não é favorecido, nasce quando o usuário manda o primeiro
Pix da pessoa para a conta do devedor (o Cofre cadastra o favorecido pelo CPF ou pela conta do Pix, como o "Sempre para
Fulano" já faz). Um devedor-grupo tem uma regra por pessoa, todas para a mesma conta.

### 6. Onde aparece
Um bloco "A receber" no Início, com cada devedor de saldo diferente de zero e o total, **à parte** do "Você tem hoje":
o número que o usuário já conhece continua sendo o que o banco confirma.

## Consequências
- O Mês fica certo no tempo: o gasto é a parte do usuário, no mês do pagamento.
- O plano de contas ganha uma conta por devedor. O seletor de categoria já mostra "Suas contas" (ativo e passivo), onde
  as contas a receber aparecem para classificar o Pix à mão.
- Sem perdão: o saldo que nunca é pago fica em aberto até a #484 decidir como representá-lo, já que ele não tem
  lançamento de fato (ADR-0014).
- Fora: gerar o Pix (BR Code), casar Pix com racha, uma tela de contas.
