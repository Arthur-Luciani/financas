# Lista de Favorecidos por página: a identidade no banco, a lista no SQL e o "Juntar?" por consulta

Issue: [#574](https://github.com/Arthur-Luciani/financas/issues/574). Decisões: [ADR-0052](../adr/0052-sensores-do-acesso-ao-banco.md)
(item 6) e o ADR novo da etapa 1 (o modelo de leitura do favorecido e o "Juntar?" por consulta). Processo:
[`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto).

Hoje cada página de `GET /api/payees` monta todos os favorecidos em memória (`ListPayeesUseCase.build`): agrega o
histórico inteiro por contraparte (`TallyRepository.byCounterparty`), lê o cadastro inteiro em lotes de 200 e as fichas
de todos os CNPJs, e compara cada nome com todos os outros para o "Juntar?" (O(n²)). Só depois corta a página. A etapa 7
da [#558](https://github.com/Arthur-Luciani/financas/issues/558) paginou a resposta e deixou esse cálculo como estava
(opção B), e o `ScaleFlowTest` aceita o `GET /api/payees` crescendo (`ROWS_MAY_GROW`) pela janela de 90 dias das dicas de
regra. A medição da issue (16/12, dados inventados) mostra o agregado crescendo em linha com o histórico e o "Juntar?" ao
quadrado dos nomes; a busca por ordem de chave dá os mesmos pares em milissegundos. Esta entrega faz a página ler só a
página. As etapas andam na branch `entrega/574-lista-de-favorecidos`.

**Decidido no discovery** (16/12, com o usuário): a área (`classification/payee` e `classification/resolution`, 3 issues
e nenhum bug em 30 dias pelo `tools/area-quente.mjs`; o contexto `classification`, 7 e 1) não foi tratada como quente, e o
mapa e a prova não foram feitos; o **"Juntar?" é calculado por consulta**, sem tabela de pares guardados (a mesma escolha
da #558, etapa 7); **nenhuma etapa tem `Revisar: sim`**, porque o que se vê não muda e as propriedades provam que o
resultado é o de hoje. A #512 (o que a regra dá vira decisão gravada) fica de fora: a coluna nova é da identidade
informada pela fonte e não depende dela.

**Fora do escopo:** mudar a heurística (o limite de 20 letras, novos motivos de juntar); a tela (o visual, o ↑/↓ entre
páginas e o painel seguem como a #558 deixou); a #512; os outros usos do `TallyRepository.byCounterparty`
(`EditPayeesUseCase`, `StandardizePayeeNamesUseCase`), que não são a rota da lista; `deploy/` e `installer/`.

**Em toda etapa:** `domain` continua Java puro; a regra de casamento (`CounterpartyNames.truncationOf`, o CNPJ base de
`PayeeIdentifier.companyBase`) fica no domínio, e o SQL só filtra candidatos, como o classificador sob demanda (#558,
etapa 1); mudança de schema é migração Flyway nova em `db/cofre`; os sensores do ADR-0052 seguem sem achado (nenhum
`SCAN` em tabela que cresce, nenhuma leitura completa, nenhum comando repetido); o PR cola o tempo de
`GET /api/payees` no `ScaleFlowTest` antes e depois.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [A identidade no banco](#1-a-identidade-no-banco-a-chave-do-nome-sem-cadastro-na-resolução-com-índice-e-o-adr) | não |
| 2 | [A lista no SQL](#2-a-lista-no-sql-agregado-ordem-busca-e-filtros-por-página) | não |
| 3 | [O "Juntar?" por consulta](#3-o-juntar-por-consulta-com-o-filtro-e-o-chip-closes) | não |

## 1. A identidade no banco: a chave do nome sem cadastro na resolução, com índice, e o ADR

**Revisar:** não — coluna derivada nova, refeita pelo caminho que já refaz a resolução; nada visível muda.

### Objetivo
Cada transação passa a ter no banco a identidade da contraparte que o classificador usa (`Classifier.identityOf`): o
favorecido (`payee_id`, que já existe) ou, sem cadastro, a chave normalizada do nome informado. É o que as etapas 2 e 3
agrupam e procuram por índice.

### Onde mexe
- Migração nova `back/src/main/resources/db/cofre/V26__chave_da_contraparte_na_resolucao.sql` (o número é o próximo
  livre): coluna `counterparty_key TEXT` em `transaction_resolution` e índice nela.
- `classification/domain/classifier/Resolution.java`: o componente novo (a chave; nula sem nome informado).
- `classification/domain/classifier/Classifier.java` (`resolve`, `:252`): preenche a chave com
  `CounterpartyNames.key` do nome da contraparte do primeiro fato, a mesma de `identityOf(ReportedCounterparty)` (`:334`).
- `classification/infra/resolution/JdbcResolutionRepository.java` (`save`, `:175`, e `map`): grava e lê a coluna.
- `ResolutionsOnStartup` não muda: a subida refaz as resoluções que mudaram (`Reclassifier.refreshResolutions`), e todas
  mudam uma vez, porque a chave é nova.
- ADR novo em `docs/adr/` (o número é o próximo livre, hoje 0055) e o índice `docs/adr/README.md`; `docs/dominio.md`
  (a resolução gravada) e a linha "Favorecidos que parecem o mesmo" de `docs/heuristicas.md` (onde a heurística passa a
  rodar, citando o ADR).

### Comportamentos
- Domínio (TDD): `Classifier.resolve` devolve a chave do nome informado, igual à de `identityOf` quando não há
  favorecido; com favorecido, a chave continua sendo a do nome informado (a identidade é o `payee_id`).
- Propriedade (jqwik): para transações e cadastros gerados, a identidade lida da resolução gravada
  (`payee:<payee_id>` ou `key:<counterparty_key>`) é igual a `Classifier.identityOf` de cada transação.
- Fluxos via HTTP: depois de cadastrar, juntar, separar, apagar um favorecido, mudar o CNPJ (consulta) e sincronizar,
  a resolução gravada de cada transação afetada tem a identidade certa (o caminho que já refaz a resolução cobre todos).
- Persistência: a coluna gravada e lida; a resolução de antes da migração ganha a chave na subida.

### Decidido
- **A chave fica gravada**, não calculada no SQL: `CounterpartyNames.key` tira acento por NFD em Java, e o SQLite não faz
  isso.
- A chave é gravada em toda transação com nome informado, cadastrada ou não; a identidade sem cadastro é
  `payee_id IS NULL` com a chave. Assim a etapa 3 acha os nomes cortados também nas transações dos cadastrados, se
  precisar.
- O ADR registra: o modelo de leitura do favorecido (a resolução gravada como fonte das contagens e da identidade), o
  "Juntar?" por consulta (decisão do usuário em 16/12, igual à da #558) e a opção descartada (guardar os pares, com tabela
  nova e reconstrução na subida), com o porquê (sem dado guardado, nada fica velho e não há gancho em cada caminho que
  muda nome).

### Parar se
- Algum caminho que muda a identidade de uma transação (cadastro, juntar, separar, apagar, CNPJ, sincronização) não
  passar hoje por `refreshResolutions` e precisar de gancho novo.
- A chave da resolução divergir de `identityOf` em algum caso que a propriedade achar e que não seja defeito desta
  etapa.

### Pronto quando
- `cd back && mvn -B clean install` verde, com a propriedade nova.
- O sensor do plano sem achado nas consultas que usam a coluna nova.
- O ADR novo no índice; `docs/dominio.md` e `docs/heuristicas.md` em dia; `node tools/verificar.mjs` verde.

### Handoff

- **Feito:** a `Resolution` ganhou o componente `counterpartyKey` (a chave do nome informado no primeiro fato,
  `CounterpartyNames.key`, gravada com favorecido ou sem; nula sem nome) e o método `identity()` (`payee:<id>`, senão
  `key:<chave>`, igual a `Classifier.identityOf`). O `Classifier.resolve` a preenche pelo mesmo `keyOf` que o
  `identityOf` usa. Migração `V26__chave_da_contraparte_na_resolucao.sql`: coluna `counterparty_key` e o índice
  `idx_transaction_resolution_counterparty_key`; o `JdbcResolutionRepository` grava e lê a coluna. ADR-0055 (o modelo
  de leitura do favorecido e o "Juntar?" por consulta, com as opções descartadas) no índice; `docs/dominio.md` (a
  resolução e a tabela) e a linha "Favorecidos que parecem o mesmo" de `docs/heuristicas.md` em dia.
- **Verificado:** `ClassifierTest` (3 testes novos, em TDD), a propriedade `ResolutionIdentityPropertyTest` (200
  tentativas: a identidade lida da resolução gravada, pelo repositório e pelas colunas, é a do `identityOf`, com nomes
  acentuados, cortados, vazios e só de pontuação, e cadastros por nome e por documento), o `CounterpartyIdentityFlowTest`
  (cadastrar, juntar, separar, apagar pelo desfazer, a consulta do CNPJ e a subida com a coluna nula) e o
  `SyncIdentityFlowTest` (a sincronização que traz e a que revisa o nome), os dois conferindo todas as transações pelo
  `StoredIdentities` (suporte de teste novo); o `ClassificationPersistenceTest` confere a ida e volta da coluna e que a
  procura por igualdade e por intervalo de chave vai pelo índice (`SEARCH … USING … INDEX`). `mvn -B clean install` e
  `node tools/verificar.mjs` verdes.
- **Decisões:** nenhum gancho novo: a chave depende só do fato, e todo caminho que muda fato ou cadastro já passa pelo
  `refreshResolutions` (o `ClassifyOnChangeSetClose` refaz as tocadas, ou todas quando o cadastro muda; a consulta do
  CNPJ pelo `refreshResolutionsOfCnpj`; a subida pelo `ResolutionsOnStartup`) → o "Parar se" do gancho não disparou.
  A chave vai como último componente do record (menos mudança nos testes que montam a resolução) → resolvida aqui.
- **Pegadinhas:** "apagar um favorecido" não tem rota própria: o favorecido some no juntar (o outro) e no desfazer do
  cadastro; o fluxo usa o desfazer. O `separate` devolve o mesmo favorecido sem o identificador: a transação do nome
  separado fica sem cadastro (identidade pela chave). O `HealthFlowTest` fixa a versão do esquema e a lista das
  migrações: migração nova pede a linha nele.
- **Para a etapa 2:** a identidade por transação é `payee_id` (índice da V22) ou `payee_id IS NULL` com
  `counterparty_key` (índice da V26). A rota `GET /api/payees` não mudou nesta etapa.
- **Pendências descobertas:** nenhuma.

## 2. A lista no SQL: agregado, ordem, busca e filtros por página

**Revisar:** não — os mesmos itens, ordem e contagens de hoje, provados por propriedade contra a montagem atual.

### Objetivo
`GET /api/payees` lê só a página: a contagem, o total e as datas por identidade saem de um agregado no SQL com
`LIMIT`/`OFFSET`, na ordem de hoje, com a busca e os filtros "Com regra" e "Sem regra" no SQL; o cadastro, as fichas da
empresa, as regras e as dicas de regra são lidos só para os itens da página.

### Onde mexe
- `classification/application/payee/ListPayeesUseCase.java` (`execute`, `:260`; `build`, `:333`): a página vem de uma
  consulta nova; o `build` de hoje sai do código de produção e fica no teste, como a referência da propriedade.
- Port novo (ou método novo em `ResolutionRepository`/`TallyRepository`) e a implementação JDBC em
  `classification/infra`: o agregado por identidade (`payee_id` ou `counterparty_key` da resolução, com os fatos para o
  total), o `UNION` com os cadastrados sem transação, a ordem, a busca, os filtros, o total e o `focus`.
- As dicas de regra (`RuleHints`, `RuleSuggestions.proposalFor`): a janela de 90 dias lida só para as identidades da
  página (pelo índice de `payee_id` e da chave), não a janela inteira.
- `classification/web/payee/PayeeController.java` (`GET`, `:127`): sem mudança de contrato.
- `back/src/test/java/dev/financas/boot/web/scale/ScaleFlowTest.java`: `GET /api/payees` sai do `ROWS_MAY_GROW` (`:87`)
  e o orçamento (`BUDGET`, `:78`) é o número que a rota executa depois da etapa.
- `docs/api.md` (a linha de `/api/payees`, se algo do que a rota garante mudar de palavra) e `docs/dominio.md`.

### Comportamentos
- Propriedade (jqwik): para históricos e cadastros gerados, cada página da consulta nova (todos os filtros, com e sem
  busca, com e sem `focus`) devolve os mesmos itens, na mesma ordem, com as mesmas contagens, totais, datas e o mesmo
  `total` que a montagem atual em Java (a de hoje, mantida no teste).
- Fluxos via HTTP: o `PayeePageFlowTest` segue verde sem mudança de expectativa.
- Escala: no `ScaleFlowTest`, `GET /api/payees` lê as mesmas linhas com pouco e com muito histórico e cabe no orçamento.
- O `FullReadSensorTest` segue exigindo que a rota não leia tabela inteira.

### Decidido
- O `focus` acha a página do favorecido pela posição dele na mesma ordem, numa consulta (`ROW_NUMBER()` só do id
  pedido), como a #558 fez em Regras.
- O que só o Java calcula e entra na ordem ou na busca (o nome mostrado, com `DisplayNames`, o nome da empresa e o
  apelido) pode virar coluna derivada **da resolução**, gravada pelo mesmo caminho da etapa 1. Coluna nova em outra
  tabela (o cadastro, por exemplo) não: ela pediria gancho em cada caminho que muda nome.
- A consulta segue o padrão que o sensor do plano aceita (partir de tabela de cadastro e procurar as que crescem por
  índice, como o `JdbcTallyRepository.byCounterparty`), sem `SCAN` em tabela que cresce.

### Parar se
- A ordem de hoje (mais transações, depois o nome mostrado) ou a busca não puder sair do SQL sem coluna derivada fora da
  resolução.
- A propriedade achar diferença com a montagem atual que não seja defeito da consulta (um empate de ordem que o Java
  resolve por acaso, por exemplo).
- As dicas de regra de um item dependerem de transações de outras identidades da janela.

### Pronto quando
- `cd back && mvn -B clean install` verde, com a propriedade contra a montagem atual.
- No `ScaleFlowTest`, `GET /api/payees` fora do `ROWS_MAY_GROW` e dentro do orçamento; a rota não chama mais
  `TallyRepository.byCounterparty`.
- Os sensores sem achado; `node tools/e2e/rodar.mjs` e `node tools/verificar.mjs` verdes.

### Handoff

- **Feito:** `GET /api/payees` lê a página do SQL (`PayeeListRepository.page`, `JdbcPayeeListRepository`): a contagem
  por identidade pela resolução gravada (partindo das contas, como o `JdbcTallyRepository`), o `UNION` com os
  cadastrados sem transação, a ordem de hoje (mais transações, o nome mostrado pela ordenação `JAVA`, e no empate os
  cadastrados por id antes dos nomes sem cadastro pela primeira transação), a busca (nome, identificadores, a chave e
  as contas das regras, pelo `lower_root`), os filtros "Com regra" e "Sem regra", o total e o `focus` (pela posição na
  mesma ordem) numa consulta só, com o começo da página calculado no SQL como o Java fazia. Só os itens da página são
  montados: os grupos deles (`TallyRepository.byIdentity`, pelos índices da resolução), a janela das dicas de regra só
  das identidades da página com 3 ou mais escolhas à mão nela (`PayeeListRepository.windowOf`), o classificador, as
  fichas e as regras deles. A rota não chama mais o `byCounterparty` (que segue para `EditPayeesUseCase` e
  `StandardizePayeeNamesUseCase`, fora do escopo). Funções do Java registradas em cada conexão do SQLite
  (`SqliteFunctions`, no `DataSourceConfig` e no `TestDatabase`): `company_name`, `lower_root`, `is_blank` e a ordenação
  `JAVA`; no domínio, `Company.displayName(fantasia, razão)` e `PayeeNames.fitting`, em TDD. ADR-0055 ganhou o item 3;
  `docs/dominio.md` em dia; `docs/api.md` não muda (o que a rota garante é o mesmo).
- **Verificado:** a propriedade `PayeeListPropertyTest` (60 tentativas, num app de verdade): cada página, nos quatro
  filtros, com nove buscas (com e sem acento, documento, conta da regra, chave), páginas de 2 em todos os começos, a
  lista inteira e o `focus` de cada favorecido, é igual à da montagem antiga (`ListPayeesReference`, no teste), com
  nomes que empatam, acentuados, cortados, vazios, CNPJ com ficha e com nome que não cabe, descartes do "Juntar?" e um
  cenário que pede regra. Conferido que ela reprova sem o desempate, com o `lower()` do SQLite e sem a janela das dicas.
  `SqliteFunctionsTest`, `CompanyTest`, `PayeeNamesTest`, `PayeePageFlowTest` sem mudança de expectativa,
  `ScaleFlowTest`/`ScaleManyFlowTest` e os sensores sem achado. `mvn -B clean install` e `node tools/verificar.mjs`
  verdes.
- **Escala** (`ScaleFlowTest`, `GET /api/payees`, pouco → muito histórico): antes, 15 comandos e 38 → 68 linhas
  (`ROWS_MAY_GROW`), cerca de 10,9 → 13,9 ms por pedido; depois, 14 comandos e 33 → 33 linhas (fora do
  `ROWS_MAY_GROW`, orçamento 14), cerca de 10,0 → 12,9 ms. O tempo, medido à parte (média de 50 pedidos), quase não muda
  nessa escala: o agregado ainda passa pelo histórico no SQL; o que mudou é o que volta ao Java.
- **Decisões:** a opção A da parada (`/seguir A`): funções do Java na conexão, nada guardado → ADR-0055, item 3. O nome
  mostrado de quem tem transação vem da resolução (`payee_name`) da primeira transação com nome informado (a mesma
  contraparte que a montagem usava); sem ela, o do cadastro pelas funções. O total e o começo da página saem da mesma
  consulta da página (janelas `row_number` e `count`), então a rota tem uma consulta a menos.
- **Pegadinhas:** o `lower()` do SQLite só converte ASCII, e a ordem `BINARY` (por ponto de código) difere da do Java
  fora do plano básico: por isso as funções. A resolução refeita é pressuposto (ela já é o modelo de leitura do ADR-0055):
  transação sem linha em `transaction_resolution` não entra na contagem. A consulta usa as funções: no `sqlite3` de
  linha de comando ela não roda.
- **Para a etapa 3:** as sugestões de juntar ainda comparam todos com todos em `ListPayeesUseCase.merges`, que lê o
  cadastro inteiro em lotes e as chaves sem cadastro (`PayeeListRepository.unregisteredKeys`); o filtro "Juntar?" passa
  a lista de quem tem sugestão para a consulta da página (`Query.merge`), e o `mergeCount` é o tamanho dela. A etapa 3
  troca `merges` pela consulta e tira essas duas leituras; o resto da página não depende delas.
- **Pendências descobertas:** o cadastro ainda é lido inteiro pelo "Juntar?" → #574, etapa 3.

## 3. O "Juntar?" por consulta, com o filtro e o chip (`Closes`)

**Revisar:** não — os mesmos pares de hoje, com os descartes, provados por propriedade contra a comparação de todos com
todos.

### Objetivo
As sugestões de juntar de cada item da página, o filtro "Juntar?" e a contagem do chip saem de consultas por índice, sem
comparar cada nome com todos os outros.

### Onde mexe
- `classification/application/payee/ListPayeesUseCase.java`: os pares candidatos dos itens da página, o filtro `MERGE` e
  o `mergeCount` pela consulta nova; a comparação de todos com todos fica só no teste, como referência.
- A implementação JDBC em `classification/infra`: os nomes cortados por intervalo de chave nos dois sentidos (os nomes
  que começam com este, e os começos dele com 20 letras ou mais), sobre os nomes dos cadastrados (`payee_identifier`
  `NAME`, cuja chave primária já ordena por valor) e as chaves sem cadastro da resolução; o mesmo CNPJ base por índice de
  expressão em `payee_identifier` (migração nova); os descartes pela assinatura.
- `classification/domain/payee/CounterpartyNames.java`: só se a regra precisar de um auxiliar puro (o começo mínimo, por
  exemplo); a regra não muda.
- O ADR da etapa 1 (o "como", se mudou), `docs/heuristicas.md` (onde roda), `docs/api.md` e `docs/dominio.md`.

### Comportamentos
- Propriedade (jqwik): para cadastros, nomes sem cadastro e descartes gerados, as sugestões de cada item (o outro, o
  motivo, a assinatura, o CNPJ e as contagens dele), o conjunto do filtro "Juntar?" e o `mergeCount` são iguais aos da
  comparação de todos com todos de hoje.
- Propriedade: a assinatura montada pela consulta é igual à de `mergeSignature` (`:522`) nos dois sentidos.
- Fluxos via HTTP: o "São diferentes" some com a sugestão nos dois lados e o chip baixa; juntar pela sugestão segue
  igual.
- Escala: `GET /api/payees` com o filtro "Juntar?" lê as mesmas linhas com pouco e com muito histórico.

### Decidido
- **Por consulta, sem pares guardados** (decisão do usuário em 16/12).
- Com os dois motivos ao mesmo tempo, vale o CNPJ ("mesma empresa"), como hoje.
- A assinatura no SQL é a do Java: `MERGE:` e as duas identidades em ordem (`payee:<id>` ou `key:<chave>`); as chaves
  são só `A-Z`, `0-9` e espaço, então a ordem do SQLite e a do Java coincidem.

### Parar se
- O filtro "Juntar?" ou o chip não couberem numa junção por índice sem `SCAN` em tabela que cresce.
- A propriedade achar um par que a consulta não acha (ou o contrário) que não seja defeito da consulta.

### Pronto quando
- `cd back && mvn -B clean install` verde, com as propriedades contra a comparação de todos com todos.
- `node tools/e2e/rodar.mjs` e `node tools/verificar.mjs` verdes; os sensores sem achado.
- ADR, `docs/heuristicas.md`, `docs/dominio.md` e `docs/api.md` em dia; o PR fecha a #574 (`Closes #574`).

### Handoff

- **Feito:** o "Juntar?" sai de uma consulta (`JdbcPayeeListRepository.MERGES`, um `WITH RECURSIVE`): as chaves sem
  cadastro saltando de uma para a seguinte no índice parcial novo da resolução sem favorecido; cada nome (cadastrado ou
  não) com mais de 20 letras gera os começos dele, de 20 letras até um a menos que ele, procurados por igualdade na chave
  primária de `payee_identifier` e no índice parcial; o corte decidido pelo domínio (`truncation_of`, função nova em
  `SqliteFunctions`, que chama `CounterpartyNames.truncationOf`); os pares nos dois sentidos; o mesmo CNPJ base pelo
  índice de expressão novo; o CNPJ vale quando há os dois motivos; a assinatura montada no SQL (`SIGNATURE`) e os
  descartes por ela. O filtro "Juntar?" e a contagem do chip entram na consulta da página (a linha do começo vem sempre,
  com a contagem, mesmo na página vazia); as sugestões dos itens da página saem de `PayeeListRepository.merges`. O caso
  de uso não lê mais o cadastro inteiro nem as chaves sem cadastro: só os favorecidos da página e os das sugestões deles
  (`findByIds`). Saíram `unregisteredKeys`, o `Query.merge` e a `mergeSignature` do caso de uso (que ficou no
  `ListPayeesReference`, como referência). Migração `V27__juntar_por_consulta.sql` (os dois índices); `HealthFlowTest`
  com a V27. ADR-0055 (item 2 detalhado, item 3 com a função), `docs/heuristicas.md`, `docs/dominio.md` e `docs/api.md`
  em dia.
- **Verificado:** `PayeeListPropertyTest` (60 tentativas) com uma cadeia de cortes nova (29, 26, 21 e 20 letras, que
  valem, e 19, que não), até 8 cadastros e de 0 a 3 pares dispensados: cada página, nos quatro filtros e nas buscas,
  com as sugestões, o filtro "Juntar?" e o `mergeCount`, igual à da comparação de todos com todos
  (`ListPayeesReference`). Conferido que ela reprova sem o sentido inverso dos pares e sem os descartes.
  `MergeQueryTest`: a assinatura do SQL igual à de antes nos dois sentidos (300 tentativas) e o plano pelos índices
  (sem `SCAN` da resolução). `SqliteFunctionsTest` (`truncation_of`), `PayeesFlowTest` (o "São diferentes" baixa o chip
  em dois e tira os dois do filtro), `PayeePageFlowTest` sem mudança. `mvn -B clean install` (1641 testes),
  `node tools/e2e/rodar.mjs` (88 jornadas) e `node tools/verificar.mjs` verdes; os sensores sem achado.
- **Escala** (`ScaleFlowTest`/`ScaleManyFlowTest`, pouco → muito histórico): `GET /api/payees` de 14 para 13 comandos
  (orçamento baixado), 27 → 27 linhas; `GET /api/payees?filter=MERGE`, medida nova, 3 comandos e 6 → 6 linhas
  (orçamento 3). O tempo (média de 50 pedidos, medido à parte): antes, 13,9 → 16,3 ms sem filtro e 9,7 → 9,3 ms com o
  "Juntar?"; depois, 12,8 → 16,0 ms e 9,8 → 10,3 ms. Nessa escala (poucos nomes) o tempo quase não muda; o que mudou é a
  forma do custo: uma busca por índice por começo de nome, em vez do quadrado dos nomes e do cadastro inteiro em Java.
- **Decisões:** os nomes que começam com este não saem por intervalo de chave, como o ADR dizia, e sim pelos começos
  do nome longo procurados por igualdade: cada par aparece dos dois lados, então um sentido basta e a procura por
  igualdade usa a chave primária e o índice parcial sem depender do alfabeto da chave → ADR-0055, item 2. O índice
  parcial (`WHERE payee_id IS NULL`) foi preciso porque o da V26 cobre também as linhas com favorecido, e o salto de
  chave em chave passaria pelas transações delas; a consulta o pede com `INDEXED BY`, porque o planejador preferia o
  índice do favorecido. O contrato diz que o PR fecha a #574, mas o PR da etapa vai para a entrega com `Refs #574`
  (a skill do Piloto): quem fecha é o PR final → resolvida (o PR final).
- **Pegadinhas:** o sensor de plano lê os apelidos pelo texto do SQL: na consulta do "Juntar?" cada tabela que cresce
  tem um apelido só dela (`uk`, `sr`), e os apelidos de `account` e `rule` da busca (`d`, `u`) não se repetem nela.
  Um CTE usado duas vezes (o filtro e a contagem) é `MATERIALIZED`. O `ScaleFlowTest` agora mede a mesma rota com
  outro nome (`measure(…, name, route, …)`).
- **Pendências descobertas:** nenhuma.
