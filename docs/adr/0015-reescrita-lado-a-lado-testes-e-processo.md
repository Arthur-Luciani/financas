---
status: aceito
---

# ADR-0015: Reescrita lado a lado, estratégia de testes e processo de trabalho

## Status
Aceito (2026-10-09). Diz **como** implementar o ADR-0014. O plano das fases está em
`docs/plan/reescrita/README.md`. O item 5 (processo) é completado pelo ADR-0026 (todo trabalho começa numa issue) e simplificado pelo ADR-0028.

**Depois do corte (v1.0.0, 2026-10-12):** A reescrita terminou na R7: o jar sobe o `CofreApplication`, e o código antigo saiu (ADR-0022).

## Contexto
O ADR-0014 muda todas as peças do domínio: transação, categoria, favorecido, regra, histórico
e leituras. Os dados atuais não restringem o desenho (um mês importado; o Pluggy trará o
histórico de novo), e o PDF deixa de ser fonte ativa.

Até aqui o trabalho foi feito em commits direto na `main`, sem CI nem releases, e os testes
foram escritos junto com o código, sem uma estratégia por camada. O stemma (repositório irmão)
passou por uma reescrita com plano por fases, PRs, CI e releases, e o modelo funcionou; ele é a
referência de processo, com a diferença de que lá foi um repositório novo e aqui é o mesmo.

## Decisões

### 1. Reescrita lado a lado na `main`
- **O código novo nasce em pacotes por contexto**, sem tocar nos atuais:

  | Contexto | Pacote | O que tem |
  |---|---|---|
  | Livro | `dev.financas.ledger` | contas (inclusive categorias), transações, lançamentos, âncoras de saldo |
  | Classificação | `dev.financas.classification` | favorecidos, regras, `Classifier`, resolução, revisão, sugestões |
  | Fontes | `dev.financas.sources` | conexões, registros de origem, conciliação, Pluggy |
  | Análise | `dev.financas.insights` | Mês, Transações, Conta, Tendências, Recorrentes, A fazer |
  | Histórico | `dev.financas.history` | lotes, antes/depois, desfazer (ADR-0010 generalizado) |
  | Aplicação | `dev.financas.boot` | classe de entrada, configuração, banco, backup |

  Cada contexto tem `domain`, `application`, `infra` e `web`, com sub-pacotes por agregado
  (ADR-0001).
- **O app atual não enxerga o novo.** O `WebApplication` varre só `dev.financas.domain`,
  `.application`, `.infra` e `.presentation.web`; os pacotes novos ficam fora.
- **O app novo tem classe de entrada, banco e migrações próprios:** `dev.financas.boot.CofreApplication`
  (varredura explícita dos pacotes novos), `~/.financas/cofre.db`, migrações em
  `db/cofre` começando do V1, porta 8082 em desenvolvimento. O app atual continua sendo o do
  jar e funcionando com o `financas.db` até o corte.
- **O novo não depende do antigo**, nem para reaproveitar uma classe. A lógica que vale é
  portada (copiada e reescrita nas regras novas), guiada por `docs/plan/reescrita/referencia-v1.md`:
  "porte a lógica, não a estrutura".
- **No corte (fase R7)** o jar passa a subir o `CofreApplication`, o que der do `financas.db` é
  migrado (categorias, favorecidos, regras) e os pacotes, migrações e testes antigos são
  apagados.
- O front atual continua servindo o app atual. O front do app novo é adaptado na R6.

### 2. Pluggy é a primeira fonte
A versão nova não porta o leitor do PDF. A R4 conecta o Pluggy direto; o PDF de agosto fica no
banco antigo.

### 3. Estratégia de testes

| Camada | Como | Ferramenta |
|---|---|---|
| **Domínio** | **TDD estrito**: teste antes, vermelho → verde → refatorar. Sem Spring, sem banco, sem mocks: o domínio é puro. Builders de dados de teste por contexto | JUnit 5, AssertJ |
| **Invariantes** | Testes de propriedade para o que vale sempre: toda transação soma zero; o saldo é a soma dos lançamentos; desfazer volta ao estado anterior; reaplicar regras é idempotente | **jqwik** |
| **Persistência** | Ida e volta de cada agregado, restrições e gatilhos (histórico só de inclusão) | SQLite + Flyway |
| **Fluxos** | Integração ponta a ponta **via HTTP**, um teste por fluxo de usuário (sincronizar → revisar → juntar → desfazer → Mês), não por endpoint | Spring Boot test + SQLite dedicado |
| **Fontes** | Tradutores com fixtures do Pluggy (da documentação e, depois, gravadas do ambiente real, anonimizadas); cliente HTTP contra um servidor falso | JUnit, servidor HTTP do JDK |
| **Arquitetura** | Regras deste ADR e do `CLAUDE.md` verificadas por teste (item 4) | **ArchUnit** |
| **Front** | Funções puras e componentes | Vitest |

**SQLite dedicado, não H2.** O H2 testaria outro banco. O Cofre depende de comportamento do
SQLite: decimal em `TEXT`, gatilhos que recusam `UPDATE`/`DELETE` no histórico, WAL,
`VACUUM INTO` e migrações escritas para ele. Para não pagar o Flyway a cada teste, um
**banco-modelo** é migrado uma vez por execução e copiado para cada teste de integração.

Casos de uso (`application`) são cobertos pelos **testes de fluxo**, não por testes com mocks de
repositório: mock de repositório testa a implementação, não o comportamento.

### 4. Regras verificadas pelo ArchUnit
- `..domain..` não depende de Spring, JDBC, Jackson nem de `..infra..`/`..web..`.
- `..application..` não depende de `..infra..` nem de `..web..`.
- Dependências entre contextos: `ledger` não depende de nenhum outro; `classification` →
  `ledger`; `sources` → `ledger`; `insights` → `ledger`, `classification`; `history` não depende
  de nenhum (os outros o usam); `boot` monta tudo.
- Nenhum pacote novo depende de `dev.financas.domain`, `.application`, `.infra` ou
  `.presentation` (o código antigo).

### 5. Processo de trabalho (como no stemma)
- **Uma branch por tarefa**, com o prefixo do tipo: `feat/`, `fix/`, `docs/`, `refactor/`,
  `test/`, `chore/`, `perf/` (ex.: `feat/r1-livro-dominio`).
- **PR com squash merge.** O título do PR é o commit na `main`, em **Conventional Commits** e em
  português (`feat: livro em partida dobrada (R1)`), validado no CI.
- **CI** (`.github/workflows/ci.yml`) em todo PR e em todo push na `main`: `mvn -B install`
  (backend, front, testes dos dois lados) e a checagem do título do PR. O repositório é privado
  e o plano gratuito não oferece proteção de branch; **CI verde antes do merge é regra do
  `CLAUDE.md`**, não trava do GitHub.
- **Releases** com o `release-please` (`.github/workflows/release.yml`): ele mantém um PR de
  release com o bump (SemVer) e o `CHANGELOG.md`, gerados dos títulos dos PRs; ao mergear, cria a
  tag `vX.Y.Z` e a GitHub Release com o `financas-X.Y.Z.jar` e o SHA256. A versão fica no
  `pom.xml` e no `front/package.json`.
- **Versões:** as fases da reescrita saem como `0.x`; **o corte (R7) é a `v1.0.0`**.
- **Fases** em `docs/plan/`, cada uma com escopo, fora do escopo, checklist, critério de pronto e
  **handoff**. Checklist, handoff e a tabela de status são atualizados **no PR da fase**. O que
  surgir depois do merge vira na hora um PR `docs:` à parte.
- Cada fase começa numa sessão nova com o prompt de `docs/plan/prompt-de-sessao.md`: plano
  primeiro, implementação depois da aprovação.
- Decisão de arquitetura nova ou mudada → ADR.

## Consequências
- O app em uso não quebra durante a reescrita; o corte é um passo só, com a v1.0.0.
- Dois apps no mesmo jar até o corte: há código duplicado de propósito (conversões do SQLite,
  backup), porque o novo não pode depender do antigo.
- O CI consome minutos do plano gratuito (um `mvn install` leva uns 5 minutos); cabe com folga no
  volume de um projeto pessoal.
- O processo fica mais pesado (branch, PR, CI para cada mudança), em troca de histórico legível,
  changelog automático e releases que o servidor caseiro poderá instalar.
- Os testes de fluxo via HTTP exigem que cada fase entregue a sua API junto com o domínio; a R6
  é só o front.

## Referências
- Stemma: `docs/decisions/0007-processo-de-release.md`, `docs/plan/`, `docs/reference-v1.md`,
  `CLAUDE.md`, `.github/workflows/`.
- ADR-0014 (o modelo), ADR-0009 (backup antes de migrar), ADR-0010 (histórico).
