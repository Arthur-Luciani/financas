# R2 — Livro: persistência, API e histórico

## Objetivo
O Livro gravado no SQLite, com casos de uso, API e o histórico de decisões (ADR-0010)
generalizado para o modelo novo. Ao fim, dá para criar contas e categorias, lançar transações à
mão, classificar, juntar, desfazer e consultar saldos pela API do app novo.

## Escopo

**Persistência (`ledger.infra`)**
- Migrações em `db/cofre`: `account`, `ledger_transaction`, `entry`, `balance_assertion`.
  Restrições no banco onde forem simples (FKs, unicidade de nome por caixa); a soma zero é do
  domínio (verificada também por um teste que varre o banco depois dos fluxos).
- Repositórios (Spring Data JDBC ou JDBC direto, o que for mais limpo para o agregado
  transação + lançamentos) e conversões portadas da R0.
- Contas de sistema criadas pela migração.

**Histórico (`history`)**
- Lote (`change_batch`), causa, resumo, antes/depois por agregado (fotografia JSON), só de
  inclusão (gatilhos que recusam `UPDATE`/`DELETE`), desfazer qualquer lote sem conflito (pelo
  estado), desfazer o desfazer = refazer. Mesmo comportamento do v0 (`ChangeRecorder`,
  `RecordingTransactionRepository`, `UndoBatchUseCase`, `ChangeHistoryImpl`), portado sem
  importar.
- Genérico por tipo de agregado (transação, conta, e na R3 favorecido e regra), para os contextos
  usarem sem o histórico depender deles.
- Fatos e decisões: revisão de fato (R4) também gera registro, separado das decisões, como a V13.
- Juntar e separar são decisões (desfazíveis).

**Casos de uso e API (`ledger.application`, `ledger.web`)**
- Contas: criar, renomear, encerrar, listar (por classe). Categorias = contas de despesa/receita:
  criar (com mãe), renomear, reordenar, arquivar/restaurar (comportamento do ADR-0003).
- Transações: lançar à mão (fato numa conta acompanhada + contrapartida), classificar, dividir,
  juntar, separar, nome, anotação, extraordinário; listar por período e por conta; obter uma.
- Saldos: saldo de uma conta numa data; âncoras de uma conta.
- Histórico: lotes recentes, linha do tempo de uma transação, desfazer.
- Respostas de erro num formato só (código + mensagem em PT-BR).

**Testes**
- Persistência: ida e volta de conta, transação (com lançamentos e contraparte informada) e âncora;
  gatilhos do histórico recusando alteração.
- **Fluxos via HTTP** (SQLite dedicado):
  - criar corrente + categorias → lançar gasto → aparece pendente → classificar → saldo certo;
  - dois lançamentos (corrente e outra conta) → juntar como transferência → separar → desfazer;
  - classificar → desfazer o lote → volta pendente; desfazer com conflito → 409 com os lotes;
  - arquivar categoria com transações → continuam visíveis, a categoria some das opções.
- jqwik no nível do caso de uso (opcional se ficar lento): sequência de comandos pela aplicação
  mantém soma zero e desfazer volta ao estado anterior.

## Fora do escopo
Favorecidos, regras, revisão e sugestões (R3); Pluggy (R4); Mês, Tendências e demais leituras
(R5); front (R6).

## Checklist
- [ ] migrações do Livro + contas de sistema
- [ ] repositórios + testes de persistência
- [ ] histórico genérico (lotes, fotografias, gatilhos, desfazer, conflito)
- [ ] casos de uso de contas, categorias, transações e saldos
- [ ] API + formato de erro
- [ ] testes de fluxo listados acima
- [ ] contrato da API documentado no handoff (para R3, R4 e R6)

## Critério de pronto
Os fluxos acima passam via HTTP com SQLite dedicado; nenhuma transação desequilibrada no banco
depois de todos os testes; o histórico desfaz classificar, juntar e separar; CI verde.

## Handoff
_(preencher ao terminar a fase; incluir o contrato da API)_
