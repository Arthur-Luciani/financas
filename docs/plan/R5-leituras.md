# R5 — Leituras

## Objetivo
As telas de consulta do v0 sobre o Livro novo: Mês, Transações, Conta (agora com patrimônio),
Tendências, Recorrentes e o "A fazer", usando **cobertura** no lugar de meses importados
(ADR-0014, item 11).

## Escopo
Tudo em `dev.financas.insights`, lendo `ledger` e `classification`.

- **Mês**: gasto do dia a dia e com extraordinários por categoria (contas de despesa, total da
  mãe = soma das partes, ADR-0003), receitas por categoria, reembolso abatendo o gasto, "Sobrou",
  pendentes (de classificação e de status), transferências fora. Mês pela data da operação.
- **Transações**: lista do período com busca e filtros (categoria, natureza, extraordinário,
  pendente), lançamentos de cada transação, contraparte e meio.
- **Conta**: por conta acompanhada, saldo calculado (efetivado e com pendentes), última âncora e
  divergência, curva diária, livro mês a mês (saldo inicial, entradas, saídas, saldo final),
  destaques; **patrimônio** = ativos − passivos.
- **Tendências** (ADR-0013): janela de 6/12 meses, por categoria, médias e variação; mês sem
  cobertura nulo e fora das médias.
- **Recorrentes** (ADR-0007): `RecurringDetector` portado sobre transações de gasto; identidade do
  grupo (regra que dá nome, favorecido, chave); "não é recorrente".
- **A fazer / Visão geral**: a revisar por mês; contas sem dados desde uma data (conexão com erro
  ou desatualizada); divergências de saldo.
- API de cada leitura.
- *(R2)* O saldo filtra em SQL e soma em `BigDecimal` no Java (`sum()` do SQLite sobre `TEXT` passa
  por `REAL`): medir com as somas do Mês e da Conta, e decidir (somar em centavos inteiros no SQL,
  por exemplo) se pesar.

**Testes**
- Domínio em TDD para os cálculos puros (resumo do mês, detector de recorrentes, cobertura,
  curva). Os testes do v0 (`RecurringDetectorTest` e os de API de Mês, Tendências e Conta) são a
  referência de comportamento.
- Fluxos via HTTP com um Livro montado por fixture: o mesmo mês dá os mesmos números no Mês e nas
  Tendências; transferência e estorno fora do gasto; reembolso abatendo; mês sem cobertura fora
  das médias; patrimônio somando duas contas.

## Fora do escopo
Front (R6); orçamento; compromissos futuros; cartão.

## Checklist
- [ ] Mês
- [ ] Transações
- [ ] Conta + patrimônio + cobertura e divergências
- [ ] Tendências
- [ ] Recorrentes + ignorados
- [ ] A fazer
- [ ] API + testes

## Critério de pronto
Cada leitura com teste de fluxo; números consistentes entre Mês e Tendências; CI verde; contrato da
API documentado no handoff para a R6.

## Handoff
_(preencher ao terminar a fase; incluir o contrato da API)_
