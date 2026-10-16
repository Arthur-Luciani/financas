---
fase: R7
status: concluida
pr: 14
depende: [R6]
---

# R7 — Corte (v1.0.0)

## Objetivo
O app novo vira o Cofre. O jar passa a subir o `CofreApplication`, o que vale do banco antigo é
migrado, e o código antigo sai. A release desta fase é a **v1.0.0**.

## Escopo
- **Migração do `financas.db`** (ferramenta de uma vez, rodada pelo usuário, com backup antes):
  categorias → contas de despesa (hierarquia, ordem, arquivadas); favorecidos (nomes, apelido,
  categoria padrão → conta padrão, "sou eu"); regras (condições e ações, tipo → meio); recorrentes
  ignorados. Decisões de transações antigas (categoria, nome, anotação, extraordinário) só se
  casarem com lançamentos do Pluggy (mesma conta, data, valor, contraparte); o que não casar fica
  listado num relatório.
  *(Mudou na sessão, escolha do usuário; ADR-0022)* Nenhuma decisão das transações do PDF migra:
  valem só as do Pluggy, reclassificadas pelo cadastro migrado. O casamento PDF × Pluggy (valor
  exato, data até 3 dias, porque as datas diferem até 2 dias) serve só para ensinar ao favorecido o
  nome que o Pluggy usa; o que não casa fica no relatório.
- `mainClass` do jar → `dev.financas.boot.CofreApplication`; `subir-financas.bat` aponta para o
  app novo (porta 8081 de volta, se quiser manter a de sempre). *(Escolha do usuário: 8081.)*
- Apagar os pacotes antigos (`domain`, `application`, `infra`, `presentation`), as migrações
  `db/migration`, os testes antigos e o que o front deixou de usar.
- Remover do ArchUnit a regra "nada depende do antigo" (não há mais antigo).
- `docs/dominio.md` reescrito para o modelo novo; `README.md` atualizado; ADRs antigos ganham uma
  nota "substituído pelo ADR-0014" onde couber.
- O `financas.db` antigo fica guardado (não é apagado).

**Testes**
- Migração testada com um `financas.db` de teste montado pelas migrações antigas (antes de
  apagá-las, gerar e guardar o banco de teste como fixture).
- Todos os testes do app novo verdes sem os pacotes antigos.

## Fora do escopo
Funcionalidades novas; cartão; servidor caseiro.

## Checklist
- [x] ferramenta de migração + relatório + teste
- [x] migração rodada nos dados reais (pelo usuário) e conferida
- [x] jar e `.bat` no app novo
- [x] código, migrações e testes antigos removidos
- [x] ArchUnit ajustado
- [x] `docs/dominio.md`, `README.md`, notas nos ADRs
- [x] release v1.0.0

## Critério de pronto
O usuário usa o Cofre v1.0.0 com os dados do Pluggy e as categorias, favorecidos e regras
migrados; nenhum código antigo no repositório; CI verde; GitHub Release v1.0.0 com o jar.

## Handoff

**Feito** (as decisões estão no [ADR-0022](../../adr/0022-corte-e-migracao-do-app-antigo.md))
- **Migração do cadastro** (`boot`, o único contexto que pode usar todos):
  - `boot.domain.migration`, em TDD: `CategoryOrder` (ordem de criação; "Não é gasto" e as filhas
    fora), `PayeePlan` (criar, reaproveitar o favorecido que o Cofre já tem ou pular), `RuleTranslator`
    (categoria → contrapartida, "Não é gasto" → Receitas na entrada), `NameMatcher` (casamento por
    valor e data até 3 dias, para aprender nomes), `GroupKeys`, `V0Accounts`, `MigrationReport`.
  - `boot.application.migration.MigrateFromV0UseCase`: um lote `MIGRATION` (causa nova, desfazível),
    pelos casos de uso de sempre; recusa sem gravar nada (banco antigo fora da V16, migração em vigor,
    conta sem par, nome de categoria em conflito ou arquivada).
  - `boot.infra.migration`: `JdbcV0Database` (leitura só de leitura do `financas.db`; tipos do
    Santander → meios com o `KindChannels`; conta → número), `MigrationReportText` e
    `MigrateFromV0Runner` (backup em `backups/migracao-v0/`, relatório em
    `~/.financas/migracao-v0-<data>.txt`, encerra). `migrar-do-app-antigo.bat` na raiz.
  - Testes: 9 classes novas; os fluxos `MigrateFromV0FlowTest` (Pluggy falso sincronizado, migração
    pelo runner, relatório, backup, categorias, favorecidos com os nomes aprendidos, regras na ordem,
    recorrentes, reclassificação, nenhuma `MANUAL`, recusa da 2ª execução, desfazer e migrar de novo)
    e `MigrateFromV0RefusedFlowTest`. Fixture: `src/test/resources/v0/financas-v0.db` (o schema das
    migrações V1–V16 do v0, gerado pelo Flyway antes de elas saírem, sem dado) + `financas-v0-dados.sql`
    (dados fictícios que casam com as fixtures do Pluggy).
- **Corte**: `mainClass` → `CofreApplication`; porta 8081 (`cofre.yml`, `front/proxy.conf.json`);
  `subir-financas.bat` sobe o Cofre, `subir-cofre-dev.bat` saiu. Saíram os pacotes, os testes, as
  migrações e o `application.yml` do v0 (184 arquivos) e o `pdfbox`. ArchUnit sem a regra do antigo.
  Varredura do front: nada sobrando (as páginas que pareciam sem uso são carregadas pelas rotas).
- **Correção achada no caminho**: uma regra com condição de meio quebrava (NPE) diante de lançamento sem
  meio, como o saldo de abertura (`Rule.Conditions.matches`, com teste no `RuleTest`).
- **Docs**: `docs/dominio.md` reescrito para o Livro; `README.md` e `CLAUDE.md` sem os dois apps; notas
  de corte nos ADRs 0001–0010, 0012, 0013, 0015 e 0020; nota na `referencia-v1.md`; ADR-0022;
  `release-as: 1.0.0` no `release-please-config.json`.
- Testes: back 704 → 709 (sem os do v0), front 103. `mvn clean install` local verde.

**Critério de pronto**
- Ensaio com cópias dos bancos reais (scratchpad, nada no real): 16 categorias criadas, 17 favorecidos
  criados + 1 reaproveitado ("Ciclano Batera", que o usuário já tinha recriado), 3 regras, nada de fora, as
  46 transações do PDF com par no Pluggy; pendentes 236 → 161, 87 transações passaram a seguir regra ou
  favorecido.
- Migração no `cofre.db` real em 12/10/2026 (a pedido do usuário, com os comandos do `.bat`; backup em
  `~/.financas/backups/migracao-v0/`): o mesmo resultado do ensaio, nada de fora, um lote `MIGRATION`
  desfazível. O Cofre subiu pelo jar na 8081 (`/api/health` ok) com as categorias (árvore de antes), 19
  favorecidos (16 com conta padrão, 1 "sou eu") e as 3 regras: a do salário segue 4 transações, a do
  futebol 6. Transações: 104 `AUTO`, 87 `RULE`, 161 pendentes (eram 116 `AUTO` e 236 pendentes).
- Release v1.0.0 em 12/10/2026 (PR #6 do release-please), com o `financas-1.0.0.jar` e o SHA256; o
  `release-as` saiu da configuração logo depois.
- CI: ver o PR desta fase.

**Decisões** (do usuário, nesta sessão)
- Porta 8081.
- Nenhuma decisão das transações do PDF migra (o plano dizia migrar as que casassem pela data).
- O casamento PDF × Pluggy ensina ao favorecido o nome que o Pluggy usa (valor exato, data até 3 dias).
- A migração roda uma vez pela linha de comando, num lote desfazível.

**Pegadinhas**
- O `.gitignore` ignora `*.db`: a fixture precisou de uma exceção (a revisão pegou; local passava).
- Uma exceção que sai de um caso de uso `@Transactional` chamado dentro de outra transação a marca
  para rollback, mesmo com `catch` por fora: confira antes (`EditRulesUseCase.check`) em vez de pegar
  a recusa.
- O `EditRulesUseCase.check` recusa regra que aponta para categoria arquivada: arquive por último.
- `getObject(col, Long.class)` do driver do SQLite falha com nulo ("Bad value for type Long"): use
  `getLong` + `wasNull`.
- O `/api/accounts` esconde as arquivadas sem `includeArchived=true`.
- As datas do PDF e do Pluggy diferem até 2 dias (o PDF dá a data de lançamento; o Pluggy, a da
  operação em São Paulo).
- A saída do Java redirecionada sai em cp1252 no Windows: o `.bat` passa `-Dstdout.encoding=UTF-8`.

**Pendências descobertas**
- A regra "Aula Bateria" (do Ciclano Batera) veio com a condição "descrição é PIX ENVIADO", do PDF; no Pluggy
  a descrição traz o nome ("PIX ENVIADO Ciclano Ferreira Lopes"), então ela não pega nenhuma das 5 aulas.
  Ajuste do usuário na tela Regras (tirar a condição de descrição, ou "contém"). Outras regras antigas
  com "descrição é" podem ter o mesmo problema. → [#41](https://github.com/Arthur-Luciani/financas/issues/41).
- Fora isso, nenhuma nova além das da R6 (seletor de meses, "A fazer" longo, anotação e meio no Mês, conta padrão
  listando a própria conta, Recorrentes sem regras). → [#33](https://github.com/Arthur-Luciani/financas/issues/33), [#36](https://github.com/Arthur-Luciani/financas/issues/36), [#37](https://github.com/Arthur-Luciani/financas/issues/37), [#38](https://github.com/Arthur-Luciani/financas/issues/38), [#39](https://github.com/Arthur-Luciani/financas/issues/39).

**Revisão (/code-review)**
- Corrigido: a fixture fora do Git; a regra recusada pelo Cofre derrubando a migração inteira
  (rollback-only); a categoria do Cofre arquivada sendo reaproveitada; as filhas de "Não é gasto" e a
  conta padrão perdida sem linha no relatório; o backup da migração na pasta que a limpeza dos backups
  de schema apaga; o vocabulário do Santander, do PDF e do Pluggy no `domain` (a tradução e o texto do
  relatório foram para a infra); `V0Rule.withEnabled` só para teste; o cadastro de favorecidos relido
  a cada transação no aprendizado de nomes.
- Não corrigido: o `requireNotMigrated` lê o histórico inteiro (só os resumos dos lotes; roda uma vez,
  e um lote só entra quando algo muda) e os `findAll` repetidos por categoria e por favorecido (dezenas
  de linhas, uma vez).
