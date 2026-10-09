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
- [ ] `ci.yml` (build + testes) e `pr-title` funcionando num PR real
- [ ] `release.yml` + config do release-please + manifest + `CHANGELOG.md`
- [ ] versão sem `-SNAPSHOT` no `pom.xml` e no `package.json`, controlada pelo release-please
- [ ] `CofreApplication` + configuração própria + `cofre.db` + Flyway `db/cofre`
- [ ] datasource, conversões, `Clock` e backup antes de migrar portados para `boot.infra`
- [ ] `/api/health` do app novo
- [ ] jqwik + ArchUnit + regras de arquitetura
- [ ] banco-modelo de teste + base de teste de fluxo + teste de exemplo
- [ ] app atual intacto: `subir-financas.bat` e todos os testes antigos verdes
- [ ] README (desenvolvimento) e handoff

## Critério de pronto
- O PR desta fase passa no CI (build + testes + título) e é mergeado por squash.
- O release-please abre o PR de release `0.1.0` (ou a versão seguinte) depois do merge; mergeado,
  a GitHub Release tem o jar e o SHA256.
- O app novo sobe na 8082 com `~/.financas/cofre.db` criado e migrado; `/api/health` responde.
- O app atual continua subindo pelo jar na 8081 com o `financas.db`, sem mudança.
- `ArchitectureTest`, o teste de fluxo de exemplo e o teste jqwik de exemplo rodam no
  `mvn install`.

## Handoff
_(preencher ao terminar a fase: feito, pendente, decisões, pegadinhas, pendências descobertas)_
