---
status: aceito
---

# ADR-0007: Recorrentes detectados sozinhos

## Status
Aceito (2026-09-29). Completa o item 7 do ADR-0003 ("mensalidade" é comportamento, não categoria).

**Depois do corte (v1.0.0, 2026-10-12):** Continua valendo sobre o Livro, com o dia da operação e a cobertura no lugar dos meses importados (ADR-0019). Item 3 emendado em 2026-10-16 (#39): o pagamento a mais no mês e o pago à mão sem dia certo.

## Contexto
O usuário quer saber o que se repete todo mês (mensalidade do futebol, assinaturas,
aula) e quanto do mês já está comprometido com isso, sem precisar marcar nada e sem que
esse gasto apareça duplicado no total do mês.

## Decisões
1. **Detecção automática, recalculada a cada consulta** (nada é gravado além dos
   "ignorados"), nos últimos 6 meses importados até o mês de referência.
2. **Candidatos:** saídas do dia a dia (gasto categorizado ou pendente), sem
   extraordinários, sem "não é gasto" e sem favorecido genérico (PIX Marketplace). Pix
   para pessoa entra: aluguel ou mensalidade paga a uma pessoa é recorrente.
3. **É recorrente** o favorecido que:
   - aparece em pelo menos 2 meses, e em pelo menos 60% dos meses desde que apareceu;
   - tem no máximo 2 lançamentos por mês (mercado e restaurante frequentes ficam de fora);
   - tem valor estável (cada mês a ±20% da mediana);
   - cai perto do mesmo dia do mês (±7 dias, pela data da compra quando existe).

   Revisto em 2026-10-16 (#39), com os dados reais: o valor estável passa a ser o total **ou um
   dos pagamentos** do mês a ±20% da mediana dos totais (o pagamento a mais para a mesma pessoa não
   desfaz a mensalidade de R$ 55), e o dia só vale para a cobrança: quando todas as ocorrências são
   pagas à mão (Pix, TED, boleto), o dia não conta (a aula de R$ 390 paga do dia 2 ao 29). Cartão,
   débito e o lançado sem meio seguem com os ±7 dias, que separam a conta fixa do hábito (o posto,
   o restaurante).
4. **Com só 2 meses, o resultado é "provável"**, e a tela diz isso. A certeza vem a
   partir do 3º mês.
5. **"Comprometido todo mês"** = soma dos valores típicos, e "em agosto, X% do dia a dia
   foram recorrentes". É uma visão à parte: não soma de novo no total do mês.
6. **"Não é recorrente"** tira o falso positivo da lista (tabela `recurring_ignored`), com
   opção de restaurar.

## Consequências
- Os limites (2 meses, 60%, 2 por mês, ±20%, ±7 dias) ficam em `RecurringDetector` e
  podem ser ajustados com dados reais de mais meses.
