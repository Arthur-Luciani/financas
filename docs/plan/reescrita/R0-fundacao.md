---
fase: R0
status: concluida
pr: 2
---

# R0 — Fundação

## Objetivo
Deixar o terreno pronto para a reescrita: processo (CI, PRs, releases), o app novo vazio subindo
com o seu banco, e a infraestrutura de testes que as fases seguintes vão usar. Nenhum domínio
ainda.

## Escopo

**Processo**
- `.github/workflows/ci.yml`: em PR e push na `main`; JDK 25 (Temurin) com cache do Maven; o Node
  vem do `frontend-maven-plugin` (cache de `back/node` e `front/node_modules` se valer a pena);
  `mvn -B install` em `back/`. Concorrência por ref, cancelando a execução anterior.
- Job `pr-title` com `amannn/action-semantic-pull-request` (tipos: feat, fix, docs, refactor,
  test, chore, perf, build, ci).
- `.github/workflows/release.yml` com `googleapis/release-please-action`:
  `release-please-config.json` (`release-type: simple`, `bump-minor-pre-major`, `extra-files`
  para a versão no `back/pom.xml` e no `front/package.json`/`package-lock.json`),
  `.release-please-manifest.json` começando em `0.1.0`, `bootstrap-sha` no merge desta fase
  (para o changelog não listar o histórico antigo). Ao criar a release: `mvn package`, anexar
  `financas-X.Y.Z.jar` + `.sha256`.
- Versão no `pom.xml` sem `-SNAPSHOT` (o release-please é quem muda); `CHANGELOG.md`.
- `.gitignore` e `README.md` atualizados (seção "Desenvolvimento" com o fluxo de PR).

**App novo**
- `dev.financas.boot.CofreApplication` com `scanBasePackages` explícito dos pacotes novos e
  `@EnableJdbcRepositories` nos `infra` novos.
- Configuração própria (`spring.config.name` dedicado ou perfil), para não herdar o
  `application.yml` do app atual: `cofre.data.db-path` (padrão `~/.financas/cofre.db`), porta
  8082, Flyway em `classpath:db/cofre`.
- `boot.infra`: datasource SQLite (WAL, `busy_timeout`, `foreign_keys`), dialeto e conversões
  (`BigDecimal` ↔ `TEXT`, datas ISO, enums por nome, boolean 0/1), `Clock`, **backup antes de
  migrar** (`VACUUM INTO`, ADR-0009). Portados de `infra/config` do app atual, sem importar.
- `db/cofre/V1__baseline.sql` mínimo (pode ser só a tabela de metadados que a R1/R2 vão usar, ou
  vazio com um comentário; o importante é o Flyway rodar).
- `GET /api/health` no app novo: `{status, version, db}`.
- Script de dev para subir o app novo (`subir-cofre-dev.bat` ou instrução no handoff).

**Testes**
- Dependências: **jqwik**, **ArchUnit** (junit5), AssertJ (já vem no starter).
- `ArchitectureTest` com as regras do ADR-0015, item 4 (domínio puro, camadas, dependências entre
  contextos, nada novo dependendo do antigo). Como os pacotes estão quase vazios, as regras
  usam `allowEmptyShould(true)` onde for preciso, e passam a valer à medida que o código chega.
- **Banco-modelo de teste**: migrado uma vez por execução (Flyway em `db/cofre`) num arquivo
  temporário; cada teste de integração recebe uma cópia. Classe base (ou extensão JUnit) para
  testes de fluxo: sobe o `CofreApplication` numa porta aleatória apontando para a cópia, e
  oferece o cliente HTTP (como o `ApiTestSupport` atual). Medir e anotar no handoff o tempo de
  um teste de fluxo.
- Um teste de fluxo de exemplo: `/api/health` responde `ok` com o banco migrado.
- Um teste de propriedade de exemplo (jqwik) rodando no `mvn install`, para provar a integração do
  motor com o Surefire.

## Fora do escopo
Qualquer domínio (R1 em diante), front do app novo (R6), mudar o jar para o app novo (R7),
script de atualização no PC (servidor caseiro).

## Checklist
- [x] `ci.yml` (build + testes) e `pr-title` funcionando num PR real
- [x] `release.yml` + config do release-please + manifest + `CHANGELOG.md`
- [x] versão sem `-SNAPSHOT` no `pom.xml` e no `package.json`, controlada pelo release-please
- [x] `CofreApplication` + configuração própria + `cofre.db` + Flyway `db/cofre`
- [x] datasource, conversões, `Clock` e backup antes de migrar portados para `boot.infra`
- [x] `/api/health` do app novo
- [x] jqwik + ArchUnit + regras de arquitetura
- [x] banco-modelo de teste + base de teste de fluxo + teste de exemplo
- [x] app atual intacto: `subir-financas.bat` e todos os testes antigos verdes
- [x] README (desenvolvimento) e handoff

## Critério de pronto
- O PR desta fase passa no CI (build + testes + título) e é mergeado por squash.
- O release-please abre o PR de release `0.1.0` (ou a versão seguinte) depois do merge; mergeado,
  a GitHub Release tem o jar e o SHA256.
- O app novo sobe na 8082 com `~/.financas/cofre.db` criado e migrado; `/api/health` responde.
- O app atual continua subindo pelo jar na 8081 com o `financas.db`, sem mudança.
- `ArchitectureTest`, o teste de fluxo de exemplo e o teste jqwik de exemplo rodam no
  `mvn install`.

## Handoff

**Feito**
- Processo: `ci.yml` (`mvn -B install` com JDK 25 Temurin, cache do Maven e de
  `back/target/frontend-tools` + `~/.npm`; concorrência por ref; job `pr-title`), `release.yml`
  (release-please + job que monta o jar e anexa `financas-X.Y.Z.jar` e `.sha256`),
  `release-please-config.json`, `.release-please-manifest.json` (`0.0.0`), `CHANGELOG.md`.
  Versão `0.0.0` (nada lançado ainda) no `pom.xml` (marcador `x-release-please-version`, sem
  `-SNAPSHOT`) e no `front/package.json` e `package-lock.json`; o PR de release leva tudo a `0.1.0`.
- Repositório no GitHub alinhado ao stemma: só squash merge, branch apagada no merge, Actions
  pode criar PR (sem isso o release-please não abre o PR de release).
- App novo: `dev.financas.boot.CofreApplication` (varre só os pacotes novos;
  `@EnableJdbcRepositories` nos `*.infra` novos), `cofre.yml` (porta 8082,
  `cofre.data.db-path` = `~/.financas/cofre.db`, Flyway em `db/cofre`), `db/cofre/V1__baseline.sql`
  (só comentário). `boot.infra.config` portado do v0: `CofreDataProperties`, `DataSourceConfig`
  (WAL, `busy_timeout` 5 s, `foreign_keys`), `SqliteJdbcDialect`, `JdbcConfig`, `ClockConfig`,
  `DatabaseBackup` + `BackupBeforeMigrate` (prefixo `cofre-`, horário do nome em UTC, `Clock`
  injetado, migrações repetíveis tratadas).
- `GET /api/health` → `{"status":"ok","version":"0.0.0","db":"1"}` (`GetHealthUseCase` + port
  `SystemStatus`, implementado com o `build-info` do Maven e o Flyway).
- Testes: `ArchitectureTest` (8 regras, ADR-0015 item 4; conferidas no vermelho com classes
  plantadas), `TemplateDatabase` + `FlowTest`, `HealthFlowTest`, `JdbcConversionsTest` (ida e
  volta pelo Spring Data JDBC), `DatabaseBackupTest`, `BackupBeforeMigrateTest`,
  `DataSourceConfigTest`, `MoneyAsTextPropertyTest` e `InstantAsTextPropertyTest` (jqwik).
- `subir-cofre-dev.bat`.

**Critério de pronto, verificado**
- `mvn install` local: 105 testes do back (81 do v0 + 24 novos) e 52 do front, verdes, em ~1 min.
- App novo pelo jar na 8082: criou e migrou `~/.financas/cofre.db` (V1), `/api/health` respondeu.
- App atual pelo jar na 8081 com o `financas.db`: subiu e respondeu `/api/categories`.
- CI: PR #2 verde (build + título), mergeado por squash; CI verde na `main` depois do merge.
- Release: o release-please abriu o PR #3 (`chore(main): release 0.1.0`, changelog só com a R0,
  versão em `pom.xml`, `package.json`, `package-lock.json` e manifest), mergeado. A GitHub Release
  `v0.1.0` tem `financas-0.1.0.jar` (41 MB) e `financas-0.1.0.jar.sha256`; o SHA256 confere, o
  `build-info` do jar diz `0.1.0`, e o app novo subido do jar da release (banco temporário)
  respondeu `/api/health` com `"version":"0.1.0"`.

**Medidas**
- Teste de fluxo: o primeiro contexto do `CofreApplication` sobe em ~2,3 s (JVM fria); os
  seguintes em ~0,6 s. `HealthFlowTest` inteiro: ~1 s. Um contexto por classe (`AFTER_CLASS`).

**Decisões**
- Configuração própria por `spring.config.name=cofre` (`CofreApplication.CONFIG`), não por perfil:
  um perfil herdaria o `application.yml` do v0 (porta, banco, Flyway).
- release-please com manifest `0.0.0` + `initial-version: 0.1.0` (o plano dizia manifest `0.1.0`).
  Uma versão diferente de `0.0.0` no manifest é tratada como já lançada (a primeira release sairia
  `0.2.0`); com `0.0.0` e sem `initial-version`, sairia `1.0.0` (o que aconteceu no stemma).
  `bootstrap-sha` = `c6ee03a` (topo da `main` antes desta fase).
- `ledger` pode depender de `history` ("todos podem usar history", CLAUDE.md).
- Enums vão pelo nome sem conversor: o Spring Data JDBC já faz isso (o v0 tinha um par por enum,
  desnecessário; o `JdbcConversionsTest` cobre).
- Health como caso de uso + port (`SystemStatus`), para o `web` só chamar `application`.
- `Instant` gravado com 9 casas fixas na fração (`2026-10-09T17:30:00.000000000Z`): a ordem do
  texto é a ordem do tempo, e o SQL do histórico (R2) pode ordenar e comparar. O `ISO_INSTANT` do
  v0 omite a fração zero e quebra a ordem.
- Nome do backup com o horário em UTC (`cofre-20261009-173000-000Z-antes-V2.db`), para a limpeza
  dos 5 mais recentes não errar no horário de verão. O release roda os testes ao montar o jar.
- Fora da R0, apesar de listados em `referencia-v1.md` como R0: fallback da SPA e filtro de
  cache do `index.html` (R6/R7, quando o front novo existir) e o `GlobalExceptionHandler` (R2,
  com a primeira validação de entrada).

**Pegadinhas**
- Ao subir o app atual pela primeira vez nesta fase, o `financas.db` real migrou de V15 para V16
  (migração do commit `7c5ed34`, que ainda não tinha rodado no banco). O backup automático
  `financas-20261009-145539-685-antes-V16.db` foi feito, e o mais antigo (`antes-V10`) saiu pela
  regra dos 5.
- Os dois apps compartilham `~/.financas/backups/`: cada um só limpa os do seu prefixo
  (`financas-` e `cofre-`).
- O app novo na 8082 também serve o `static/` do front atual em `/` (vem no classpath do jar).
  Inofensivo; some quando a R6/R7 resolverem a SPA.
- `@DynamicPropertySource` chama o fornecedor do valor a cada leitura da propriedade: a cópia do
  banco-modelo é feita no corpo do método (uma vez por contexto), nunca no fornecedor.
- jqwik 1.10.1 é feito para o JUnit Platform 1.14, mas roda no JUnit 6 do Boot 4.1 (verificado
  com uma propriedade que falha de propósito). Ao atualizar o Boot ou o jqwik, rodar um teste de
  propriedade quebrado para ver se o motor ainda é descoberto.
- O jqwik grava `back/.jqwik-database` (no `.gitignore`).
- O CI de um PR aberto pelo release-please fica parado em "aguardando aprovação"
  (`action_required`), porque o autor é o `github-actions[bot]`. Ele roda quando alguém aprova a
  execução ou faz push na branch do PR. Ao mergear o PR de release, o GitHub marca essa execução
  pendente como `failure`, sem nenhum job: não é falha de verdade. O jar da release é montado
  e testado no próprio `release.yml`.
- O `CHANGELOG.md` inicial tinha o título `# Changelog`, e o release-please o rebaixou para um
  `## Changelog` sobrando no fim do primeiro PR de release (corrigido à mão na branch do PR #3).
  Não se repete: dali em diante o arquivo da `main` já está no formato dele.

**Revisão (/code-review)**
- Corrigido: ordem textual do `Instant`, migração repetível (`R__`) derrubando o backup, nome do
  backup em horário local, versão do manifest, jar da release sem testes, `deleteOnExit` do
  banco-modelo, acentos no `.bat` (UTF-8 + `chcp 65001`), teste do health dependente do build.
- Não corrigido: `flyway.info()` a cada `/api/health` (chamada rara) e pool de conexões (o
  `SQLiteDataSource` abre uma conexão por uso, como no v0; medir quando as leituras da R5 existirem).

**Pendências descobertas**
- Nenhuma.
