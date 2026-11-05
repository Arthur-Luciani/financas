# Eventos de domínio: o CNPJ e os pedidos do email por evento, sem varredura

Issue: [#421](https://github.com/Arthur-Luciani/financas/issues/421). Decisões: [ADR-0045](../adr/0045-eventos-de-dominio.md)
(substitui o [ADR-0043](../adr/0043-trabalho-em-segundo-plano-por-evento.md)). Processo: [`processo.md`](processo.md), itens
4 (contrato e entrega) e 7 (o Piloto).

Hoje o histórico avisa "lote gravado" (`BatchRecorded`) e os dois trabalhadores, o do CNPJ e o dos pedidos, ignoram o aviso,
varrem o banco (`findAll()`) e trabalham em rodadas com teto. Depois desta entrega, a entidade dispara um evento com os dados
do que aconteceu (`PayeeDocumentAdded`, `ExpenseRecorded`, `OrderFound`, `EmailSinceMovedBack`), o repositório que grava o
publica, o registro do Spring Modulith o guarda na mesma transação e o entrega depois do commit a um listener fino, que chama
um caso de uso por item. A falha da fonte fica como publicação com falha e volta por um despertador com espera. O "buscar de
novo" de um pedido chama o caso de uso direto pela API, e a tela Sistema mostra o que parou. As etapas andam na branch
`entrega/421-eventos-de-dominio`.

**Decidido no preparar** (comentário na issue): eventos de domínio no lugar da fila no banco que a issue propunha; a interface
`DomainEvent`, a lista de eventos na entidade e o evento concreto adicionado pelo método que muda o estado; o `equals` sem a
lista; o repositório que grava publica, com o id preenchido depois do `save`; a publicação só com transação ativa e a entrega
só depois do commit; o núcleo do Spring Modulith com um repositório de publicações próprio para o SQLite (o módulo JDBC dele
recusa o SQLite); a transação continua no caso de uso; listener fino chamando caso de uso; comando (o "buscar de novo") não é
evento; os quatro eventos; despertador com espera (1 min, 5 min, 30 min, 2 h e depois a cada 12 h): a fonte fora nunca
para a publicação, o erro do próprio item para em 5 falhas, e com o app desligado a espera não corre (recomeça na subida);
`equals` e `hashCode` em toda classe do domínio; regras do ArchUnit para o uso certo das peças novas; tarefa única na
atualização; "buscar de novo" na transação e "Em segundo plano" na tela Sistema; só a etapa 1 com revisão.

**Fora do escopo:** a fonte que corrige o valor ou a data de um gasto já buscado (`FactRevised`: o resultado antigo fica, como
hoje; issue à parte se fizer falta); evento para editar o `email.properties` à mão (só a tela Sistema publica); outros
trabalhos em segundo plano; os `BatchClosing` (classificação, saldo de abertura, marca de revisão), que ficam síncronos dentro
do lote; o `SyncScheduler` do Pluggy; `deploy/` e `installer/`.

**Nenhuma etapa fala com o Gmail, o Ollama, a BrasilAPI nem o Pluggy de verdade**: `FakeMailbox`, `FakeOllama`, a URL fechada
da BrasilAPI (ou o `HttpServer` do JDK onde o fluxo precisa de resposta) e o `FlowTest` como estão. Teste nenhum depende de
relógio: o despertador recebe o agendador e o relógio de fora.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [A base: eventos de domínio e o registro de publicações no SQLite](#1-a-base-eventos-de-domínio-e-o-registro-de-publicações-no-sqlite) | sim |
| 2 | [O CNPJ por evento](#2-o-cnpj-por-evento) | não |
| 3 | [Os pedidos do email por evento](#3-os-pedidos-do-email-por-evento) | não |
| 4 | [O "buscar de novo" e a seção Em segundo plano](#4-o-buscar-de-novo-e-a-seção-em-segundo-plano) | não |

## 1. A base: eventos de domínio e o registro de publicações no SQLite

**Revisar:** sim — decidido com o usuário: é a prova de que o núcleo do Spring Modulith funciona com o SQLite e fixa o padrão
que as etapas 2 e 3 copiam.

### Objetivo
O Cofre ganha o mecanismo de eventos de domínio: a interface base, o publicador que só publica com transação, o registro de
publicações do Spring Modulith gravando no SQLite, a entrega depois do commit num executor de uma thread por trabalho e o
despertador que reenvia o que falhou. O ArchUnit passa a guardar o uso certo dessas peças, e toda classe do domínio passa a
ter `equals` e `hashCode`. Nada muda para quem usa: nenhum evento de verdade ainda é disparado (os testes usam um evento de
teste).

### Onde mexe
- `back/pom.xml`: o BOM `org.springframework.modulith:spring-modulith-bom` 2.1.2 em `dependencyManagement`;
  `spring-modulith-events-core`, `spring-modulith-events-api` e `spring-modulith-events-jackson` (sem
  `spring-modulith-events-jdbc` nem `spring-modulith-starter-*`, que puxariam o JDBC).
- `back/src/main/java/dev/financas/history/domain/DomainEvent.java` (novo, Java puro): `DomainEvent withAggregateId(long id)`.
  Fica em `history`, que todos os contextos podem usar e que não depende de nenhum.
- `back/src/main/java/dev/financas/history/domain/Raises.java` (novo, Java puro), ou nome equivalente: o contrato da entidade
  com eventos (`List<DomainEvent> events()`), que o repositório usa para recolher.
- `back/src/main/java/dev/financas/history/application/DomainEventPublisher.java` (novo, port): `void publish(DomainEvent event)`
  e `void publishAll(Raises entity, long aggregateId)` (preenche o id e publica cada evento da entidade).
- `back/src/main/java/dev/financas/history/application/SourceUnavailableException.java` (novo): a falha da fonte (Gmail,
  Ollama, BrasilAPI fora), com o motivo. Os casos de uso das etapas 2 e 3 lançam uma subclasse dela; qualquer outra exceção
  do listener é erro do item.
- `back/src/main/java/dev/financas/boot/infra/events/` (novo):
  - `SpringDomainEventPublisher`: implementa o port sobre o `ApplicationEventPublisher`; sem transação ativa
    (`TransactionSynchronizationManager.isActualTransactionActive()`), lança `IllegalStateException` com a mensagem
    "Evento publicado fora de uma transação: …".
  - `SqliteEventPublicationRepository`: implementa `org.springframework.modulith.events.core.EventPublicationRepository`
    sobre a tabela `event_publication`, pelo `JdbcClient` (o mesmo estilo dos outros `Jdbc*Repository`); o id (UUID) em
    `TEXT`, as datas em texto ISO, como no resto do banco. Implementa os métodos obrigatórios e os de estado
    (`markProcessing`, `markFailed`, `markResubmitted`, `findFailedPublications`, `findByStatus`, `countByStatus`,
    `findCompletedPublications`).
  - `EventExecutors`: um executor de uma thread por trabalho, com nome (`eventos-cnpj`, `eventos-pedidos`), daemon, e o
    desligamento no `@PreDestroy`, com `@EnableAsync` (o Cofre ainda não liga o `@Async`). Nesta etapa só o executor e o
    nome; os trabalhos o usam nas etapas 2 e 3. As duas threads substituem as de hoje (`consulta-cnpj` e `busca-pedidos`,
    que saem com os workers).
  - `EventRetry`: o despertador. Quando o listener falha, classifica a falha pela exceção: `SourceUnavailableException` (ou
    causa dela) é **fonte fora**, o resto é **erro do item**. Grava na publicação a contagem do tipo (`source_failures` ou
    `item_failures`), o `last_error` e o `next_retry_at` = agora + a espera da vez (1 min, 5 min, 30 min, 2 h e depois 12 h,
    pela contagem do tipo). Fonte fora nunca para; o erro do item, na 5ª falha, deixa a publicação parada (sem
    `next_retry_at`). Quando uma
    publicação de um listener dá certo, as desse mesmo listener que esperavam por fonte fora são reenviadas na hora (a
    fonte voltou; sem isso, uma delas poderia esperar até 12 h). Mantém **um**
    agendamento pendente (`TaskScheduler.schedule`), no `next_retry_at` mais cedo; ao disparar, reenvia as vencidas e
    reagenda. Na subida (`ApplicationReadyEvent`): as publicações incompletas que nunca falharam (o app caiu antes ou
    durante o listener) são reenviadas na hora; as que esperavam reenvio ganham `next_retry_at` = subida + a espera da vez
    (o tempo com o app desligado não conta). Recebe o agendador e o `Clock` no construtor de teste.
- `back/src/main/resources/db/cofre/V17__eventos_de_dominio.sql` (nova): a tabela `event_publication` com as colunas do esquema
  v2 do Modulith (`id`, `listener_id`, `event_type`, `serialized_event`, `publication_date`, `completion_date`, `status`,
  `completion_attempts`, `last_resubmission_date`), mais `last_error TEXT` (o motivo da última falha, para a tela da etapa
  4), `source_failures INTEGER NOT NULL DEFAULT 0`, `item_failures INTEGER NOT NULL DEFAULT 0` e `next_retry_at TEXT`; os índices por `completion_date` e por `status`; e a tabela `one_time_task (name TEXT PRIMARY KEY, done_at TEXT NOT
  NULL)` para as tarefas únicas das etapas 2 e 3. O comentário do topo diz o porquê (#421, ADR-0045).
- `back/src/main/resources/cofre.yml`: `spring.modulith.events.republish-outstanding-events-on-restart: false` (a subida é
  do `EventRetry`, que respeita a espera) e
  `spring.modulith.events.completion-mode` conforme o "Decidido" (abaixo), com o comentário.
- `back/src/test/java/dev/financas/boot/support/FlowTest.java`: nada muda nas propriedades; se o registro precisar de
  propriedade nos testes, entra aqui e no `PropertyContext`.
- Testes:
  - domínio: `DomainEvent` não tem lógica; o teste do contrato de `equals` sem eventos entra na etapa 2, com a primeira
    entidade;
  - `SqliteEventPublicationRepositoryTest` (banco-modelo do `FlowTest`, sem HTTP): criar, achar incompleta, marcar
    processando, concluída, falha (com `last_error`), reenviada, contar por estado, apagar concluídas;
  - `DomainEventsFlowTest` (novo, `FlowTest`): um evento de teste (`TestEvent`) e um listener de teste no próprio teste,
    com os quatro casos dos Comportamentos;
  - `EventRetryTest` (sem relógio): as esperas, o limite de 5, um só agendamento pendente;
  - `ArchitectureTest`, regras novas (nenhuma existente é desligada):
    1. toda classe que implementa `DomainEvent` é record e fica em `..domain..`;
    2. só classes cujo nome termina em `Repository` (em `..application..` ou `..infra..`) dependem do `DomainEventPublisher`;
       nenhum `*UseCase`, nada de `..web..` nem de `..domain..`;
    3. `org.springframework.context.ApplicationEventPublisher` e `org.springframework.modulith..` só em
       `dev.financas.boot.infra.events..`;
    4. método com parâmetro `DomainEvent` anotado com `@EventListener` ou `@TransactionalEventListener` fica numa classe de
       `..infra..`, é `@TransactionalEventListener` (nunca `@EventListener` puro, que roda antes do commit) e também
       `@Async` com um executor nomeado (o `value` não vazio);
    5. a classe que tem esse método não depende de nenhuma classe cujo nome termina em `Repository` (o listener chama caso
       de uso, não grava);
    6. toda classe que implementa `Raises` fica em `..domain..` e declara `equals` e `hashCode`;
    7. toda classe de `..domain..` que não é record, enum, interface, anotação, exceção nem utilitária (todos os construtores
       privados e nenhum campo de instância) declara `equals` e `hashCode`;
  - cada regra nova tem um caso que a viola, em classes de teste fora de `dev.financas` (por exemplo
    `archfixtures.eventos`), e um teste que confere que a regra reprova esse caso;
  - os testes de `equals` das cinco classes abaixo.
- `equals` e `hashCode` (pelos campos que dão a identidade do valor) nas classes do domínio que hoje não têm e não são
  utilitárias: `ledger/domain/account/ChartOfAccounts`, `insights/domain/coverage/MonthCoverage`,
  `classification/domain/guess/CategoryGuesses`, `classification/domain/classifier/Classifier` e
  `classification/domain/payee/Payees` (conferidas no dia do preparar; se a regra 7 achar outra, ela entra também).
- `CLAUDE.md`, "Regras", Domínio: "Toda classe do domínio implementa `equals` e `hashCode`" e "Eventos de domínio nascem na
  entidade e são publicados pelo repositório (ADR-0045)"; a tabela "Onde está cada coisa" não muda.
- Docs: o ADR-0045 vira `aceito`; o ADR-0043 vira `substituido` com `substituido-por: [45]` e a frase no Status;
  `docs/adr/README.md` com os dois status; `docs/dominio.md` (a seção do trabalho em segundo plano ganha o parágrafo dos
  eventos de domínio e a linha da V17 na tabela das migrações).

Não mexe: o `BatchRecorded`, o `CompanyWorker`, o `OrderSearchWorker` e os casos de uso deles (saem nas etapas 2 e 3);
nenhuma entidade de `ledger` nem de `classification`; o front.

### Comportamentos
`DomainEventsFlowTest`, com o `TestEvent` publicado pelo `DomainEventPublisher` dentro de um `@Transactional` de teste
(`TransactionTemplate`):
- **commit:** depois do commit, o listener recebe o `TestEvent` com os dados que foram publicados, numa thread do executor de
  teste, e a publicação fica concluída;
- **rollback:** a transação que publica lança exceção depois de publicar; não há linha em `event_publication` e o listener
  nunca é chamado;
- **falha do listener:** o listener lança exceção; a publicação fica com falha, `completion_attempts` 1 e o `last_error` com
  a mensagem; o reenvio (pelo `EventRetry`, com o relógio do teste avançado) entrega de novo e, com o listener bom, conclui;
- **queda:** a publicação gravada e não concluída (inserida pelo teste como o app caído a deixaria) é entregue quando o
  contexto sobe (`republish-outstanding-events-on-restart`);
- **sem transação:** `publish` fora de transação lança `IllegalStateException`.

`EventRetryTest` (sem relógio):
- erro do item: as falhas 1 a 4 agendam em 1 min, 5 min, 30 min e 2 h; a 5ª deixa a publicação parada, sem agendamento;
- fonte fora: 1 min, 5 min, 30 min, 2 h, 12 h, 12 h, 12 h…, e a publicação nunca para (10 falhas seguidas, ainda agendada);
- duas publicações com falha deixam um só agendamento, o mais cedo;
- a fonte volta: uma publicação nova do mesmo listener dá certo, e as que esperavam por fonte fora são reenviadas na hora;
- a subida: a que esperava 2 h (falhou 1 h antes de o app cair) passa a esperar 2 h contadas da subida; a que nunca falhou e
  ficou incompleta é reenviada na hora; a parada continua parada.

`ArchitectureTest`: as regras passam no código de hoje, e cada uma reprova o caso de teste dela. O `equals` das cinco classes:
dois valores montados com as mesmas entradas são iguais, e com uma entrada diferente não.

### Decidido
- O núcleo do Modulith com repositório próprio, não o módulo JDBC: o `DatabaseType` dele é um enum fechado que lança
  `Unsupported database type` para o SQLite; o `EventPublicationRepository` é a interface pública que os módulos JDBC, JPA e
  Mongo implementam.
- `DomainEvent` em `history.domain` e o port em `history.application`: todos podem usar `history`, e o ArchUnit não muda.
  A implementação fica em `boot/infra/events`, que monta tudo.
- O id preenchido depois do `save` (`withAggregateId`): a entidade nova nasce sem id, e o listener precisa dele.
- Os listeners das etapas 2 e 3 usam `@TransactionalEventListener` (fase `AFTER_COMMIT`), `@Async` com o executor do
  trabalho e `@Transactional(propagation = REQUIRES_NEW)`, em vez do `@ApplicationModuleListener` (que usa o executor
  padrão): é o que dá uma thread por trabalho.
- `completion-mode`: o padrão do Modulith (marca a publicação concluída), não apagar nem arquivar; as concluídas com mais de
  30 dias são apagadas pela própria `EventRetry` ao reagendar (sem agendador periódico novo).
- O evento serializado em JSON pelo `spring-modulith-events-jackson` (o Jackson do Boot).
- A espera conta pelas falhas da publicação, por tipo (`source_failures`, `item_failures`), não por uma pausa da fila
  inteira: cada publicação é um item. O `completion_attempts` do Modulith fica como ele o mantém, sem uso nosso.
- A fonte fora nunca para a publicação (decidido com o usuário): uma queda longa se resolve sozinha quando a fonte volta.
- Com o app desligado a espera não corre, e a da vez recomeça na subida (decidido com o usuário): não precisa gravar nada no
  desligamento, e vale igual quando o app cai sem aviso. Por isso o `republish-outstanding-events-on-restart` fica desligado
  e a subida é do `EventRetry`.
- Threads: uma por trabalho, como hoje, e nenhuma para o despertador, que agenda no agendador do Spring que o `@Scheduled`
  já usa (o reenvio só põe a publicação na fila do executor do trabalho). O executor padrão de `@Async` do Spring não é
  usado: listener sem executor nomeado é reprovado pelo ArchUnit (regra 4).
- As regras do ArchUnit reconhecem o caso de uso e o repositório pelo nome (`*UseCase`, `*Repository`), que é a convenção do
  código de hoje.

### Parar se
- O `spring-modulith-bom` 2.1.2 não for compatível com o Spring Boot 4.1 do `pom.xml` (versões em conflito, falha ao subir o
  contexto): pare com o erro, sem trocar a versão do Boot.
- O núcleo do Modulith exigir o módulo JDBC (ou outro store) mesmo com um `EventPublicationRepository` próprio, ou não
  tiver como registrar o listener com `@TransactionalEventListener` e executor próprio: pare e descreva; a saída seria a
  opção sem Modulith (a mesma tabela, com código nosso), que é decisão do usuário.
- O registro não chamar `markFailed` e `markResubmitted` do repositório, ou o `EventRetry` não tiver como saber a exceção
  que fez o listener falhar (sem isso não há os dois tipos de falha): pare em vez de contar em outro lugar.
- O `equals` novo de uma das cinco classes mudar um comportamento (algum código comparando por identidade de propósito, um
  `Set` ou `Map` delas que passaria a juntar valores): pare e descreva.
- Uma regra do ArchUnit reprovar código de hoje que não é desta etapa (fora as cinco classes do `equals`): pare em vez de
  afrouxar a regra.
- A publicação na mesma transação brigar com o SQLite (`SQLITE_BUSY` no commit com o listener gravando, mesmo com o
  `busy_timeout` e o `BEGIN IMMEDIATE` do `DataSourceConfig`).
- Algum caso dos Comportamentos só passar com `Thread.sleep` fixo no teste (use espera por condição, como o
  `CompanyWorkerFlowTest`; se não der, pare).

### Pronto quando
- `cd back && mvn install` verde (ArchUnit, `NullableDaApiTest`, os testes acima).
- `node tools/verificar.mjs` sem apontamentos (ADR-0045 aceito, ADR-0043 substituído, índice).
- O `ArchitectureTest` tem as sete regras novas, e o teste de cada uma reprova o caso que a viola.
- O app sobe com o banco de dev (`java -jar back/target/financas.jar`), a V17 aplicada, e o log não mostra erro do Modulith.

### Handoff
**Feito:** o BOM e o núcleo do Spring Modulith 2.1.2 (resolvem com o Boot 4.1.2, sem o módulo JDBC); V17 (`event_publication`, `one_time_task`); `DomainEvent`, `Raises`, `DomainEventPublisher`, `SourceUnavailableException`; `SpringDomainEventPublisher`, `SqliteEventPublicationRepository`, `EventExecutors`, `EventRetry`; `equals`/`hashCode` em `ChartOfAccounts`, `MonthCoverage`, `CategoryGuesses`, `Classifier` e `Payees`; as sete regras do ArchUnit, cada uma com o caso que a viola (`archfixtures.eventos`, `ArchitectureEventsRulesTest`); ADR-0045 aceito, ADR-0043 substituído; `CLAUDE.md` e `docs/dominio.md`.
**Decisões:** a regra 7 olha só as classes de primeiro nível (resposta do usuário na parada): builder e acumulador aninhados e mutáveis (`DemoLife$Generator`, `MigrationReport$Builder`, `Rule$Conditions$Builder`, `AccountActivity$Curve`, `MonthSummary$Groups`, `Trends$CategoryAcc`, `Trends$PayeeAcc`) não são valor do domínio. A falha do listener chega ao `EventRetry` pelo `AsyncUncaughtExceptionHandler`: o Modulith chama `markFailed(UUID)` sem a exceção, e a publicação é achada por uma `ThreadLocal` na mesma thread.
**Pegadinhas:** na subida, a espera da vez usa o maior entre as contagens de fonte e de item (a tabela não guarda o tipo da última falha). O Error Prone reprova `hashCode()` ignorado e campo sem uso também nas fixtures de teste.
**Achados do `/code-review`:** → resolvida aqui: o reenvio que falha deixava a publicação sem hora (agora tenta em 1 min); a limpeza das concluídas só rodava no `fire()` (agora também na subida); `fire()` sem `finally` perdia o reagendamento; `markCompleted` sem `completion_date IS NULL` disparava o callback duas vezes; o `ThreadLocal` velho é limpo em `markCompleted`. → descartada: `start()` reenviar publicação em andamento na subida (no máximo uma chamada duplicada, e o caso de uso relê o estado; a etapa 2 revê com o bootstrap real); `applicationTaskExecutor` (o código não usa `@Async` nem async do MVC fora destes executores); `@EnableScheduling` repetido (inofensivo); nome do `@Async` sem validação (o primeiro listener, na etapa 2, falha no teste de fluxo); `publishAll` republicar (as entidades são imutáveis e o repositório publica uma vez por `save`); espera da subida pelo maior contagem (pegadinha acima, aceita).
**Testes de `equals`:** `EqualsDoDominioTest` (as cinco classes: mesmas entradas iguais e com o mesmo `hashCode`, entrada diferente não). O `CategoryGuesses.Group` (aninhado, de uma das cinco) também ganhou `equals`/`hashCode`, porque o `equals` do pai compara os grupos. Nenhum `Set` ou `Map` dessas classes passou a juntar valores (nenhuma delas é chave nem elemento de coleção no código). `mvn install` (1326 testes + os novos), `node tools/verificar.mjs` e a subida do app com a V17 rodaram verdes. O `Thread.sleep(300)` do teste de rollback só afirma que nada aconteceu; os casos positivos esperam por condição. A parte do `equals` da regra 6 (`Raises`) é a mesma condição da regra 7, coberta pelo caso da 7. → resolvida aqui.
**Pendências:** nenhuma nova.

## 2. O CNPJ por evento

**Revisar:** não — segue o padrão da etapa 1, e o comportamento visível é o de hoje (a empresa aparece no favorecido).

### Objetivo
O favorecido que ganha um CNPJ (pela sincronização, pela tela ou ao juntar) dispara `PayeeDocumentAdded`, e o CNPJ é
consultado na BrasilAPI por esse evento. Sai o `CompanyWorker`, a rodada e a leitura de todos os favorecidos.

### Onde mexe
- `classification/domain/payee/PayeeDocumentAdded.java` (novo): `record PayeeDocumentAdded(@Nullable Long payeeId, String
  cnpj) implements DomainEvent`.
- `classification/domain/payee/Payee.java`: o componente `List<DomainEvent> events` (vazio por padrão; os construtores de hoje
  ficam e passam a lista vazia); `equals` e `hashCode` sem `events`; `createFor` e `withIdentifier` adicionam
  `PayeeDocumentAdded` quando o identificador é um CNPJ completo (`PayeeIdentifier.companyBase()` presente) que o favorecido
  não tinha; `merge` adiciona o evento para cada CNPJ que o outro trazia e este não tinha. `withId`, `withStamp` e
  `withNickname` carregam a lista. Implementa o `Raises` da etapa 1.
- `classification/application/payee/RecordingPayeeRepository.java`: depois do `save`, `events.publishAll(payee, saved.id())`
  com os eventos do favorecido que chegou; o devolvido vem sem eventos.
- `classification/infra/payee/TrackedPayees.java`: o desfazer restaura sem eventos (a fotografia vem sem a lista) e não
  publica.
- `classification/application/company/ConsultCompanyUseCase.java` (novo, no lugar do `ConsultCompaniesUseCase`):
  `execute(String cnpj)`: com resposta guardada, ou sem nenhum favorecido com esse CNPJ, não faz nada; senão consulta; "achou"
  e "não existe" são gravados como hoje; "indisponível" lança `CompanyRegistryUnavailable`, subclasse de `SourceUnavailableException` (fonte fora: a publicação
  espera e não para).
  Sai a rodada, o `Round`, o `MAX_PER_ROUND` e o `payees.findAll()`.
- `PayeeRepository` ganha `boolean existsWithIdentifier(PayeeIdentifier)` (ou consulta equivalente) para a conferência, sem
  `findAll()`.
- `classification/infra/company/ConsultCompanyOnDocumentAdded.java` (novo, no lugar do `CompanyWorker`): o listener fino,
  no executor `eventos-cnpj`, chama `ConsultCompanyUseCase.execute(event.cnpj())`; respeita a pausa `cofre.cnpj.pause` entre
  consultas (a que a rodada respeitava); desligado por `cofre.cnpj.enabled=false`.
- `classification/infra/company/CompanyBootstrap.java` (novo): a tarefa única `cnpj-pendentes` (tabela `one_time_task`): na
  primeira subida (`ApplicationReadyEvent`), numa transação, publica `PayeeDocumentAdded` para cada identificador
  `DOCUMENT` de 14 dígitos sem linha em `company` (consulta SQL direta, uma vez) e grava a tarefa como feita.
- Saem `CompanyWorker`, `ConsultCompaniesUseCase` e os testes `CompanyWorkerTest` e `CompanyWorkerFlowTest` (os casos
  passam para o fluxo novo).
- Testes:
  - domínio (TDD): `PayeeEventsTest`: `createFor` com CNPJ dispara um evento; com CPF ou nome, nenhum; `withIdentifier` com
    CNPJ novo dispara, com um que já tinha, não; `merge` dispara pelos CNPJs que vieram do outro; dois favorecidos iguais
    com listas de eventos diferentes são `equals`;
  - um teste que confere, para toda entidade que implementa `Raises`, que `equals` ignora `events` (por reflexão sobre os
    records do pacote `dev.financas`);
  - `CompanyEventFlowTest` (novo, `FlowTest`, com o cliente da BrasilAPI apontado para um `HttpServer` do JDK no teste):
    os Comportamentos abaixo.
- Docs: `docs/dominio.md` (o parágrafo da consulta de CNPJ: o evento, sem rodada); `docs/adr/0041-consulta-de-cnpj.md`
  ganha no Status a frase de que o gatilho agora é o ADR-0045 (o `substituido-por` passa a `[43, 45]`).

Não mexe: o `CompanyRegistry` e o cliente da BrasilAPI; o `CompanyNames` e o palpite pelo ramo; a tela.

### Comportamentos
Fluxos:
- a sincronização traz um Pix para um CNPJ novo: o favorecido é criado, e o CNPJ é consultado e gravado depois do commit;
  o favorecido mostra o nome da empresa;
- a pessoa adiciona um CNPJ a um favorecido pela tela: mesma consulta, um evento só;
- juntar dois favorecidos, com o CNPJ já consultado: nenhuma consulta nova à BrasilAPI (o caso de uso vê a resposta
  guardada);
- a BrasilAPI responde 503: a publicação fica esperando (fonte fora, não para), e com a BrasilAPI de volta o reenvio grava a
  empresa;
- o lote que cria o favorecido falha: não há publicação nem consulta;
- desfazer a criação do favorecido não consulta nada;
- a tarefa única publica para o CNPJ pendente de antes da atualização e não roda de novo na segunda subida.

### Decidido
- O evento vale para qualquer CNPJ completo novo no favorecido, e quem decide se consulta é o caso de uso (resposta guardada,
  ainda em algum favorecido): o evento diz o que aconteceu, não o que fazer.
- O `merge` dispara pelos CNPJs que entraram no favorecido que ficou: é o mesmo fato, "ganhou um CNPJ".
- Sem chave estrangeira entre evento e favorecido: o evento leva o CNPJ, e o caso de uso relê.

### Parar se
- Mudar o `Payee` (o componente `events`) quebrar a leitura das fotografias do histórico já gravadas (o JSON antigo sem
  `events`): pare em vez de migrar o histórico.
- O ArchUnit reprovar `classification.infra` usando o executor de `boot.infra.events` (a saída seria um port do executor em
  `history.application`; se precisar, faça assim e diga no handoff; se nem isso couber, pare).
- O teste de `equals` por reflexão achar outra entidade com `events` que não seja o `Payee` (não deveria haver nesta etapa).

### Pronto quando
- `cd back && mvn install` verde, sem `CompanyWorker` nem `ConsultCompaniesUseCase` em `back/src`.
- `grep -rn "findAll" back/src/main/java/dev/financas/classification/application/company` sem resultado.
- `node tools/verificar.mjs` sem apontamentos.

### Handoff
**Feito:** `PayeeDocumentAdded`; `Payee` com `events` (implementa `Raises`; `equals`/`hashCode` sem a lista; `createFor(Collection)` novo, usado também pelo rascunho do `Payees` e pela demonstração); `createFor`, `withIdentifier` e `merge` levantam o evento uma vez por CNPJ completo novo; `RecordingPayeeRepository` publica depois do `save`; `PayeeRepository.existsWithIdentifier`; `ConsultCompanyUseCase` + `CompanyRegistryUnavailable` (fonte fora); listener `ConsultCompanyOnDocumentAdded` (`eventos-cnpj`); tarefa única `cnpj-pendentes` (`PendingCompaniesRepository` + `CompanyBootstrap`). Saíram `CompanyWorker`, `ConsultCompaniesUseCase` e os três testes antigos. Testes: `PayeeEventsTest`, `EntidadesComEventosTest`, `CompanyEventFlowTest`. Docs: `dominio.md`, `operacao.md`, ADR-0041, `cofre.yml`.
**Decisões:** o listener não leva `@Transactional(REQUIRES_NEW)` (o plano previa): a consulta à rede dentro de uma transação de escrita seguraria o lock do SQLite, e a gravação da resposta é uma só; o Modulith completa a publicação igual (provado no `CompanyEventFlowTest`). A pausa entre consultas continua no `BrasilApiClient` (o listener não a repete). O teste de fluxo usa o `CompanyRegistry` falso (`@Primary`) em vez de um `HttpServer` do JDK: o cliente da BrasilAPI já tem teste próprio. O teste de `equals` por reflexão confere que toda `Raises` é record do domínio com `equals`/`hashCode` declarados; o comportamento do `Payee` está no `PayeeEventsTest`. A tarefa única é um repositório (`PendingCompaniesRepository`) porque só repositório publica evento (ArchUnit); a SQL do pendente fica nele.
**Pegadinhas:** `CompanyEventFlowTest` mora em `boot.infra.events` porque chama `EventRetry.fire()` (pacote fechado). O `FakeRegistry` é compartilhado entre os métodos: assertar com `containsOnlyOnce`, não `containsExactly`. O `Payee` carregado do banco nasce sem eventos; só quem chama `createFor`/`withIdentifier`/`merge` os levanta, e o desfazer (que usa o `JdbcPayeeRepository`) não publica. `new Payee(null, ids, nick)` não levanta evento: use `createFor`.
**Achados do `/code-review`:** → resolvida aqui: `consulted()` lia a tabela inteira a cada evento (agora `CompanyEntryRepository.exists`); `java.util.Collection` sem import. → descartada: SQLITE_BUSY sem o `ready` do worker antigo (o `busy_timeout` e o `BEGIN IMMEDIATE` do `DataSourceConfig` valem, e o worker antigo gravava a resposta igual, depois de cada lote); `merge` levantar evento para CNPJ já consultado (decidido no plano: o evento diz o que aconteceu, o caso de uso vê a resposta guardada); publicar fora de transação depois do `save` (decisão da etapa 1: o publicador recusa; todo `save` de favorecido já roda em caso de uso `@Transactional`); `GLOB` da tarefa única duplicar `companyBase()` (consulta de uma vez só, sem chamada no domínio); bootstrap com `cnpj.enabled=false` (a tarefa só é reivindicada quando roda, então ligar depois a executa); `equals` sem `events` (decidido no ADR-0045).
**Pendências:** nenhuma nova. O `grep findAll` do "Pronto quando" acha `entries.findAll()` no `CompanyNames` (leitura das respostas guardadas, que o plano manda não mexer), não o dos favorecidos → descartada (o `payees.findAll()` saiu).

## 3. Os pedidos do email por evento

**Revisar:** não — decidido com o usuário: o padrão é o da etapa 1, e a busca de cada gasto é a de hoje.

### Objetivo
A transação que passa a ser gasto dispara `ExpenseRecorded`, e o pedido dela é buscado no email por esse evento; o
resultado que passa a "achou" dispara `OrderFound`, e o nome é dado por esse evento; o "desde" que recua dispara
`EmailSinceMovedBack`, e as saídas do período são buscadas. Saem o `OrderSearchWorker`, o `findAll()` da rodada, o
`BatchRecorded` e o aviso depois do commit do `ChangeRecorder`.

### Onde mexe
- `ledger/domain/transaction/ExpenseRecorded.java` (novo): `record ExpenseRecorded(@Nullable Long transactionId, LocalDate
  date, BigDecimal amount) implements DomainEvent` (o valor é o do fato, positivo).
- `ledger/domain/transaction/Transaction.java`:
  - o componente `List<DomainEvent> events` (vazio por padrão; os construtores e fábricas de hoje passam a lista vazia),
    `equals` e `hashCode` sem ele, implementa o `Raises`;
  - `boolean isConfirmedExpense()` (novo): alguma parte é `Nature.EXPENSE`, ou a contrapartida em "A classificar" cresce no
    positivo; e há um só fato não removido, confirmado (`POSTED`), numa conta acompanhada. É o critério de hoje do
    `OrderExpenses`, que passa para o domínio do livro (o `OrderExpenses` some);
  - cada método que muda a transação (`pending`, `classify`, `split`, `unclassify`, `release`, `join`, `separate`,
    `reviseFact`, `withFactsAsIn`) dispara `ExpenseRecorded` quando `isConfirmedExpense()` era falso antes e é verdadeiro
    depois (`pending`: antes é falso); `withTitle`, `withNote`, `withExtraordinary`, `withId` só carregam a lista.
- `ledger/application/transaction/RecordingTransactionRepository.java`: no `saveAll`, depois de gravar, publica os eventos de
  cada transação que chegou com o id da gravada correspondente; as devolvidas vêm sem eventos. O desfazer (`TrackedAggregate`
  das transações) restaura sem eventos e não publica.
- `classification/domain/order/OrderSearch.java` (novo): o resultado da busca de uma transação como entidade (`transactionId`,
  o `SearchOutcome`, `named`, `events`); `record(SearchOutcome)` dispara `OrderFound(transactionId, items, messageId)` quando
  o resultado passa a "achou"; `equals` sem `events`.
- `classification/application/order/OrderSearchRepository.java`: passa a gravar e ler `OrderSearch`
  (`findByTransactionId`, `findFoundByMessageId`, `save(OrderSearch)`); saem `searched()`, `found()`, `unnamed()` e `all()`.
  `JdbcOrderSearchRepository.save` publica os eventos da entidade (não há `Recording*` para ele: é fato externo, sem lote).
- `classification/application/order/SearchOrderUseCase.java` (novo, no lugar do `SearchOrdersUseCase`): `Result
  execute(long transactionId, boolean again)`: sem `email.properties`, não faz nada; relê a transação (não existe, não é
  `isConfirmedExpense()`, data antes do "desde": nada); com resultado guardado e sem `again`, nada; senão busca como hoje (a
  janela, o `ignorar`, o valor no texto, o modelo, `OrderMatching.match`) e desempata com os "achou" guardados do mesmo
  `Message-ID` (`findFoundByMessageId`, no lugar do `results.found()` inteiro). Caixa ou modelo fora lança
  `OrderSourceUnavailable`, subclasse de `SourceUnavailableException`, com o motivo (fonte fora: a publicação espera e não
  para). Sai o `MAX_PER_ROUND`, o `Round` e o
  `transactions.findAll()`.
- `classification/application/order/ApplyOrderNameUseCase.java` (novo, no lugar do `ApplyOrderNamesUseCase`):
  `execute(long transactionId)`: o resultado ainda é "achou" e não foi aplicado, a transação não tem nome dado pela pessoa:
  dá o nome num lote `ORDERS` e marca aplicado (`named_at`), como hoje, um por transação.
- `classification/domain/order/EmailSinceMovedBack.java` (novo) e a configuração do email: o "desde" vira um valor de domínio
  (`classification/domain/order/SearchWindow`, ou nome equivalente) com `moveTo(LocalDate)`, que dispara
  `EmailSinceMovedBack(before, after)` quando o "desde" novo é anterior ao de antes, ou quando antes não havia email
  configurado (`before` nulo). `EmailSettingsUseCase.save` passa a ser `@Transactional`, e o `EmailSettingsStore` publica o
  evento depois de gravar o arquivo.
- `classification/infra/order/` (novos, no lugar do `OrderSearchWorker`), todos no executor `eventos-pedidos` e desligados
  por `cofre.email.enabled=false`:
  - `SearchOrderOnExpenseRecorded`: `ExpenseRecorded` → `SearchOrderUseCase.execute(id, false)`;
  - `ApplyOrderNameOnOrderFound`: `OrderFound` → `ApplyOrderNameUseCase.execute(id)`;
  - `SearchOrdersOnSinceMovedBack`: `EmailSinceMovedBack` → as transações do período (`findByPeriod`, de `after` até o dia
    anterior a `before`, ou até hoje quando `before` é nulo) que são `isConfirmedExpense()` e não têm resultado, uma
    `execute(id, false)` por vez; se uma falha, a publicação falha e o reenvio refaz o período (as já buscadas são puladas).
- `classification/infra/order/OrderBootstrap.java` (novo): a tarefa única `pedidos-pendentes`: na primeira subida, com o
  email configurado, publica `ExpenseRecorded` para cada transação `isConfirmedExpense()` a partir do "desde" sem linha em
  `order_search` (uma consulta por período, uma vez) e grava a tarefa como feita; sem email configurado, grava como feita (o
  `EmailSinceMovedBack` com `before` nulo cobre quando configurar).
- `history/application/ChangeRecorder.java`: sai o `notifyAfterCommit` e o `ObjectProvider<BatchRecorded>`; o Javadoc perde o
  item do aviso. Sai `history/application/BatchRecorded.java`.
- `boot/infra/demo/` (`DemoOrders` e a semeadura): a demonstração continua dando nome aos dois gastos dos pedidos fictícios,
  agora pelos eventos.
- Saem `OrderSearchWorker`, `SearchOrdersUseCase`, `ApplyOrderNamesUseCase`, `OrderExpenses` e os testes
  `OrderSearchWorkerTest`, `OrderSearchWorkerFlowTest`, `BatchRecordedFlowTest` (os casos passam para os fluxos novos);
  `OrderSearchFlowTest` e `OrderNamesFlowTest` são adaptados.
- Testes:
  - domínio (TDD): `TransactionEventsTest`: a saída nova confirmada dispara um evento; a pendente de autorização
    (`PENDING`) não, e o `reviseFact` que a confirma dispara; a receita, a transferência e a entrada em "A classificar" não;
    a transferência classificada como gasto dispara; o gasto reclassificado de uma categoria para outra não; o pendente que a
    classificação automática põe em gasto, no mesmo lote, não dispara de novo; `equals` sem eventos. `OrderSearchTest`:
    "achou" dispara `OrderFound`, "nada" e "ambíguo" não, "achou" de novo com o mesmo pedido não. `SearchWindowTest`: recuar
    dispara, avançar não, configurar pela primeira vez dispara com `before` nulo;
  - propriedade (jqwik), em `TransactionEventsTest` ou ao lado: para qualquer sequência de classificar, separar e reverter,
    no máximo um `ExpenseRecorded` por passagem de "não é gasto" a "é gasto";
  - fluxos (`FlowTest`, `FakeMailbox`, `FakeOllama`): os Comportamentos abaixo.
- Docs: `docs/dominio.md` (o parágrafo da busca de pedidos: os eventos, sem rodada nem teto; a seção do trabalho em segundo
  plano sem o `BatchRecorded`); `docs/operacao.md` (o log por publicação no lugar do log por rodada, e o que fazer com o
  Gmail ou o Ollama fora); `docs/adr/0042-pedidos-do-email.md` e `0044-…` ganham no Status a frase de que o gatilho agora é o
  ADR-0045 (`substituido-por` de cada um passa a incluir 45); `docs/adr/README.md`.

Não mexe: a busca no Gmail (`GmailQuery`, a janela, o `ignorar`), o `OllamaOrderModel`, o `MailText`, o `AmountInText` e o
`OrderMatching`; os `BatchClosing`; o `SyncScheduler`; o front.

### Comportamentos
Fluxos:
- a sincronização traz um gasto de R$ 42,90 com um email que cita "42,90" e que o modelo diz ser pedido: depois do commit,
  o resultado é "achou" e a transação ganha o nome num lote `ORDERS`, que o Histórico desfaz;
- a sincronização traz 3 gastos: 3 publicações, 3 buscas, e nenhuma leitura de todas as transações (o fluxo confere que o
  `findAll()` do repositório de transações não é chamado, por um repositório espião no teste ou pelo log de SQL);
- o Pix pendente que é classificado como receita antes de a busca rodar: a busca roda, relê e não grava nada;
- a transferência corrigida para gasto: é buscada;
- o fato pendente de autorização não é buscado; quando a fonte o confirma, é;
- o Gmail fora (o `FakeMailbox` falhando) ou o Ollama fora (`down()`): a publicação fica esperando (fonte fora, não para),
  com o motivo no `last_error`; com a fonte de volta, o reenvio grava "achou" e o nome;
- o lote da sincronização falha: nenhuma publicação, nenhuma busca;
- a fonte apaga a transação antes da busca: a busca relê, não acha e não grava nada; o resultado guardado sai em cascata como
  hoje;
- o "desde" recuado pela tela Sistema: as saídas do período antes nunca buscadas são buscadas; as de depois do "desde"
  antigo, não de novo;
- o email configurado pela primeira vez pela tela: as saídas desde o "desde" são buscadas;
- desfazer o nome dado pelo pedido: o nome sai e não volta;
- a transação com nome dado pela pessoa nunca é renomeada;
- a tarefa única: com o email configurado, publica para os gastos nunca buscados de antes da atualização e não roda de novo.

### Decidido
- O critério "é gasto para a busca" vai para o domínio do livro (`isConfirmedExpense()`): é dele que nasce o evento, e o
  livro já deriva as naturezas das contas. O livro não sabe o que é pedido: o evento diz "passou a ser gasto".
- O `ExpenseRecorded` sai na passagem de "não é" a "é", não em toda mudança: o gasto reclassificado de uma categoria para
  outra não é buscado de novo.
- O `OrderFound` separa achar de dar o nome: a busca externa (que falha e volta) não refaz o lote do histórico, e vice-versa.
- O desempate entre transações pelo mesmo email continua (`OrderMatching.resolve`), lendo só os "achou" daquele
  `Message-ID`.
- O `EmailSinceMovedBack` vem só da tela Sistema; editar o arquivo à mão não publica (fora do escopo).
- O arquivo `email.properties` é gravado antes do commit da transação da tela: se o commit falhar depois de gravar o arquivo,
  o "desde" muda sem evento; a tela mostra o erro, e salvar de novo publica.

### Parar se
- Mudar a `Transaction` (o componente `events`) quebrar a leitura das fotografias do histórico já gravadas: pare em vez de
  migrar o histórico.
- O `isConfirmedExpense()` precisar de algo que o domínio do livro não tem (a conta acompanhada, por exemplo, se só
  `classification` souber): pare e descreva; não leve o critério para `classification` sem decisão.
- Algum `BatchClosing` depender do `BatchRecorded` ou do aviso depois do commit.
- A semeadura da demonstração falhar com `SQLITE_BUSY` pelos listeners gravando ao mesmo tempo: pare e descreva (o
  `CompanyWorker` de hoje só acordava depois da subida por isso).
- Um caso de fluxo só passar desligando um `BatchClosing` ou uma regra do ArchUnit.

### Pronto quando
- `cd back && mvn install` verde, sem `BatchRecorded`, `OrderSearchWorker`, `SearchOrdersUseCase`, `ApplyOrderNamesUseCase`
  nem `OrderExpenses` em `back/src`.
- `grep -rn "findAll" back/src/main/java/dev/financas/classification/application/order` sem resultado.
- `node tools/verificar.mjs` sem apontamentos.
- A demonstração (`java -jar back/target/financas.jar --spring.profiles.active=demo`) ainda dá nome aos dois gastos dos
  pedidos fictícios.

### Handoff
**Feito:** `ExpenseRecorded` e `Transaction` com `events` (implementa `Raises`; `equals`/`hashCode` sem a lista; construtor de sete componentes mantido; `isConfirmedExpense()` e `expenseAmount()` no domínio do livro; `pending`, `classify`, `split`, `unclassify`/`release`, `join`, `separate` e `reviseFact`/`withFactsAsIn` levantam o evento só na passagem de "não é gasto" a "é gasto confirmado"); `RecordingTransactionRepository` publica depois do `saveAll`; `OrderSearch` (resultado como entidade, `named`, `OrderFound`), `SearchWindow` e `EmailSinceMovedBack`; `OrderSearchRepository` por transação (`findByTransactionId`, `findFoundByMessageId`, `save` que publica, `markNamed`); `SearchOrderUseCase` (`execute(id, again)` devolve `Result`; `OrderSourceUnavailable` para Gmail ou Ollama fora), `ApplyOrderNameUseCase.execute(id)`, `SearchOrdersOfPeriodUseCase`; os três listeners (`SearchOrderOnExpenseRecorded`, `ApplyOrderNameOnOrderFound`, `SearchOrdersOnSinceMovedBack`, executor `eventos-pedidos`); tarefa única `pedidos-pendentes` (`PendingOrdersRepository` + `OrderBootstrap`). Saíram `BatchRecorded` (e o aviso do `ChangeRecorder`), `OrderSearchWorker`, `SearchOrdersUseCase`, `ApplyOrderNamesUseCase`, `OrderExpenses` e os testes `OrderSearchWorkerTest`, `OrderSearchWorkerFlowTest` e `BatchRecordedFlowTest`. Testes novos: `TransactionEventsTest`, `TransactionEventsPropertyTest` (jqwik), `OrderSearchTest`, `SearchWindowTest`, `OrderEventFlowTest`; `OrderSearchFlowTest` e `OrderNamesFlowTest` adaptados. Docs: `dominio.md`, `operacao.md`, `heuristicas.md`, ADR-0042 e ADR-0044 (o `substituido-por` inclui 45) e o índice.
**Decisões:** (1) o `EmailSinceMovedBack` é publicado pelo `SearchWindowRepository` (porta em `application`, `EmailSearchWindowRepository` em `infra`), e não pelo `EmailSettingsStore` como o plano dizia: a regra 2 do ArchUnit só deixa repositório publicar, e o `EmailSettingsStore` é gravação de arquivo. O `EmailSettingsUseCase.save` (agora `@Transactional`) lê a janela, grava o arquivo, lê de novo e publica `before.moveTo(now.since())`. (2) O `SearchOrderUseCase` não é `@Transactional`: a busca na rede fica fora da transação de escrita do SQLite, e só o desempate e a gravação entram numa (`TransactionOperations`); os listeners não levam `REQUIRES_NEW`, como na etapa 2. (3) Um lote `ORDERS` por transação (o texto é "Pedidos do email: nome de 1 transação"), no lugar de um por rodada. (4) O modelo não é mais cacheado por email entre gastos (não há rodada): dois gastos que citam o mesmo email o leem duas vezes. (5) `OrderSearchRepository` perdeu `searched()`, `found()`, `unnamed()`, `all()`, `Row` e `Kind`; os testes leem por `findByTransactionId`.
**Pegadinhas:** `FlowTest` desliga `cofre.email.enabled`, então só o `OrderEventFlowTest` (que religa) vê os listeners; ele fica em `boot.infra.events` por causa do `EventRetry.fire()`. O estado do banco é compartilhado entre os métodos dele (gastos de outros testes sem resultado entram no período do `EmailSinceMovedBack`), então ele confere o `searched_at` do gasto de depois do "desde" em vez de contar buscas. Na demonstração a semeadura já publica `ExpenseRecorded` antes do `ApplicationReadyEvent`, e a tarefa `pedidos-pendentes` publica de novo os 246 gastos; a segunda busca é pulada (`SKIPPED`) e não houve `SQLITE_BUSY`. A demonstração deu nome aos dois gastos dos pedidos fictícios.
**Achados do `/code-review`:** → resolvida aqui: o Javadoc do record `Transaction` tinha o parágrafo dos eventos no meio dos `@param`; o `SearchOrdersOfPeriodUseCase.execute` devolvia uma contagem enganosa (agora `void`); o Javadoc do `EmailSettingsUseCase.save` dizia que "salvar de novo publica", mas salvar o mesmo valor não publica (agora diz que é preciso recuar o "desde" de novo; o texto do plano em "Decidido" fica como foi decidido). → descartada: o desempate depois do nome (o nome já dado a A não é desfeito quando B chega depois; é o comportamento de hoje, e no lote da sincronização a fila de uma thread só faz as duas buscas antes do `OrderFound` de A); `ExpenseRecorded` não levantado quando o valor de um gasto já buscado é revisado (é o `FactRevised`, fora do escopo da issue); o `join` não carregar os eventos de `other` (a transação de `other` deixa de existir, o evento dela não faz sentido; o resultado com mais de um fato não é gasto); o parâmetro `again` sem uso (é da etapa 4, o "buscar de novo"); o cache do modelo por email, que saiu com a rodada (decisão 4 acima); o `RuntimeException` do modelo virar "nada" (é o comportamento de hoje); a tarefa única gravada como feita sem email configurado (decidido no plano: o `EmailSinceMovedBack` com `before` nulo cobre quando configurar); o `findById` repetido na busca do período (o caso de uso relê de propósito, e o volume é o de 90 dias).
**Pendências:** nenhuma nova. O `threeExpensesPublishThreeSearches` confere, com um espião no repositório de transações (`@MockitoSpyBean`), que nenhuma busca chama `findAll()` (as chamadas do lote que grava o gasto, da classificação, ficam de fora) → resolvida aqui (o parecer reprovou a omissão). O "lote da sincronização falha: nenhuma publicação" é o mesmo comportamento já provado na etapa 1 (`DomainEventsFlowTest`, rollback) → resolvida (etapa 1).

## 4. O "buscar de novo" e a seção Em segundo plano

**Revisar:** não — decidido com o usuário; os prints do `comprovar-pr` mostram as duas telas.

### Objetivo
Na transação "sem email" ou "ambígua", a pessoa pede "Buscar de novo" e vê na hora o resultado ou o motivo da falha. Na tela
Sistema, a seção **Em segundo plano** mostra as publicações que falharam (o trabalho, a quê se refere, o erro, as
tentativas, se parou) e um "Tentar de novo".

### Onde mexe
- Back:
  - `classification/web/order/OrderController.java` (novo): `GET /api/orders/{transactionId}` devolve o resultado da busca
    (`FOUND`, `NOTHING`, `AMBIGUOUS`, o nome do pedido e quando buscou) ou 404 sem resultado; `POST
    /api/orders/{transactionId}/search` chama `SearchOrderUseCase.execute(id, true)` de forma síncrona e devolve o resultado
    novo; recusa com 409 a transação com resultado "achou" e com 422 a que não é gasto; a fonte fora devolve 503 com o motivo.
    O "achou" novo dispara `OrderFound`, e o nome entra pelo evento.
  - `boot/web/BackgroundController.java` (novo) e o caso de uso em `boot/application` (ou onde o ArchUnit deixar ler o
    registro): `GET /api/background` devolve as publicações com falha (o trabalho, pelo `listener_id` traduzido para um nome:
    "Consulta de CNPJ", "Busca do pedido", "Nome do pedido"; o resumo do evento: o CNPJ ou a transação com data e valor; o
    `last_error`; o tipo da falha; as tentativas; parada, ou esperando a fonte, ou com o próximo reenvio); `POST /api/background/retry` reenvia as paradas (zera a
    contagem delas) e acorda o despertador.
  - O contrato `contrato/openapi.json` regenerado; as views novas com `@Nullable` onde cabe (ADR-0032).
- Front:
  - `front/src/app/api/`: os métodos novos no `classification-api.ts` (resultado e "buscar de novo") e uma
    `background-api.ts`; o `schema.d.ts` regenerado.
  - `front/src/app/transaction/transaction-drawer.*`: com o email configurado e a transação com resultado "sem email" ou
    "ambíguo", uma linha "Pedido no email: não achado" (ou "mais de um pedido serve") com o botão **Buscar de novo**;
    durante a busca, o botão desabilitado com "Buscando…"; ao fim, o resultado novo (e, no "achou", o nome da transação
    atualizado ao reler); no 503, a mensagem do motivo.
  - `front/src/app/system/background-section.*` (novo) na `system-page`: a seção **Em segundo plano**, só quando há
    publicação com falha; uma linha por publicação; o botão **Tentar de novo** quando há alguma parada.
  - Specs: `transaction-drawer.spec.ts` e `background-section.spec.ts` com os estados abaixo.
- Jornadas: uma jornada em `tools/e2e/` sobre a demonstração, se a demonstração tiver um gasto "sem email" (senão, só as
  specs; diga no handoff).
- Docs: `docs/operacao.md` (a seção Em segundo plano: o que é cada linha, quando usar "Tentar de novo"); `docs/dominio.md`
  (o "buscar de novo").

Não mexe: o "buscar de novo" em massa (fora do escopo desta etapa); a busca em si; a tela do Mês.

### Comportamentos
Fluxos (HTTP): o `POST …/search` numa transação "sem email" cujo email chegou depois (o `FakeMailbox` ganha a mensagem no
meio do teste) devolve "achou" e, depois do commit, a transação ganha o nome; a mesma chamada com o Gmail fora devolve 503 com
o motivo e não muda o resultado guardado; na transação "achou", 409; numa receita, 422. O `GET /api/background` lista a
publicação que falhou com o motivo e as tentativas; o `POST /api/background/retry` reenvia a parada e, com a fonte de volta,
ela some da lista.

Specs: o drawer mostra o botão só para "sem email" e "ambíguo" (não para "achou", nem sem resultado, nem sem email
configurado); "Buscando…" durante a chamada; o erro do 503 aparece. A seção Em segundo plano não aparece sem falhas; com uma
parada (erro do item), mostra a linha e o botão; com a fonte fora, mostra "esperando o Gmail voltar" (ou o Ollama, ou a
BrasilAPI) com o próximo reenvio e não mostra o botão.

### Decidido
- "Buscar de novo" só para "sem email" e "ambíguo": o "achou" já deu o nome, e refazer poderia trocar um nome bom.
- A chamada é síncrona (comando, não evento): a pessoa vê o resultado ou o erro na hora.
- A seção mostra só o que falhou; o que deu certo não aparece (o log continua tendo tudo).
- Sem "buscar de novo" em massa nesta etapa: o desde recuado pela tela já cobre a carga grande.

### Parar se
- O registro do Modulith não der para ler (as publicações com falha e o `last_error`) sem acoplar a web ao repositório de
  publicações de um jeito que o ArchUnit recuse: pare e descreva.
- A transação aberta no drawer não tiver como saber se o email está configurado sem uma chamada nova que exponha segredo
  (a configuração só diz "configurado" ou não; nunca a senha).
- A demonstração precisar de um gasto "sem email" novo e isso mudar a semeadura de outro jeito que não seja um gasto a mais.

### Pronto quando
- `cd back && mvn install` verde (o front, o lint e o Prettier junto), com o contrato e o `schema.d.ts` regenerados.
- `node tools/verificar.mjs` sem apontamentos.
- `node tools/comprovar-pr.mjs checar` com os prints do drawer ("sem email", "Buscando…", resultado) e da seção Em segundo
  plano (com uma parada) no PR.

### Handoff
**Feito:** o "buscar de novo" e a seção Em segundo plano. Back: `OrderController` (`GET /api/orders/{transactionId}`, 404 sem busca; `POST …/search` síncrono: 409 se já achou, sem email configurado ou gasto anterior ao "desde"; 422 `NotAnExpenseException` se não é gasto; 503 com o motivo se Gmail ou Ollama fora, nada gravado), o `OrderResultUseCase` (usa o `SearchOrderUseCase.execute(id, true)`; o "achou" novo levanta `OrderFound` e o nome entra pelo evento), `OrderSearchRepository.searchedAt`; `ApiErrorHandler` ganhou o 503 (`SourceUnavailableException`, código `SOURCE`) e o 422. `BackgroundController` (`GET /api/background`, `POST /api/background/retry`) sobre o port `BackgroundPublications` (`boot/application/background`), implementado em `boot.infra.events` (`EventBackgroundPublications`: traduz o `listener_id` para o trabalho e o evento para a que se refere) com `EventRetry.retryParked()` (zera as contagens das paradas e reenvia). Migração `V18` (`event_publication.last_failure`, `SOURCE` ou `ITEM`). Front: `classification-api.ts` (`orderResult`, `searchOrderAgain`), `background-api.ts`, linha "Pedido no email" com **Buscar de novo** no `transaction-drawer`, `background-section` na `system-page` (só com falha). Contrato e `schema.d.ts` regenerados. Testes: `OrderAgainFlowTest` (busca de novo achando, 503, 409/422/404, lista de segundo plano e retry), specs do drawer e da seção, jornada `tools/e2e/pedido.e2e.mjs` (a demonstração tem gasto sem email: passa). Docs: `operacao.md` (Em segundo plano), `dominio.md` (API e V18).
**Decisões:** (1) a tabela não guardava o tipo da última falha, e a tela precisa dele (esperando a fonte × erro do item): coluna `last_failure` na V18, no lugar de adivinhar pelas contagens (a pegadinha da etapa 1, que ficou aberta para a subida: `start()` continua usando o maior entre as contagens trocar para `last_failure` fica fora desta etapa → descartada: a espera da subida só é mais conservadora, e o contrato da etapa não a pede). (2) A fonte da linha vem fixa por trabalho ("BrasilAPI" na consulta de CNPJ; "Gmail ou Ollama" na busca do pedido), porque a exceção não diz qual das duas caiu; o motivo exato está no `last_error`. (3) O `GET /api/orders/{id}` devolve também `configured`, para o drawer saber se o botão vale sem expor segredo (o "Parar se" do contrato). (4) O "Tentar de novo" só reenvia as paradas, como o contrato diz. (5) Depois de um "achou", o drawer relê a transação 800 ms depois (o nome entra pelo evento) e só se não há edição não salva.
**Pegadinhas:** `/api/orders/settings` e `/api/orders/{transactionId}` convivem porque o Spring prefere o caminho literal. O `OrderAgainFlowTest` reaproveita `OrderEventFlowTest.FakeConfig` (mesmo pacote) e divide o banco entre os métodos, então filtra as falhas pela transação.
**Achados do `/code-review`:** → resolvida aqui: o estado "parou" vinha só do `nextRetryAt` nulo e confundia reenvio em andamento com parada (agora `itemFailures >= limite` e sem hora marcada, o critério do `EventRetry`); a V18 não preenchia o `last_failure` das publicações que já tinham falhado (agora tem `UPDATE`); `failed()` caía inteiro se um evento não desserializava (agora a linha fica com o nome do tipo); o "buscar de novo" podia trocar um "achou" que chegou durante a busca (o `save` mantém o "achou"). → descartada: tradução do `listener_id` por `contains` (são quatro listeners fixos, cobertos pelo fluxo; tabela seria código a mais); `settings.current()` e `searchedAt` lidos mais de uma vez no GET (barato, leitura de arquivo e de uma linha); o 404 esperado do GET para transação sem busca (é o contrato); o `setTimeout` de 800 ms do drawer (o nome também aparece ao reabrir o painel; um polling seria desproporcional); `SOURCE` com 502 (Pluggy) e 503 (Gmail/Ollama) (o código diz a fonte, o status diz se é gateway ou indisponível).
**Pendências:** a espera da subida (`start()`) usar `last_failure` → descartada (decisão 1: só deixa a espera mais conservadora). Nenhuma nova.
