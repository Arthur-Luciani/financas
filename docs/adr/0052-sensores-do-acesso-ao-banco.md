---
status: aceito
---

# ADR-0052: Sensores do acesso ao banco nos testes, primeiro avisando

## Status
Aceito (2026-11-13). Origem: [#556](https://github.com/Arthur-Luciani/financas/issues/556), que entrega os sensores em
modo aviso; a [#558](https://github.com/Arthur-Luciani/financas/issues/558) corrige o que eles apontam e os passa a
reprovar o CI. Item 3 emendado em 2026-11-14, no discovery da #558: a chave passa a ser **por sensor**, a lista de
exceções fica vazia e a leitura completa vira "lista sem limite" (item 6); o comando repetido nas gravações ficou para a
[#565](https://github.com/Arthur-Luciani/financas/issues/565). Item 1 emendado na #565 (etapas 6 e 7): a gravação
recomeça a contagem, e o N+1 é por ponto do código. Item 3 emendado na #565 (etapa 9): o comando repetido também
reprova, e todos os sensores estão em falha, sem exceções.

## Contexto
O código lê tabelas inteiras para usar uma parte (`findAll()` seguido de filtro em memória ou de `anyMatch`), repete a
mesma leitura dentro de uma operação e faz consulta dentro de laço (o `Reclassifier.refreshResolutions` faz umas três
consultas por transação). Com o volume de um usuário nada disso aparece no uso, e nenhum teste avisa quando um caminho
passa a ler mais do que precisa. A revisão sozinha não segura: o que o Piloto (ADR-0037) entrega é revisado por amostra,
e quem escreve o código é, cada vez mais, um agente.

Os anti-padrões têm nome e literatura:

- **Unbounded result set** (Nygard, *Release It!*, 2ª ed., "Stability Antipatterns",
  [Unbounded Result Sets](https://www.oreilly.com/library/view/release-it-2nd/9781680504552/f_0045.xhtml)): o código supõe que a consulta devolve poucas
  linhas, e o volume real devolve muitas. O teste não vê porque roda com pouco dado.
- **N+1** (Mihalcea, [N+1 query problem](https://vladmihalcea.com/n-plus-1-query-problem/)): *"unlike the slow query
  log that can help you find slow-running queries, the N+1 issue won't be spotted because each individual additional
  query runs sufficiently fast"*. Vale para SQL puro, não só para ORM.
- **Comando repetido** (jOOQ, [`DiagnosticsListener`](https://www.jooq.org/javadoc/latest/org.jooq/org/jooq/DiagnosticsListener.html)
  e [o blog](https://blog.jooq.org/using-jooqs-diagnosticsconnection-to-detect-n1-queries/)): a premissa é que *"within
  a transaction, it is generally unnecessary to ever repeat a statement more than once, because there's almost always
  a better way"*.
- **Varredura da tabela** ([SQLite, EXPLAIN QUERY PLAN](https://www.sqlite.org/eqp.html)): *"SCAN" is used for a
  full-table scan* e *"SEARCH" indicates that only a subset of the table rows are visited*. Winand
  ([Use The Index, Luke, Data Volume](https://use-the-index-luke.com/sql/testing-scalability/data-volume)): *"A
  performance value is just a single data point on a scalability chart"* e o ambiente de desenvolvimento tem *"only a
  fraction of the data of the production system"*.

O enquadramento é o de Böckeler ([Harness engineering](https://martinfowler.com/articles/harness-engineering.html),
abril de 2026): **sensores** são controles de *feedback* que observam o que foi feito e ajudam a corrigir; os
**computacionais** (testes, linters, ArchUnit) são determinísticos e baratos o bastante para rodar a cada mudança, e
ficam mais fortes quando a mensagem diz como corrigir. É o mesmo que a *fitness function* de *Building Evolutionary
Architectures* (Ford, Parsons, Kua, Sadalage): uma avaliação objetiva de uma característica da arquitetura.

## Decisão

### 1. Cinco sensores, um por anti-padrão

| Sensor | Onde | Pega | Fundamento |
|---|---|---|---|
| **Leitura completa** (estático) | ArchUnit, sobre o código de produção | chamada a um método sem parâmetro de um repositório da `application` que devolve coleção de entidades do domínio (o `findAll` ou outro nome), sem lista de exceções | *fitness function* estrutural; o mesmo formato do `onlyKnownClassesReadTheMachine` |
| **Comando repetido** | o observador JDBC, por unidade de trabalho | o mesmo SQL mais de uma vez na unidade: com parâmetros diferentes é o N+1; com os mesmos, a releitura | jOOQ `repeatedStatements` |
| **Plano** | o observador JDBC, `EXPLAIN QUERY PLAN` de cada SQL distinto | `SCAN` numa tabela que cresce com o histórico (sem filtro, ou com filtro sem índice, inclusive em subconsulta correlacionada) | SQLite EQP; Winand |
| **Comandos por rota** | um fluxo de escala | a rota quente que executa mais comandos com mais histórico fora do período pedido | Mihalcea (contar comandos no teste), Django `assertNumQueries` |
| **Linhas por rota** | o mesmo fluxo | a rota quente que lê mais linhas com mais histórico fora do período pedido | Nygard; Winand (a escala, não um ponto) |

O de linhas não é o `tooManyRowsFetched` do jOOQ: aquele avisa quando o código deixa linhas sem ler, e o caso do Cofre é
o contrário, o código lê todas e filtra em Java. Só o teste de escala o vê.

O comando repetido não exige que a repetição seja em sequência, como o jOOQ: no Cofre uma transação sai em dois comandos
(cabeçalho e lançamentos), e o `findById` num laço alterna os dois, então a repetição em sequência não apareceria.

**Emenda (#565, etapa 6):** uma gravação recomeça a contagem das leituras que tocam a tabela gravada (as tabelas
depois de `FROM` e `JOIN`). Só a mesma leitura entre duas gravações da tabela dela é achado. É a regra do
[ADR-0053](0053-leituras-da-transacao-do-banco.md) (o que a transação leu vale até uma gravação do tipo) aplicada ao
sensor: o "depois" do histórico, relido do banco depois da gravação (ADR-0016), não é repetição do "antes". Continua sem
lista de exceções. O sensor lê as tabelas pelo texto do SQL: a tabela apagada em cascata (`ON DELETE CASCADE`) e a que
vem depois de vírgula no `FROM` não recomeçam a contagem, e um achado assim é falso; hoje nenhuma leitura das rotas cai
nisso.

**Emenda (#565, etapa 7):** entre duas gravações, a **releitura** (o mesmo SQL com os mesmos parâmetros) conta venha de
onde vier, e o **N+1** (o mesmo SQL com parâmetros diferentes) só conta entre execuções que saem do **mesmo ponto do
código** do Cofre: a mesma pilha de chamadas, quadro a quadro (classe, método e linha), como as voltas de um laço. O
caso de uso, o "antes" do histórico e o classificador lendo cada um a sua chave do mesmo tipo (a conta da tela e a da
regra, a de origem e a de destino) não é o problema que o N+1 descreve, e zerá-lo pediria que cada requisição soubesse
de antemão tudo o que vai ler de cada tipo. O laço, que é o N+1 de verdade, continua sendo achado; a releitura da mesma
chave também, e a peça do [ADR-0053](0053-leituras-da-transacao-do-banco.md) a resolve. Continua sem lista de exceções.
O preço: o laço que lê a mesma coisa por caminhos diferentes a cada volta (um `if` com a leitura nos dois ramos, a
recursão numa árvore) só aparece quando um dos caminhos se repete; com uma volta por caminho, passa.

### 2. O observador JDBC é nosso, no suporte de teste
Um proxy do JDK sobre o `DataSource`, a `Connection`, o `Statement`/`PreparedStatement` e o `ResultSet`, ligado só no
`FlowTest`. Sem dependência nova: o datasource-proxy (o do Mihalcea) e o `DiagnosticsConnection` do jOOQ dariam a
contagem e a repetição prontas, mas o plano e as linhas lidas pedem ganchos (`ResultSet.next`, o SQL de cada comando) que
seriam escritos de qualquer jeito, e o jOOQ é grande demais para um uso só em teste.

A **unidade de trabalho** é a requisição HTTP (um filtro de teste a abre e fecha) ou uma execução em segundo plano (um
`TaskDecorator` nos executores dos eventos, ADR-0045). O que roda fora de uma unidade (o Flyway, as conferências do
próprio `FlowTest`) não conta.

### 3. Primeiro avisar, depois reprovar
Os sensores nascem em **modo aviso**: gravam o que acharam em `back/target/sensores/` e o CI põe o resumo no relatório da
execução, sem reprovar. O código de hoje viola, e a decisão do que é legítimo só se toma com o relatório na mão (#558).
~~Uma chave só, no suporte de teste, passa todos para **modo falha** no fim da #558; a partir daí a violação nova reprova o
build, e a exceção legítima fica numa lista com o motivo, como as outras regras do ArchUnit.~~

**Emenda (#558):** uma chave **por sensor** no suporte de teste. A #558 passa para falha a leitura completa, o plano e a
escala; o comando repetido fica em aviso até a #565, porque quase tudo o que ele aponta está no caminho das gravações (o
"antes" da alteração, o desfazer, a sincronização). A lista de exceções existe e fica **vazia**: nenhuma leitura completa
é legítima (item 6).

**Emenda (#565):** a #565 tira as releituras e os N+1 das gravações, do desfazer, da sincronização e dos eventos e passa
o comando repetido para falha, sem lista de exceções: os quatro sensores reprovam o build. As gravações quentes (a
revisão, a correção e o desfazer) entram no fluxo de escala com orçamento fixo de comandos.

### 4. A mensagem diz o que fazer
Cada achado traz onde está (a classe, a rota ou o SQL), o que é e a correção esperada ("um método filtrado no port",
"um `EXISTS`", "um índice: migração nova em `db/cofre`", "leia uma vez e passe adiante").

### 5. O formato do plano do SQLite é frágil, e um teste o fixa
A documentação avisa: *"The output format may change between SQLite releases. Applications should not depend on the
output format"* (mudou na 3.24.0 e na 3.36.0). O sensor só lê o começo da linha (`SCAN <tabela>`), e um autoteste roda o
`EXPLAIN QUERY PLAN` de uma consulta sem filtro e de uma com índice: se a atualização do sqlite-jdbc mudar o formato, o
teste reprova em vez de o sensor passar calado.

### 6. Nenhuma lista sem limite (emenda da #558)
Nenhum caminho traz uma tabela inteira, nem de histórico nem de cadastro. Uma leitura é aceita quando é limitada por um
destes:

- **ids ou chave**: os ids pedidos (com um teto de ids por chamada), o identificador do favorecido, o CNPJ;
- **período limitado**: um mês, ou a janela fixa de uma tela (os meses das Tendências e dos Recorrentes), que não cresce
  com o histórico;
- **página**: `limit` e `offset` ou chave de continuação, nas listas de cadastro (Favorecidos, Regras, Categorias, o
  seletor de categoria) e na busca sem período;
- **lote**: o que precisa passar por todas (reaplicar, refazer as resoluções, a prévia de uma regra, a migração, a
  semente) anda em lotes de tamanho fixo por id, com memória constante;
- **agregado**: o que é conta (votos do palpite, contagens e somas por favorecido, uso das regras) vira `GROUP BY` no SQL.

O classificador é montado **sob demanda**: o banco devolve só as candidatas (o favorecido pelo identificador, as regras
pelas condições, as de texto por `instr` sobre a chave normalizada da contraparte) e o `Classifier` decide. Uma
propriedade do jqwik garante que ele decide igual ao montado com o cadastro inteiro. A regra continua no domínio; o banco
só filtra.

O sensor estático passa a reprovar o `findAll` de um port e todo método de port que devolve coleção sem parâmetro; o de
escala, a rota que lê mais linhas com mais histórico e a que passa do orçamento de comandos fixado no teste.

Mesmo avisando, cada sensor tem um teste que **prova que ele detecta** (uma classe ou um comando de fixture que viola),
rodando no modo falha: um sensor que só avisa não pode quebrar sem ninguém ver.

## Alternativas consideradas

- **Contar as varreduras pelo próprio SQLite** (`SQLITE_STMTSTATUS_FULLSCAN_STEP`, [doc](https://www.sqlite.org/c3ref/c_stmtstatus_counter.html)):
  seria a medida exata, mas o sqlite-jdbc 3.54.1.0 não expõe o `sqlite3_stmt_status` (conferido no jar).
- **Medir o trabalho pelo `register_progress_handler`** do sqlite-jdbc (chamado a cada N instruções da máquina virtual):
  pegaria até a linha varrida e descartada pelo `WHERE`, mas não achamos referência que o use como sensor, e o plano
  cobre o mesmo caso com fundamento documentado.
- **Procurar `SELECT` sem `WHERE` no texto do SQL**: não vê o join, a subconsulta nem o filtro numa coluna sem índice; o
  plano vê.
- **`FreezingArchRule`** do ArchUnit (congela as violações de hoje num arquivo e reprova só as novas): não guarda o
  motivo de cada uma, só serve ao sensor estático e trocaria a correção pela convivência; a decisão foi corrigir (#558).
- **Telemetria no uso real**: fica com a #450 (OpenTelemetry); não bloqueia o build.
- **Reprovar desde o primeiro dia**: exigiria corrigir tudo no mesmo PR dos sensores.

## Consequências

- A #558 trabalha com uma lista objetiva (o relatório) em vez do levantamento à mão.
- Os fluxos ficam um pouco mais lentos: o `EXPLAIN` roda uma vez por SQL distinto, e o tempo dos testes é anotado antes e
  depois em cada etapa.
- Tabela nova precisa ser classificada (cresce com o histórico ou é cadastro); a que não estiver na lista vira achado.
- Uma rota quente nova entra no fluxo de escala; a lista fica no próprio teste.
- Fora daqui: a gravação em laço (vários `INSERT` ou `UPDATE` iguais), que pede lote no `JdbcClient`; o
  `USE TEMP B-TREE` (ordenação sem índice).
