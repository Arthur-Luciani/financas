---
status: aceito
---

# ADR-0055: O modelo de leitura do favorecido e o "Juntar?" por consulta

## Status
Aceito (2026-12-16). Origem: [#574](https://github.com/Arthur-Luciani/financas/issues/574), etapa 1 do plano
[`lista-de-favorecidos.md`](../plan/lista-de-favorecidos.md). Aplica o [ADR-0052](0052-sensores-do-acesso-ao-banco.md),
item 6 (a tela lê só o que mostra), e estende a resolução gravada do [ADR-0017](0017-classificacao-no-livro.md) e do
[ADR-0012](0012-motor-de-regras.md), item 9. Item 3 acrescentado em 2026-12-16, na etapa 2 (a resposta do usuário à parada
dela). Item 2 detalhado em 2026-12-16, na etapa 3 (como os candidatos saem dos índices).

## Contexto
A lista de Favorecidos (`GET /api/payees`) é derivada: cada página monta todos os favorecidos em memória
(`ListPayeesUseCase.build`), agregando o histórico inteiro por contraparte (`TallyRepository.byCounterparty`), lendo o
cadastro inteiro e as fichas de todos os CNPJs, e compara cada nome com todos os outros para o "Juntar?" (O(n²)). Só
depois corta a página. Hoje a página custa dezenas de milissegundos no banco real; o problema é a forma do custo (o
histórico inteiro a cada página e o quadrado dos nomes), que o ADR-0052, item 6, não aceita numa tela. A medição da
issue (dados inventados) mostra o agregado crescendo em linha com o histórico e o "Juntar?" ao quadrado dos nomes; a
busca por ordem de chave dá os mesmos pares em milissegundos.

Para agrupar e procurar no SQL, o banco precisa da identidade de quem está do outro lado de cada transação, a mesma
que o classificador dá (`Classifier.identityOf`): o favorecido, ou, sem cadastro, a chave normalizada do nome que a
fonte informa (`CounterpartyNames.key`). A resolução gravada (`transaction_resolution`) já tem o favorecido de cada
transação; falta a chave do nome sem cadastro. Ela não sai do SQL do SQLite: a chave tira acento por decomposição
(NFD) em Java, o que o SQLite não faz.

## Decisão

### 1. A resolução gravada é o modelo de leitura do favorecido
A identidade e as contagens da lista saem da resolução gravada, refeita pelo caminho que já a refaz
(`Reclassifier.refreshResolutions`, ao fim de cada alteração e na subida, `ResolutionsOnStartup`). A resolução ganha a
coluna `counterparty_key` (migração V26, com índice): a chave do nome informado no primeiro fato, gravada em **toda**
transação com nome, cadastrada ou não. A identidade da transação é `payee:<payee_id>` com favorecido, senão
`key:<counterparty_key>` (`Resolution.identity()`, igual a `Classifier.identityOf`). A chave fica gravada também nas
cadastradas para que a procura por nomes cortados alcance os nomes delas, se precisar.

Nenhum gancho novo: a chave depende só do fato, que muda pela fonte (a sincronização passa por uma alteração), e o
favorecido muda pelo cadastro (cadastrar, juntar, separar, desfazer), que já refaz todas as resoluções. A coluna é
derivada como o resto da tabela: a de antes da V26 fica nula até a subida refazê-la, porque a resolução calculada passa
a diferir da gravada.

### 2. O "Juntar?" é calculado por consulta
Decisão do usuário em 2026-12-16, a mesma da [#558](https://github.com/Arthur-Luciani/financas/issues/558), etapa 7: as
sugestões de juntar saem de consultas por índice a cada página, sem pares guardados. Os candidatos de nome cortado saem
pelos começos de cada nome com 20 letras ou mais, procurados por igualdade: os nomes dos cadastrados pela chave primária
de `payee_identifier` (`kind`, `value`) e os nomes sem cadastro pelo índice parcial da resolução sem favorecido
(`idx_transaction_resolution_unregistered_key`, migração V27), que também dá as chaves sem cadastro saltando de uma para
a seguinte, sem passar pelas transações. Cada par sai dos dois lados (o curto acha o longo e vice-versa), então os nomes
que começam com este não precisam de intervalo. Os de mesmo CNPJ base saem pelo índice de expressão
`idx_payee_identifier_company_base` (`substr(value, 1, 8)` do documento completo, V27). O SQL só filtra candidatos: o
corte é decidido pelo domínio (`CounterpartyNames.truncationOf`, pela função `truncation_of` do item 3), e o CNPJ base
é o de `PayeeIdentifier.companyBase` (14 dígitos, sem máscara). Com os dois motivos, vale o CNPJ. A assinatura do
descarte ("São diferentes") é montada pela consulta (`MERGE:` e as duas identidades em ordem, só ASCII, então a ordem do
SQLite é a do Java), e o descarte sai por ela. Uma só consulta (`JdbcPayeeListRepository`) dá o filtro "Juntar?" e a
contagem do chip (dentro da consulta da página) e as sugestões dos itens da página; propriedades contra a comparação de
todos com todos e contra a assinatura de antes conferem.

### 3. O que só o Java calcula entra no SQL por função registrada na conexão
Decisão do usuário em 2026-12-16, na parada da etapa 2 da #574 (opção A). A lista ordena pelo nome mostrado e busca em
minúsculas, e o nome do favorecido cadastrado sem transação (o apelido, o nome da empresa escrito pelo `DisplayNames`
ou o primeiro identificador) não está na resolução. Em vez de guardar esse nome numa coluna (no cadastro, com gancho em
cada caminho que muda nome), o app registra em cada conexão do SQLite (`SqliteFunctions`, no `DataSource`) funções que
chamam o mesmo código do domínio: `company_name` (o nome da empresa como o favorecido o mostra, se cabe), `lower_root`
(o minúsculo do Java; o `lower()` do SQLite só converte ASCII, e "água" não acharia "Água"), `is_blank` (o
`String.isBlank`), `truncation_of` (o `CounterpartyNames.truncationOf` do "Juntar?", item 2) e a ordenação `JAVA` (a do
`String.compareTo`). Nada é guardado, e a ordem e a busca ficam as de
antes, o que uma propriedade contra a montagem em memória confere.

A chave da contraparte continua gravada (item 1): ela é a identidade, procurada por índice; uma função não serve de
índice.

## Alternativas consideradas
- **Calcular a chave no SQL.** Recusada: o SQLite não tira acento, e uma função registrada no driver valeria só para
  quem abre o banco pelo app; e a chave é procurada por índice, o que uma função não dá. Para o nome mostrado e a busca,
  que só ordenam e filtram, a função foi aceita (item 3).
- **Ordenar em Java os cadastrados sem transação** (o modo misto da parada da etapa 2): eles ficam sempre no fim da
  lista (0 transações), e seriam lidos em lotes só quando a página ou a busca chega neles. Recusada: afrouxa o "lê só a
  página" nessa cauda e deixa dois caminhos para a mesma ordem.
- **Guardar os pares do "Juntar?"** numa tabela, reconstruída na subida. Recusada: o dado guardado fica velho, e cada
  caminho que muda nome (cadastro, juntar, separar, apagar, CNPJ, sincronização) precisaria de gancho para atualizá-la.
  A busca por ordem de chave dá os mesmos pares em milissegundos, sem nada guardado.
- **Coluna derivada no cadastro** (no `payee`, por exemplo). Recusada pelo mesmo motivo: pediria gancho em cada caminho
  que muda nome. O que só o Java calcula e entra na ordem ou na busca vira coluna da resolução, gravada pelo mesmo
  caminho.

## Consequências
- A subida depois da V26 regrava uma vez todas as resoluções (a chave é nova). No banco real, perto de 460 transações
  por ano, isso é imperceptível.
- As etapas 2 e 3 da #574 leem a lista e o "Juntar?" por página, pela identidade gravada. O custo do "Juntar?" cresce com
  o número de nomes (uma busca por índice por começo de nome), não com o histórico nem com o quadrado dos nomes.
- O SQL da lista usa as funções do item 3: ele só roda numa conexão aberta pelo app (o `sqlite3` de linha de comando
  não as conhece). Banco aberto à mão para conferir a lista pede o app.
- A heurística "Favorecidos que parecem o mesmo" não muda; muda onde ela roda (`docs/heuristicas.md`).
