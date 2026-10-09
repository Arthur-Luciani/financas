# R2 — Livro: persistência, API e histórico

## Objetivo
O Livro gravado no SQLite, com casos de uso, API e o histórico de decisões (ADR-0010)
generalizado para o modelo novo. Ao fim, dá para criar contas e categorias, lançar transações à
mão, classificar, juntar, desfazer e consultar saldos pela API do app novo.

## Escopo

O domínio do Livro já existe (R1): leia o **Handoff da R1** antes de começar. O que ele fixa para
esta fase está marcado com *(R1)* abaixo.

**Persistência (`ledger.infra`)**
- Migrações em `db/cofre`: `account`, `ledger_transaction`, `entry`, `balance_assertion`.
  Restrições no banco onde forem simples (FKs); a soma zero é do domínio (verificada também por um
  teste que varre o banco depois dos fluxos).
- *(R1)* Nome único é regra do domínio (`ChartOfAccounts.ensureNameAvailable`: todas as contas, de
  todas as classes, inclusive arquivadas, sem caixa por `Locale.ROOT`); o caso de uso a chama. No
  banco, `COLLATE NOCASE` só compara ASCII ("Ação" × "AÇÃO" passaria): serve de rede, não de regra.
- Repositórios (Spring Data JDBC ou JDBC direto, o que for mais limpo para o agregado
  transação + lançamentos) e conversões portadas da R0.
- *(R1)* `entry` guarda só `account_id`; o `AccountRef` (classe, tipo, código de sistema) vem do
  join com `account`. Classe, tipo e código de sistema não mudam depois de criada a conta.
- *(R1)* **Ids estáveis dos lançamentos de fato**: gravar a transação atualiza os lançamentos pelo
  id, nunca apaga e reinsere os fatos (o `reviseFact` acha o fato pelo id e a R4 vincula o registro
  de origem a ele). Contrapartidas podem ser recriadas. O status da contrapartida é gravado e o
  construtor da `Transaction` confere.
- Contas de sistema criadas pela migração, com `system_code` único e a forma de `SystemAccount`
  (nome, tipo, classe). *(R1)* Os casos de uso as carregam pelo código e as passam às operações que
  pedem (`Transaction.pending`, `separate`, `reviseFact`, `OpeningBalance.forAnchor`).
- *(R1)* **Gravar qual transação é o saldo de abertura de cada conta** (coluna ou marca, à escolha):
  `OpeningBalance.forAnchor` recebe as transações **sem** a abertura atual e o resultado a
  substitui (vazio = apagar a atual). Não dá para deduzir pela conta "Saldo inicial": o usuário
  também pode classificar algo nela.

**Histórico (`history`)**
- Lote (`change_batch`), causa, resumo, antes/depois por agregado (fotografia JSON), só de
  inclusão (gatilhos que recusam `UPDATE`/`DELETE`), desfazer qualquer lote sem conflito (pelo
  estado), desfazer o desfazer = refazer. Mesmo comportamento do v0 (`ChangeRecorder`,
  `RecordingTransactionRepository`, `UndoBatchUseCase`, `ChangeHistoryImpl`), portado sem
  importar.
- Genérico por tipo de agregado (transação, conta, e na R3 favorecido e regra), para os contextos
  usarem sem o histórico depender deles.
- Fatos e decisões: revisão de fato (R4) também gera registro, separado das decisões, como a V13.
- Juntar e separar são decisões (desfazíveis). *(R1)* `join` absorve a outra transação (ela
  some) e `separate` cria transações novas (a primeira mantém o id): a fotografia cobre criação e
  exclusão de agregado, e desfazer a junção recria a absorvida com o mesmo id e os mesmos ids de
  lançamento.
- *(R1)* Não há "voltar a pendente" no domínio (vem na R3): desfazer classificar é pela fotografia.

**Casos de uso e API (`ledger.application`, `ledger.web`)**
- Contas: criar, renomear, encerrar, listar (por classe). Categorias = contas de despesa/receita:
  criar (com mãe), renomear, reordenar, arquivar/restaurar (comportamento do ADR-0003).
- Transações: lançar à mão (fato numa conta acompanhada + contrapartida), classificar, dividir,
  juntar, separar, nome, anotação, extraordinário; listar por período e por conta; obter uma.
  *(R1)* Lançar à mão = `Entry.fact` + `Transaction.pending` + `classify(…, MANUAL)` no mesmo lote;
  a API classifica sempre como `MANUAL` (o domínio recusa `RULE`/`AUTO` sobre `MANUAL`).
- Saldos: saldo de uma conta numa data; âncoras de uma conta (com `BalanceCheck` e `Coverage`).
  *(R1)* Tudo no sinal do livro; decidir no contrato se a API devolve também o sinal da classe
  (`AccountClass.toNormal`) ou se o front converte. Saldo calculado em SQL tem de bater com
  `Balance.of` (removido nunca conta, pendente só com pendentes, data inclusive): um teste compara.
- Histórico: lotes recentes, linha do tempo de uma transação, desfazer.
- Respostas de erro num formato só (código + mensagem em PT-BR). *(R1)* O domínio lança
  `IllegalArgumentException` para entrada inválida (→ 400) e `IllegalStateException` para estado
  que não permite (arquivada, manual, nada a classificar → 409), já com a mensagem em PT-BR.
- *(R1)* Subconta de conta bancária: o domínio aceita (ADR-0014, item 2, "vale para todas as
  classes"). Se a API restringir a categorias, registrar em ADR.

**Testes**
- Persistência: ida e volta de conta, transação (com lançamentos e contraparte informada) e âncora;
  gatilhos do histórico recusando alteração.
- **Fluxos via HTTP** (SQLite dedicado):
  - criar corrente + categorias → lançar gasto → aparece pendente → classificar → saldo certo;
  - dois lançamentos (corrente e outra conta) → juntar como transferência → separar → desfazer;
  - juntar → desfazer o lote → as duas transações voltam com os mesmos ids de lançamento;
  - âncora → saldo de abertura gravado → nova âncora → a abertura é substituída, não duplicada;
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
