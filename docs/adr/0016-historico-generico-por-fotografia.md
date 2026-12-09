---
status: aceito
---

# ADR-0016: Histórico genérico por fotografia

## Status
Aceito (2026-10-09). Generaliza o ADR-0010 para o modelo do ADR-0014; implementado na R2. O
conflito do item 3 passou a descontar as revisões da fonte em 2026-10-16 (#34); a troca do saldo de
abertura do item 4 também entra nos lotes de decisão desde a mesma data (#35). Desde 2026-12-08 (#565), o
"relido do banco" do Contexto vale para o primeiro antes de cada agregado no lote: nas gravações seguintes do mesmo
agregado no mesmo lote, o repositório toma o último depois que o lote já tem, em vez de reler. E, pelo
[ADR-0053](0053-leituras-da-transacao-do-banco.md), "do banco" é o que o banco devolveu na transação: a leitura que a
transação já fez e que nenhuma gravação do tipo esqueceu não se repete.

## Contexto
O histórico do v0 (ADR-0010) guardava as decisões de uma transação em colunas
(`transaction_change`: categoria, origem, extraordinário, nome e anotação, antes e depois), os
favorecidos e as regras como fotografia JSON, e os fatos relidos do extrato numa terceira tabela
(`transaction_fact_change`, V13). Cada tipo novo pedia uma tabela e um caso no desfazer.

No Livro em partida dobrada (ADR-0014) uma decisão não cabe mais em colunas: classificar troca
lançamentos de contrapartida, dividir cria vários, juntar funde duas transações (uma deixa de
existir) e separar cria transações novas. Os fatos têm id estável e mudam de transação ao juntar e
separar. E o histórico é usado por vários contextos (Livro agora; Classificação na R3), mas não
pode depender de nenhum deles (ADR-0015, item 4).

## Decisões

### 1. Uma tabela de mudanças, com a fotografia do agregado inteiro
- `change_batch (id, at, cause, summary, undoes_batch_id)` e
  `aggregate_change (batch_id, aggregate_type, aggregate_id, before, after)`, com `before` e
  `after` em JSON. Nulo antes = criado; nulo depois = apagado. Gatilhos recusam `UPDATE` e
  `DELETE` nas duas (só de inclusão, como antes).
- O antes e o depois são o **agregado inteiro** (a transação com todos os lançamentos e ids; a
  conta com tudo), não um recorte de campos. Assim juntar, separar, criar e apagar são mudanças
  como qualquer outra, e desfazer é voltar à fotografia.

### 2. Cada contexto registra os seus tipos (`TrackedAggregate`)
- O histórico (`history`) define o port `TrackedAggregate<T>`: o nome do tipo, buscar o estado
  atual, restaurar um conjunto de estados e apagar ids **de uma vez**, e a fotografia ↔ JSON.
- O Livro registra `transaction` e `account` (`ledger.infra`); a Classificação registrará
  favorecido e regra. O histórico não conhece nenhum tipo: só nomes e objetos comparados por
  `equals`. A fotografia ida e volta tem de devolver um estado igual (teste
  `SnapshotRoundTripTest`).
- O registro continua como no v0: os casos de uso abrem um lote (`ChangeRecorder.within`) e os
  repositórios que eles recebem (`Recording*Repository`) anotam o antes e o depois, **relidos do
  banco** (o antes de um agregado que já mudou no lote vem do lote, #565; veja o Status). Mudar algo fora de um lote é erro. As regras de acúmulo (várias gravações = uma mudança,
  o que voltou ao que era sai, lote vazio não é gravado) são do domínio (`OpenBatch`).

### 3. Desfazer pelo estado, aplicando por tipo e de uma vez
- Conflito pelo estado, como no ADR-0010: cada agregado do lote tem de estar igual ao "depois".
  Senão, 409 com os lotes posteriores que tocaram os mesmos agregados.
- Fora os fatos (#34): a sincronização que só revisa um fato (o pendente efetivado, o valor
  corrigido) não bloqueia o desfazer das decisões anteriores. O agregado diz o que é fato
  (`TrackedAggregate.withFactsOf`; na transação, os lançamentos de fato, revisados como na
  `reviseFact`): o conflito compara o estado de agora com os fatos do "depois", e o desfazer
  aplica o "antes" sobre os fatos de agora. Desfazer e revisar comutam (propriedade no
  `UndoPropertyTest`). O lote da fonte que só revisou fatos não aparece entre os que bloqueiam.
- A ordem é do domínio (`ChangeBatch.undoSteps`): recria os apagados, volta os alterados, apaga os
  criados (na ordem inversa). Os passos seguidos do mesmo tipo vão juntos ao `restore`, porque
  juntar e separar movem fatos entre transações e o meio do caminho não fecha (uma transação sem
  o seu fato não é uma `Transaction` válida). Pelo mesmo motivo o repositório de transações grava
  em conjunto (`saveAll(gravar, apagar)`): primeiro os upserts, depois a limpeza.
- O `restore` passa pelas regras que ainda valem: o nome que volta não pode ter sido tomado por
  outra conta que fica (a criada na mesma alteração, que sai junto, não conta: o nome só é gravado depois
  de ela sair, #597); a conta criada só sai se não tem lançamentos, âncoras nem subcontas.

### 4. Fatos e decisões separados pela causa do lote
- Sem tabela à parte para fatos (a V13 do v0): com a fotografia completa, a diferença é **quem
  originou** o lote. `ChangeCause.undoable()`: as decisões (`TRANSACTION`, `ACCOUNTS`, `UNDO`; R3:
  revisão, regras, favorecidos) se desfazem; o que vem de uma fonte (`ANCHOR` agora; a
  sincronização na R4) fica no histórico, mas **não se desfaz**.
- A âncora de saldo é fato (o saldo que o banco informou) e não é um agregado do histórico. O lote
  dela registra a troca do saldo de abertura que ela causa (sem troca, não há lote); desfazê-lo
  deixaria a âncora sem a abertura que ela pede.
- Desde a #35 a abertura também é refeita ao fim de todo lote que mexe nos lançamentos de uma conta
  acompanhada (lançar à mão antes da âncora, classificar como transferência, juntar, desfazer), no
  mesmo lote e mudada no lugar (mesmo id e mesmos lançamentos). Desfazer o lote desfaz a troca; o
  fato da abertura é tratado como os da fonte (#34) e o recálculo ao fim do desfazer o acerta, então
  dois lotes que mexeram na abertura não se bloqueiam. O desfazer que recria uma abertura devolve a
  marca dela (`opening_balance_of`), reconhecida pela forma (`OpeningBalance.isOpening`), se a conta não
  tem outra: a marca é uma por conta, e a abertura apagada que volta depois de outra criada (#77) fica
  sem ela. O recálculo reconhece as aberturas pela marca e pela forma e fica com uma só, a marcada.

### 5. O Livro grava com JDBC direto, não com o Spring Data JDBC
- O Spring Data JDBC apaga e reinsere a coleção filha a cada gravação; o lançamento de fato
  precisa de id estável (a revisão da fonte o acha pelo id; o registro de origem se vincula a ele;
  o desfazer o recria com o mesmo id). O `JdbcTransactionRepository` grava cada lançamento pelo id,
  apaga só contrapartidas que saíram e recusa um fato que sumiria.
- `AUTOINCREMENT` em todas as tabelas: um id apagado nunca é reusado, então o desfazer pode
  recriar a linha com o id que ela tinha.

## Consequências
- Um tipo novo no histórico é uma classe (`TrackedAggregate`) no contexto dono, sem migração nem
  mudança no desfazer.
- A linha do tempo de uma transação mostra os lotes (com o resumo que o caso de uso escreveu), não
  um "de → para" por campo. Se a tela precisar do detalhe, ele sai da comparação das fotografias.
- A fotografia é maior que as colunas do v0 (a transação inteira por mudança): no volume de um
  usuário, irrelevante.
- O formato da fotografia é contrato com o banco: mudar um agregado exige manter a leitura das
  fotografias antigas (campos novos opcionais), como os snapshots do v0 já faziam.
- Lote de fonte não se desfaz; se um dia precisar (reprocessar com bug na fonte), é uma causa nova
  que seja desfazível, decidida na fase que a criar.

## Referências
- ADR-0010 (histórico de decisões), ADR-0014 (livro em partida dobrada), ADR-0015 (camadas e
  contextos).
- `docs/plan/reescrita/R2-livro-persistencia-historico.md` (handoff, com o contrato da API).
