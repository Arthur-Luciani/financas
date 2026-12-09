# Sensores do acesso ao banco: leitura completa, comando repetido, plano e escala, primeiro avisando

Issue: [#556](https://github.com/Arthur-Luciani/financas/issues/556). Decisões: [ADR-0052](../adr/0052-sensores-do-acesso-ao-banco.md).
Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto).

Hoje nenhum teste avisa quando um caminho lê o banco mais do que precisa: a tabela inteira para usar uma parte, a mesma
leitura duas vezes na mesma operação, consulta dentro de laço. Esta entrega põe cinco sensores nos testes, cada um com o
anti-padrão e a referência no ADR-0052: a **leitura completa** (estático, ArchUnit), o **comando repetido**, o **plano**
(`EXPLAIN QUERY PLAN`) e os **comandos** e **linhas por rota** com pouco e com muito histórico (dinâmicos, sobre um
observador JDBC no `FlowTest`). Todos nascem em **modo aviso**: gravam o que acharam em `back/target/sensores/resumo.md`,
e o CI mostra o resumo no relatório da execução, sem reprovar. Cada sensor tem um teste que prova que ele detecta, no modo
falha. As etapas andam na branch `entrega/556-sensores-do-banco`.

**Decidido no discovery** (comentário na issue): a #556 é só os sensores; as correções do código foram para a
[#558](https://github.com/Arthur-Luciani/financas/issues/558), que corrige tudo o que os sensores apontarem, decide as
exceções legítimas e passa a chave para falha. A área não foi tratada como quente (a issue não muda o modelo). Os cinco
sensores; o observador é nosso, sem dependência nova; os dados de "muito histórico" entram como na demonstração, no
formato do Pluggy pela sincronização (nos fluxos, o `FakePluggy`); quatro etapas, só a 1 com revisão.

**Fora do escopo:** corrigir qualquer leitura apontada (#558); a lista de exceções legítimas e os orçamentos fixos de
comandos e linhas (#558); reprovar o CI (#558); a gravação em laço (vários `INSERT`/`UPDATE` iguais, pede lote no
`JdbcClient`) e a ordenação sem índice (`USE TEMP B-TREE`), que o ADR-0052 deixa de fora; telemetria no uso real (#450);
`deploy/` e `installer/`. **Nenhum comportamento visível muda**, e nenhum teste existente muda de expectativa.

**Nenhuma etapa fala com o Pluggy, o Gmail, o Ollama, a BrasilAPI nem o GitHub de verdade**: o `FlowTest` como está, e o
`FakePluggy` no fluxo de escala.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [O aviso e o sensor de leitura completa](#1-o-aviso-e-o-sensor-de-leitura-completa) | sim |
| 2 | [O observador JDBC e o sensor de comando repetido](#2-o-observador-jdbc-e-o-sensor-de-comando-repetido) | não |
| 3 | [O sensor do plano](#3-o-sensor-do-plano) | não |
| 4 | [Os sensores de escala: comandos e linhas por rota](#4-os-sensores-de-escala-comandos-e-linhas-por-rota) | não |

## 1. O aviso e o sensor de leitura completa

**Revisar:** sim — decidido com o usuário: fixa o formato do aviso, a chave que a #558 vai virar e o padrão que as etapas
2 a 4 seguem.

### Objetivo
Nasce o canal que todos os sensores usam (o achado, o relatório, o resumo no CI e a chave aviso/falha) e o primeiro
sensor: só as classes listadas chamam uma leitura completa de um port. Com a lista vazia e a chave em aviso, o relatório
mostra toda leitura completa de hoje, cada uma com o que fazer, e nada reprova.

### Onde mexe
- `back/src/test/java/dev/financas/boot/support/sensors/` (pacote novo):
  - `SensorMode` (enum `WARN`/`FAIL`) com **uma** constante que vale para todos os sensores (`SensorMode.CURRENT = WARN`),
    com o comentário de que a #558 a vira;
  - `Finding` (record: o sensor, onde, o que é, como corrigir), com `equals` por valor;
  - `SensorReport`: o singleton da JVM que junta os achados (sem repetir o mesmo achado) e reescreve
    `back/target/sensores/resumo.md` a cada achado novo; e a operação que, no modo falha, reprova com os achados dados.
- `back/src/test/java/dev/financas/FullReadSensorTest.java` (novo, ao lado do `ArchitectureTest`): o sensor de leitura
  completa como `@Test` do JUnit (não `@ArchTest`, que sempre reprova), avaliando a regra do ArchUnit sobre o código de
  produção (`ClassFileImporter` com `DoNotIncludeTests`, pacote `dev.financas`) e mandando as violações para o
  `SensorReport`.
- `back/src/test/java/dev/financas/boot/support/sensors/fixture/` (novo): a classe que chama uma leitura completa, para o
  autoteste.
- `.github/workflows/ci.yml`, no job que roda `mvn -B install`: um passo `if: always()` que põe o
  `back/target/sensores/resumo.md` no `$GITHUB_STEP_SUMMARY` e, com achados, emite um `::warning::` com a contagem;
  sem o arquivo, escreve "Os sensores do banco não rodaram".
- `docs/desenvolvimento.md`: uma seção curta "Sensores do banco" (o que são, onde fica o relatório, a chave, o ADR-0052).

### Comportamentos
- **Leitura completa** é a chamada, a partir do código de produção, de: um método `findAll` (com qualquer parâmetro) de uma
  interface num pacote `..application..`; `PayeeRepository.payees()`; `CompanyNames.load()`, `byCnpj()` e
  `activityClasses()`.
- **Não contam** as chamadas de dentro do próprio port (o `default` `PayeeRepository.payees()` chamando `findAll`) nem as
  das classes que implementam esse port (os `Jdbc*` e os `Recording*`, que só repassam). Os `Tracked*` contam: eles não
  implementam o port que chamam.
- O achado diz a classe e o método que chamam, o que chamaram, e a correção: "um método filtrado no port (o filtro no
  SQL), um `exists…` no lugar de `findAll().anyMatch`, ou a entrada na lista de exceções com o motivo (#558)".
- A lista de exceções existe no teste e começa **vazia**.
- Autoteste, sempre no modo falha: a regra avaliada sobre a classe de fixture reprova, e a mensagem cita a classe e o método.
- Autoteste do relatório: dois achados iguais viram um; o `resumo.md` traz a contagem na primeira linha e uma seção por
  sensor; sem achados, diz "Nenhum achado".
- Com a chave em aviso, o `mvn clean install` passa e o `resumo.md` lista as leituras completas de hoje.

### Decidido
- **Aviso primeiro** (ADR-0052, item 3): o usuário decidiu corrigir na #558 em vez de congelar; por isso nada de
  `FreezingArchRule`.
- Uma chave só para todos os sensores, no suporte de teste: a #558 a vira num lugar só, e o diff mostra a decisão.
- O relatório em Markdown, reescrito a cada achado novo: os testes rodam numa JVM só (o Surefire não tem `forkCount` no
  `pom.xml`), e assim não precisa de `LauncherSessionListener` nem de dependência nova.
- O sensor é um `@Test` separado: o `ArchitectureTest` usa o motor do ArchUnit (`@AnalyzeClasses`), e um `@ArchTest`
  sempre reprova.
- A mensagem diz o que fazer (ADR-0052, item 4; Böckeler).

### Parar se
- O motor do ArchUnit também descobrir o `FullReadSensorTest` e reprová-lo, ou o JUnit não o rodar.
- A regra não conseguir distinguir as classes que implementam o port das que só o usam sem desligar alguma parte dela.
- O passo do CI precisar mudar outro job além do que roda o `mvn -B install`.

### Pronto quando
- `cd back && mvn -B clean install` verde; `back/target/sensores/resumo.md` existe e lista as leituras completas de hoje
  (a primeira tabela da #558 e os cadastros; o PR traz o resumo colado).
- O autoteste da fixture e o do relatório passam; trocando a chave para falha num teste local, o `FullReadSensorTest`
  reprova com as mesmas leituras (o PR diz que foi feito).
- O PR mostra o tempo do `ArchitectureTest` e do `FullReadSensorTest` (o relatório do Surefire).
- `node tools/verificar.mjs` e `node --test tools/*.test.mjs` verdes.

### Handoff

- **Feito**: o pacote `boot/support/sensors` (`SensorMode` com a chave `CURRENT = WARN`, `Finding`, `SensorReport`) e
  o `FullReadSensorTest` ao lado do `ArchitectureTest`, com a lista de exceções vazia. O relatório lista **80** leituras
  completas no código de produção de hoje. O passo "Sensores do banco" no job `build` do `ci.yml` (`if: always()`, o
  resumo no `$GITHUB_STEP_SUMMARY`, `::warning::` com a contagem, "não rodaram" sem o arquivo). A seção "Sensores do
  banco" em `docs/desenvolvimento.md`, dentro de "Testes".
- **Como a regra acha o port**: o `findAll` conta quando o dono da chamada, ou uma interface dele, é uma interface de
  `..application..` que declara `findAll`; assim a chamada pelo tipo concreto (o `TrackedAccounts` chamando o
  `JdbcAccountRepository.findAll`) também conta; o mesmo vale para o `payees()` e o `CompanyNames`. Não conta a chamada de dentro do port nem de quem o implementa
  (`isAssignableTo`). Chamada de dentro de lambda conta para o método que o declara (o de construtor, para `<init>`).
  Os achados saem da avaliação da própria regra (a condição os junta), não de um caminho paralelo.
- **Integridade**: o `FullReadSensorTest` reprova sempre (não é aviso) se o `PayeeRepository` ou o `CompanyNames`
  sumirem do código: a regra ficaria cega sem ninguém ver.
- **Chave em falha** (feito localmente, revertido): o `FullReadSensorTest` reprova com os mesmos 80 achados.
- **Para as etapas 2 a 4**: um sensor chama `SensorReport.instance().report(<nome>, achados)` mesmo sem achado (a
  seção aparece com "Nenhum achado") e depois `SensorReport.failIfNeeded(SensorMode.CURRENT, achados)`. O `Finding`
  tem de levar o nome do sensor da seção (o `report` recusa o de outro). O autoteste usa um `SensorReport` próprio
  numa `@TempDir`, para a fixture não entrar no relatório da execução.
- **Pegadinha**: a fixture importada sozinha no `ClassFileImporter` deixa o port como stub; importe a fixture com o
  port (`fixtureClasses()`).
- **Pegadinha do ambiente** (nuvem): o Maven baixando em paralelo falhou pelo proxy e guardou a falha no `~/.m2`;
  `-U` e `MAVEN_OPTS=-Daether.connector.basic.threads=1` resolveram.
- **Tempos** (Surefire, `mvn -B clean install`): `ArchitectureTest` 0,86 s antes e 1,65 s depois (a mesma JVM agora
  importa o código duas vezes; varia entre execuções), `FullReadSensorTest` 1,91 s, `SensorReportTest` 0,02 s; 1428
  testes, build de 4 min 19 s.
- **Achados do `/code-review`**: corrigidos aqui o `payees()` chamado pelo tipo concreto, o nome do lambda de
  construtor e da classe interna, a regra que a produção não avaliava, a importação repetida e a contagem do CI (pela
  primeira linha do resumo) → resolvidos aqui. Ficam, por serem o que o contrato fixa: o `findAll(Kind)` filtrado
  conta como leitura completa ("com qualquer parâmetro"; os dois do `ListPayeesUseCase` são candidatos a exceção na
  #558) → #558; quem implementa o port não conta → descartado (é o contrato); a fixture em
  `boot/support/sensors/fixture` e não em `archfixtures` → descartado (é o "Onde mexe"). Anotados: duas chamadas
  iguais na mesma linha viram um achado e o número da linha entra na identidade → descartado (raro; a linha é o "onde");
  o `resumo.md` é relativo à pasta do `back` e fica velho num `mvn install` sem `clean` → descartado (o CI e o
  "Pronto quando" usam `clean`).
- **Pendências**: nenhuma além das acima.

## 2. O observador JDBC e o sensor de comando repetido

**Revisar:** não

### Objetivo
Os fluxos passam a observar cada comando JDBC dentro de uma unidade de trabalho (uma requisição HTTP ou uma execução em
segundo plano), e o primeiro sensor dinâmico aponta o mesmo SQL repetido na unidade: o N+1 (parâmetros diferentes) e a
releitura (os mesmos parâmetros).

### Onde mexe
- `back/src/test/java/dev/financas/boot/support/sensors/`:
  - `JdbcObserver`: o proxy do JDK (`java.lang.reflect.Proxy`) sobre `DataSource`, `Connection`, `Statement`,
    `PreparedStatement` e `ResultSet`; registra o SQL, os parâmetros (`set*`), a execução e cada `ResultSet.next()` que
    devolve `true`, na unidade aberta na thread;
  - `WorkUnit` (a unidade da thread: o nome, os comandos, as linhas lidas);
  - `RepeatedStatementSensor`;
  - `SensorsConfig` (`@TestConfiguration`): um `BeanPostProcessor` que embrulha o `DataSource`; o filtro de teste
    (`FilterRegistrationBean` de maior precedência) que abre e fecha a unidade da requisição; um `BeanPostProcessor` que
    põe um `TaskDecorator` nos `ThreadPoolTaskExecutor` dos eventos (`eventos-cnpj`, `eventos-pedidos`, ADR-0045) para
    cada execução ser uma unidade.
- `back/src/test/java/dev/financas/boot/support/FlowTest.java`: `@Import(SensorsConfig.class)` e um `@AfterEach` que manda
  os achados do teste para o `SensorReport` (no modo falha, reprova como o da soma zero).

### Comportamentos
- A unidade da requisição se chama pelo método e pelo padrão da rota (`GET /api/transactions/{id}`, o
  `BEST_MATCHING_PATTERN_ATTRIBUTE` depois da cadeia); a de segundo plano, pelo nome do executor.
- O que roda fora de uma unidade não é observado: o Flyway, a semente, as conferências do próprio `FlowTest` (a soma zero).
- O SQL é comparado normalizado: espaços colapsados e a lista `IN (?, ?, …)` reduzida a uma forma só.
- **Comando repetido**: só leituras (`SELECT` e `WITH`). O mesmo SQL normalizado mais de uma vez na unidade é achado; com
  os mesmos parâmetros, "releitura" ("leia uma vez e passe adiante"); com parâmetros diferentes, "N+1" ("uma consulta só,
  com `IN` ou junção"). O achado traz a unidade, o SQL, quantas vezes e a primeira linha de `dev.financas` fora do suporte
  de teste na pilha da execução que repetiu.
- Autoteste, no modo falha: uma unidade de fixture que executa o mesmo `SELECT` duas vezes com os mesmos parâmetros
  reprova como releitura; com parâmetros diferentes, como N+1; dois `SELECT` diferentes não reprovam.
- Autoteste do observador: comandos e linhas lidas contados numa unidade de fixture sobre um banco de teste; nenhum comando
  fora de unidade registrado.
- Com a chave em aviso, todos os fluxos existentes passam sem mudar a expectativa.

### Decidido
- O observador é nosso, sem dependência (ADR-0052, item 2).
- A repetição não precisa ser em sequência, ao contrário do `repeatedStatements` do jOOQ: a transação sai em dois comandos
  (cabeçalho e lançamentos), e o `findById` num laço alterna os dois (ADR-0052, item 1).
- Só leituras: a gravação em laço está fora do escopo (ADR-0052, Consequências).
- O `@AfterEach` no `FlowTest`, como a soma zero: o achado aparece no teste que o causou.

### Parar se
- O `TaskDecorator` não entrar nos executores dos eventos sem mudar o código de produção.
- O proxy mudar o resultado de algum fluxo existente (um teste que passava passa a reprovar no modo aviso).
- O padrão da rota não estiver disponível no filtro depois da cadeia.

### Pronto quando
- `cd back && mvn -B clean install` verde, com o `resumo.md` trazendo a seção do comando repetido; o PR cola a seção.
- Os autotestes do observador e do sensor passam.
- O PR mostra o tempo total dos fluxos antes e depois (relatório do Surefire).
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: no `boot/support/sensors`, o `JdbcObserver` (proxies do JDK sobre `DataSource`, `Connection`,
  `Statement`/`PreparedStatement` e `ResultSet`), a `WorkUnit` (presa à thread; comandos com SQL, parâmetros e onde, e
  as linhas lidas), o `Sql` (a normalização e o que é leitura), o `RepeatedStatementSensor` e o `SensorsConfig` (o
  `BeanPostProcessor` que embrulha o `DataSource` e põe o `TaskDecorator` nos executores `eventos-*`, e o filtro de
  maior precedência que abre a unidade da requisição e a renomeia pelo `BEST_MATCHING_PATTERN_ATTRIBUTE` no fim). O
  `FlowTest` importa o `SensorsConfig` e, num `@AfterEach`, recolhe as unidades terminadas, manda os achados para o
  `SensorReport` e chama o `failIfNeeded`. Autotestes: `JdbcObserverTest`, `RepeatedStatementSensorTest` e `SqlTest`; e o `SensorsFlowTest`, que confere o nome
  das unidades num fluxo (o padrão da rota, não a URI; o nome do executor do evento) e o "onde" no código do Cofre
  (pedido pelo primeiro parecer do `conferir-contrato`).
  A seção "Sensores do banco" de `docs/desenvolvimento.md` ganhou o sensor.
- **O que o relatório mostra hoje**: 636 achados de comando repetido (340 releituras, 296 N+1); os que mais aparecem
  são `POST /api/history/{id}/undo`, `POST /api/transactions/{id}/correction` e `POST /api/review/{id}` (o
  `JdbcTransactionRepository.load` relido e os cadastros lidos inteiros várias vezes). O `@Import` do `FlowTest` vale
  também para as classes que têm o seu `@Import` (os achados de `eventos-cnpj` e `eventos-pedidos` aparecem).
- **Para a etapa 3**: o `QueryPlanSensor` entra no `JdbcObserver.executed` (ou recebe as `WorkUnit` no `@AfterEach`,
  como o comando repetido); o `Sql.isRead` serve de partida, mas o plano também olha `UPDATE`, `DELETE` e
  `INSERT … SELECT`. A conexão de verdade está no `target` do proxy da `Connection`.
- **Para a etapa 4**: a `WorkUnit` já conta comandos (`executions().size()`) e linhas (`rowsRead()`); o nome da unidade
  da requisição é `MÉTODO padrão` (`GET /api/transactions/{id}`). As unidades terminadas saem de
  `WorkUnit.drainFinished()`; antes, `SensorsConfig.awaitRequests(...)`.
- **Decisões**: o achado leva quantas vezes no texto (o contrato pede), então o mesmo ponto com contagens diferentes vira
  achados diferentes no relatório. O "onde" é a primeira linha de `dev.financas` fora do suporte de teste na **segunda**
  execução (a que repetiu). Com os mesmos parâmetros em todas as execuções é releitura; com qualquer diferença, N+1. O
  `setNull` grava `null` (não o tipo SQL). `WITH … UPDATE/INSERT/DELETE` não é leitura; comentário no começo não conta.
- **Pegadinha**: a resposta pode chegar ao cliente antes de o filtro terminar; o `@AfterEach` espera as requisições em
  andamento (`SensorsConfig.awaitRequests`, até 5 s) antes de recolher. A execução em segundo plano que termina depois
  do teste entra no seguinte.
- **Tempos** (Surefire, soma das 57 classes de fluxo): 115,8 s antes (`mvn install` do back, na entrega) e 124,9 s
  depois (`mvn -B clean install`; uma execução intermediária deu 120,6 s): de 4 a 8%. 1437 testes; build completo de
  4 min 29 s. `node tools/verificar.mjs` verde.
- **Achados do `/code-review`**: o `setNull` que gravava o tipo como valor, o `WITH … UPDATE` contado como leitura, o
  comentário no começo do SQL e a unidade da requisição entregue depois de a resposta chegar ao cliente → resolvidos
  aqui; o Javadoc do `FlowTest` que dizia "toda execução em segundo plano" → resolvido aqui (são os executores dos
  eventos, como o contrato). Ficam: a contagem no texto do achado → descartado (o contrato pede "quantas vezes"); a
  execução em segundo plano que termina depois do último teste não entra no relatório → descartado (raro; o relatório
  é de aviso e a #558 decide com ele); o `@Scheduled` (o `EventRetry`, a sincronização) sem unidade e o prefixo
  `eventos-` fixo → descartado (o contrato define a unidade em segundo plano pelos executores dos eventos); o
  `TaskDecorator` que substituiria um existente → descartado (nenhum existe; se um entrar, o teste do evento mostra); o
  `Statement` com o valor no texto do SQL não é comparável → descartado (o código usa parâmetros; o plano da etapa 3 o
  veria); o custo do `StackWalker` por comando e o `rowsRead` sem sensor nesta etapa → descartado (o tempo medido está
  acima; o `rowsRead` é do contrato e da etapa 4).
- **Pendências**: nenhuma além das acima.

## 3. O sensor do plano

**Revisar:** não

### Objetivo
Cada leitura feita dentro de uma unidade ganha o `EXPLAIN QUERY PLAN`, e o sensor aponta o `SCAN` numa tabela que cresce
com o histórico: a leitura sem filtro e o filtro sem índice, em todos os fluxos.

### Onde mexe
- `back/src/test/java/dev/financas/boot/support/sensors/`:
  - `QueryPlanSensor`: roda o `EXPLAIN QUERY PLAN` uma vez por SQL normalizado distinto (cache na JVM), na conexão de
    verdade (sem passar pelo proxy), para os comandos que leem (`SELECT`, `WITH`, `UPDATE`, `DELETE`,
    `INSERT … SELECT`);
  - `DatabaseTables`: as duas listas de tabelas, cada uma com o motivo.
- O `JdbcObserver` da etapa 2 chama o sensor.

### Comportamentos
- **Crescem com o histórico**: `ledger_transaction`, `entry`, `transaction_resolution`, `review_mark`, `source_record`,
  `balance_assertion`, `aggregate_change`, `change_set`, `event_publication`, `order_search`, `company` (uma empresa por
  CNPJ visto nos extratos).
- **Cadastros**: `account`, `payee`, `payee_identifier`, `rule`, `source_account`, `source_connection`,
  `payee_merge_dismissed`, `rule_suggestion_dismissed`, `join_suggestion_dismissed`, `recurring_dismissed`,
  `one_time_task`.
- Achado: uma linha do plano que começa com `SCAN <tabela>` e a tabela cresce com o histórico. O achado traz a unidade, o
  SQL, a linha do plano e a correção ("filtre por uma coluna com índice; se o índice falta, migração nova em `db/cofre`").
  `SCAN` de cadastro e `SEARCH` não são achados.
- Autoteste do formato, sempre no modo falha: num banco de teste, a consulta sem filtro numa tabela da lista dá achado, e a
  mesma consulta pela chave ou por coluna com índice não dá. Se a versão do SQLite mudar o formato, este teste reprova.
- Teste da classificação, **sempre reprova** (é a integridade do sensor, não um aviso): toda tabela do banco-modelo
  (`sqlite_master`, fora `sqlite_*` e `flyway_schema_history`) está em exatamente uma das duas listas.
- Com a chave em aviso, todos os fluxos existentes passam.

### Decidido
- O plano em vez de procurar "sem `WHERE`" no texto: vê junção, subconsulta e filtro sem índice (ADR-0052, Alternativas).
- O `EXPLAIN` sem os parâmetros (o SQLite trata o parâmetro sem valor como `NULL`, e o plano não depende dele); se o driver
  recusar, com os parâmetros que o observador já guardou.
- Uma vez por SQL distinto, para o custo não crescer com os fluxos.
- A tabela nova reprova o build até ser classificada (ADR-0052, Consequências).

### Parar se
- O banco-modelo tiver uma tabela que não está em nenhuma das duas listas acima.
- O `EXPLAIN QUERY PLAN` não rodar na conexão de verdade dentro da transação do caso de uso.
- O tempo dos fluxos subir mais de 20%.

### Pronto quando
- `cd back && mvn -B clean install` verde, com a seção do plano no `resumo.md`; o PR cola a seção.
- Os autotestes do formato e da classificação passam; o PR diz que o do formato reprova quando a consulta de fixture troca
  `SEARCH` por `SCAN`.
- O PR mostra o tempo dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: no `boot/support/sensors`, o `QueryPlanSensor` (o `EXPLAIN QUERY PLAN` na conexão de verdade, um cache
  por SQL normalizado na JVM, os achados por unidade no `@AfterEach` do `FlowTest`, ao lado do comando repetido), o
  `DatabaseTables` (as duas listas do contrato, cada tabela com o motivo) e o `Sql.isPlanned` (`SELECT`, `WITH`,
  `UPDATE`, `DELETE`, `INSERT … SELECT`). O `JdbcObserver` chama o sensor antes de o comando rodar, só dentro de uma
  unidade; o `wrap(DataSource, QueryPlanSensor)` dá um sensor próprio aos autotestes, fora do cache da execução.
  Autotestes: `QueryPlanSensorTest` (o formato, no modo falha: sem filtro e filtro sem índice dão achado; a chave, a
  coluna com índice, o cadastro e o `INSERT … VALUES` não; uma vez por SQL) e `DatabaseTablesTest` (sempre reprova).
  A seção "Sensores do banco" de `docs/desenvolvimento.md` ganhou o sensor.
- **O apelido**: o SQLite 3.54 nomeia a tabela pelo apelido (`SCAN t`, não `SCAN ledger_transaction AS t`). O sensor
  volta à tabela pelo `FROM`/`JOIN`/`UPDATE`/`INTO`/vírgula do próprio SQL; quando o SQL repete o apelido para
  tabelas diferentes, o achado diz as duas (`entry` ou `account`).
- **O formato**: o `EXPLAIN` sem parâmetros roda no sqlite-jdbc (o que falta vira `NULL`); o caminho com os parâmetros
  guardados (o "Decidido") fica para o driver que recusar. Trocar a consulta de fixture com índice por
  `WHERE +account_id = ?` (o `+` desliga o índice: `SEARCH` vira `SCAN`) reprova o `QueryPlanSensorTest`, conferido
  localmente.
- **Classificação**: o banco-modelo tem exatamente as 22 tabelas das duas listas (nenhuma parada).
- **O que o relatório mostra hoje**: 154 achados do plano. `SCAN t` no `ledger_transaction` (90: o
  `JdbcTransactionRepository.load` com `WHERE 1 = 1`, pela data e pelo `IN (SELECT t.id …)`), `SCAN company` (37),
  `SCAN transaction_resolution` (22), `SCAN review_mark` (2) e `change_set` (3). Nenhum `EXPLAIN` deixou de rodar.
- **Para a etapa 4**: o `FlowTest` monta a lista de achados de cada sensor e chama o `failIfNeeded` uma vez com
  todos; o sensor de escala entra do mesmo jeito. O cache do plano é por SQL normalizado e vale para a JVM; os
  autotestes usam um `QueryPlanSensor` próprio.
- **Tempos** (Surefire, soma das 58 classes `*FlowTest`): 129,6 s antes (`mvn install` do back, na entrega) e 127,6 s
  depois (`mvn -B clean install`; a primeira execução depois deu 133,4 s): dentro do ruído, longe dos 20%. 1447
  testes; build completo de 4 min 12 s. `node tools/verificar.mjs` verde.
- **Achados do `/code-review`**: o apelido repetido em subconsultas resolvido para a primeira tabela que cresce, o
  apelido do `UPDATE … AS`/`INTO … AS` e da vírgula sem espaço, o erro de `EXPLAIN` guardado para sempre, a
  `RuntimeException` do `EXPLAIN` que escaparia para o comando de verdade, a comparação por prefixo do nome e os
  autotestes da etapa 2 que alimentavam o sensor da execução → resolvidos aqui. Ficam: o `SEARCH … USING AUTOMATIC
  INDEX` (o índice temporário que o SQLite monta para uma junção sem índice) não é achado → descartado (o contrato diz
  que `SEARCH` não é achado; a #558 pode pedir); o caminho com os parâmetros quase nunca roda e liga por posição →
  descartado (o "Decidido" o pede; o `JdbcClient` liga todos os índices); o `containsKey`/`put` que pode rodar o
  mesmo `EXPLAIN` duas vezes em threads diferentes → descartado (só repete trabalho, e o resultado é o mesmo); o custo
  das expressões regulares por comando → descartado (o tempo medido está acima).
- **Pendências**: nenhuma além das acima.

## 4. Os sensores de escala: comandos e linhas por rota

**Revisar:** não

### Objetivo
Um fluxo de escala roda as rotas quentes com pouco histórico e com muito, pedindo o mesmo mês, e aponta a rota que
executa mais comandos ou lê mais linhas no segundo caso: o N+1 e a leitura sem limite que o teste com pouco dado não vê.

### Onde mexe
- `back/src/test/java/dev/financas/boot/support/sensors/HistoryGenerator.java` (novo): gera meses de extrato no formato
  do Pluggy, como a demonstração os entrega (`DemoGateway`), para o `FakePluggy`; o mês modelo repete os mesmos
  favorecidos e valores, deslocado mês a mês, para o cadastro não crescer, só o histórico.
- `back/src/test/java/dev/financas/boot/web/scale/ScaleFlowTest.java` (novo, estende o `FlowTest`, com o `FakePluggy` como
  nos `SourcesFlowTest`).
- `back/src/test/java/dev/financas/boot/support/sensors/ScaleSensor.java` (novo): compara as duas medidas por rota e manda
  os achados para o `SensorReport`.

### Comportamentos
- **Pouco**: um mês sincronizado (o mais recente). **Muito**: o mesmo, mais onze meses anteriores sincronizados depois. As
  rotas pedem o mesmo mês, a mesma transação e o mesmo favorecido nas duas medidas.
- **As rotas**, com os parâmetros que o front usa (`front/src/app/api/`): o painel da transação
  (`GET /api/transactions/{id}`, `GET /api/transactions/{id}/resolution`, `GET /api/rules/suggestions?transactionId=`); a
  Revisar (`GET /api/review?month=`); o Mês (`GET /api/month/{period}`); as Transações
  (`GET /api/transactions?from=&to=` e `GET /api/transactions/search?payeeId=`); os Favorecidos (`GET /api/payees`); as
  Regras (`GET /api/rules`); as junções (`GET /api/join-suggestions`); o A fazer (`GET /api/overview`); e uma gravação:
  classificar na Revisar uma pendente do mês (`POST /api/review/{id}`), cada medida com uma pendente equivalente (mesmo
  favorecido e valor).
- Para cada rota, o observador da etapa 2 mede os comandos e as linhas lidas da unidade. **Achado** quando a medida com
  muito histórico é maior: "comandos" (o N+1: "busque em lote") ou "linhas" (a leitura sem limite: "filtre no SQL pelo
  período ou pelos ids"). O achado traz a rota e as duas medidas.
- O relatório traz também a tabela das medidas de todas as rotas (pouco × muito), achado ou não: é a linha de base que a
  #558 usa para fixar os orçamentos.
- Autoteste, no modo falha: uma rota de fixture (um controlador de teste) que lê uma tabela inteira dá achado de linhas;
  uma que faz uma consulta por item dá achado de comandos; uma que filtra pelo período não dá.

### Decidido
- Os dados entram como na demonstração: o formato do Pluggy pela sincronização de verdade, que preenche registros de
  origem, resoluções e marcas (o usuário escolheu seguir o padrão da demonstração; nos fluxos, o `FakePluggy`).
- Mais histórico **fora** do período pedido: assim, qualquer crescimento vem de ler o que a rota não pediu (Winand: a
  escala, não um ponto).
- O mês modelo repete os favorecidos: os Favorecidos e as Regras não podem crescer por ter mais cadastro.
- Sem orçamento fixo nesta entrega: só a comparação; a #558 fixa os números.

### Parar se
- A sincronização não aceitar meses anteriores aos já sincronizados.
- Alguma rota da lista não existir com esse caminho ou parâmetro no código de hoje.
- Não houver no mês modelo uma pendente equivalente para a segunda medida da gravação.
- O fluxo de escala levar mais de 60 s.

### Pronto quando
- `cd back && mvn -B clean install` verde; o `resumo.md` traz a seção de escala com a tabela das medidas de todas as rotas;
  o PR cola a seção.
- Os autotestes de escala passam.
- O PR mostra o tempo do `ScaleFlowTest` e o total dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: no `boot/support/sensors`, o `HistoryGenerator` (o mês modelo são as transações efetivadas de setembro das
  fixtures do Pluggy, repetidas em cada mês no mesmo dia e hora, com os mesmos favorecidos, descrições e valores e outro
  id; e o saldo do banco como a soma delas), o `ScaleSensor` (as duas medidas por rota, os achados de comandos e de
  linhas e a tabela) e o `ScaleSensorTest`. O `SensorReport` ganhou o `detail` (um bloco depois dos achados da seção:
  a tabela). Em `boot/web/scale`, o `ScaleFlowTest` (pouco: só setembro de 2026) e o `ScaleManyFlowTest` (muito: o
  mesmo setembro e os onze meses anteriores), que o estende e só troca a medida e o primeiro mês. A seção "Sensores do
  banco" de `docs/desenvolvimento.md` ganhou os sensores de escala.
- **Decisão da parada** (`/seguir A`): duas classes, cada uma com o seu banco-modelo, e a que terminar por último
  compara as duas medidas (o `ScaleSensor.measured` guarda a primeira e compara quando chega a segunda, em qualquer
  ordem). "A mesma transação" é a equivalente: achada no mês pedido pela descrição da transação modelo (a 6, o Pix ao
  transporte, para o painel e o favorecido; a 3, a compra no débito, para a pendente da Revisar), o mesmo critério nas
  duas. Rodando só uma das classes, a seção de escala não aparece.
- **O relógio**: 1/10/2026, para a primeira sincronização (doze meses, `SyncWindow.first`) alcançar outubro de 2025;
  setembro é o mês completo mais recente.
- **Pegadinha: a abertura de saldo.** Ela é datada no primeiro dia com lançamento: com só setembro, cairia dentro do
  mês pedido, e as rotas leriam uma transação a mais com pouco histórico (o `GET /api/transactions` dava 27 linhas com
  pouco e 24 com muito). O saldo informado pelo `FakePluggy` é a soma do histórico (`HistoryGenerator.balance`), a
  âncora bate e não há abertura em nenhuma das duas; o fluxo confere isso.
- **Pegadinha: o favorecido** só tem id depois de cadastrado: o fluxo faz o `POST /api/payees` da transação do painel,
  como a tela, antes de medir a busca pelo favorecido.
- **O "controlador de teste" do autoteste** é um `record` com três handlers sobre um `JdbcClient` observado, cada um
  numa `WorkUnit` com o nome da rota (como os autotestes das etapas 2 e 3, sem subir o Spring): a tabela inteira dá
  achado de linhas; uma consulta por item, de comandos (e de linhas); o filtro pelo período, nenhum.
- **O que o relatório mostra hoje**: 9 achados de escala, todos de **linhas** (nenhuma rota executa mais comandos com
  mais histórico): `GET /api/rules/suggestions`, `GET /api/review`, `GET /api/month/{period}`,
  `GET /api/transactions/search`, `GET /api/payees`, `GET /api/rules`, `GET /api/join-suggestions`, `GET /api/overview`
  e `POST /api/review/{id}` (de 146 para 938 linhas). Não crescem: `GET /api/transactions/{id}`,
  `GET /api/transactions/{id}/resolution` e `GET /api/transactions?from=&to=`. A busca pelo favorecido sem período
  traz todas as datas por definição (o `TransactionSearchFlowTest` o fixa): é candidata a exceção → #558.
- **Tempos** (Surefire): `ScaleFlowTest` 1,1 s e `ScaleManyFlowTest` 1,9 s no build completo (6,4 s rodando sozinho,
  com a subida da JVM), longe dos 60 s. Soma das classes `*FlowTest`: 132,6 s antes (58 classes, `mvn install` do back,
  na entrega) e 136,4 s depois (60 classes, `mvn -B clean install`; sem as duas novas, 133,5 s). 1454 testes; build
  completo de 4 min 41 s. `node tools/verificar.mjs` verde.
- **Pegadinha do ambiente** (nuvem): o Maven guardou no `~/.m2` a falha de download do Surefire 3.5.6 pelo proxy
  (`*.lastUpdated`); apagar os `.lastUpdated` e baixar os jars com o `curl` resolveu.
- **Chave em falha** (feito localmente, revertido): o `ScaleManyFlowTest` e o `ScaleFlowTest` reprovam, com os
  achados `[Escala]` (e os dos outros sensores).
- **Achados do `/code-review`**: as unidades drenadas perdidas se uma medida reprova (agora voltam num `finally`), o
  `String.format` do id sem `Locale.ROOT`, o modelo que aceitaria dia 29 a 31 ou um dia diferente em UTC e no fuso do
  Cofre (agora recusa), as duas escritas do relatório (a tabela entra antes dos achados) e a conferência das rotas que
  só os achados faziam (a tabela também) → resolvidos aqui. A medida que não roda (só uma classe, ou a outra reprovou)
  passava calada: a seção agora aparece já na primeira, dizendo que falta a outra → resolvido aqui; no modo falha, a
  falta da segunda não reprova sozinha (a classe que reprovou já reprova o build) → descartado. Ficam: a unidade dos
  executores dos eventos que a rota dispara não conta na medida → descartado (o contrato mede a unidade da rota; a do
  executor tem os outros sensores, e neste fluxo o CNPJ e o email estão desligados); as rotas sem período (Favorecidos,
  Regras, junções, A fazer) crescem por definição e viram achado → #558 (é ela que decide as exceções e os orçamentos);
  o `FakePluggy` e o relógio estáticos divididos pelas duas classes → descartado (as classes rodam em sequência, como
  as do `SourcesFlowTest`).
- **Pendências**: nenhuma além das acima.
