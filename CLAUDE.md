# CLAUDE.md

Guia para o Claude Code (e humanos) trabalhando neste repositório. Leia inteiro no início de
cada sessão.

## O que é

**Cofre** (repositório e pacotes `financas`): app pessoal, de um usuário, para saber para onde
vai o dinheiro. Roda local (Spring Boot + Angular num jar, SQLite em `~/.financas/`).

O Cofre está numa **reescrita lado a lado** (ADR-0014 e ADR-0015): o domínio passa a ser um livro
em partida dobrada, com as fontes (Pluggy) separadas do domínio. Até o corte (fase R7) convivem:

| | App atual (v0, em uso) | App novo (em construção) |
|---|---|---|
| Entrada | `dev.financas.presentation.web.WebApplication` (o do jar) | `dev.financas.boot.CofreApplication` |
| Pacotes | `dev.financas.{domain,application,infra,presentation}` | `dev.financas.{ledger,classification,sources,insights,history,boot}` |
| Banco | `~/.financas/financas.db`, migrações `db/migration` | `~/.financas/cofre.db`, migrações `db/cofre` |
| Porta | 8081 | 8082 (dev) |
| Fonte de dados | PDF do Santander | Pluggy (Open Finance) |
| Front | sem tela desde a R6 (jar anterior em `~/.financas/financas-v0.jar`) | `front/`, contrato em `front/src/app/api/` (ADR-0020) |

**O app atual é referência de lógica, não de estrutura** (`docs/plan/referencia-v1.md`). Só
recebe correção se algo quebrar em uso.

## Onde está cada coisa

| O quê | Onde |
|---|---|
| Plano e status das fases | `docs/plan/README.md` (comece por aqui) |
| Fase atual: escopo, checklist, critério de pronto, handoff | `docs/plan/R*.md` |
| Decisões de arquitetura (e o porquê) | `docs/adr/` |
| O modelo novo | `docs/adr/0014-livro-em-partida-dobrada.md` |
| Estratégia de reescrita, testes e processo | `docs/adr/0015-reescrita-lado-a-lado-testes-e-processo.md` |
| Estudo que levou ao modelo | `docs/redesign/` |
| Lógica do app atual a portar | `docs/plan/referencia-v1.md` |
| Prompt padrão das sessões | `docs/plan/prompt-de-sessao.md` |
| Como o app atual funciona | `docs/dominio.md`, `README.md` |
| Protótipo visual | Claude Design, projeto "Financas", arquivo `Cofre v3` |

## Arquitetura do app novo

```
back/src/main/java/dev/financas/
  ledger/          Livro: contas (inclusive categorias), transações, lançamentos, âncoras
  classification/  favorecidos, regras, Classifier, resolução, revisão, sugestões
  sources/         conexões, registros de origem, conciliação, cliente do Pluggy
  insights/        Mês, Transações, Conta, Tendências, Recorrentes, A fazer
  history/         lotes, antes/depois, desfazer
  boot/            CofreApplication, configuração, banco, backup
    cada contexto: domain/ application/ infra/ web/, com sub-pacotes por agregado
back/src/main/resources/db/cofre/   migrações Flyway do app novo (V1…)
front/src/app/                      Angular 21 (adaptado ao app novo na R6)
```

Dependências entre contextos: `ledger` não depende de ninguém; `classification` → `ledger`;
`sources` → `ledger`; `insights` → `ledger`, `classification`; todos podem usar `history`;
`boot` monta tudo. O ArchUnit verifica.

## Regras (não negociáveis)

**Domínio**
- `domain` é Java puro: sem Spring, JDBC, Jackson, sem `infra` nem `web`. Entidades imutáveis
  (mudanças devolvem nova instância), validações no construtor.
- **Toda transação soma zero.** Nenhum caso de uso grava transação desequilibrada; o domínio
  recusa.
- Dinheiro é `BigDecimal` (escala 2) no domínio e `TEXT` decimal no SQLite. Nunca `double`.
- Sinal pela classe da conta (ADR-0014, item 1): ativo e despesa crescem no positivo; passivo,
  receita e patrimônio, no negativo. Sem campo débito/crédito.
- A natureza da operação (gasto, receita, transferência…) é **derivada** das contas, nunca
  guardada.
- Fato (lançamento numa conta acompanhada, vindo da fonte) e decisão (contrapartida, nome,
  anotação, extraordinário) não se misturam: fato só muda por revisão vinda da fonte.
- Toda decisão passa por um lote do histórico; mudar decisão fora de um lote é erro.
- O domínio não conhece Pluggy, PDF, extrato nem nenhum vocabulário de fonte. A tradução fica em
  `sources`.

**Código e camadas**
- `web` só valida entrada, chama um caso de uso e serializa a saída.
- `application` define os ports (repositórios, relógio, cliente externo); `infra` implementa.
- O código novo **não importa nada** dos pacotes antigos. Lógica reaproveitada é portada.
- Datas: `LocalDate` para datas de negócio, `Instant` para registro; o `Clock` é injetado.
- Mudança de schema = migração Flyway nova em `db/cofre`. Migração publicada não é editada.
- Constantes de domínio (classes de conta, contas de sistema, meios) definidas uma vez.
- Mensagens ao usuário em português do Brasil, com acentuação correta. Código, identificadores e
  comentários seguem o estilo do código ao redor.

**Testes** (ADR-0015, item 3)
- **Domínio em TDD**: o teste vem antes do código. Sem mocks no domínio.
- Invariantes com **jqwik** (soma zero, saldo = soma dos lançamentos, desfazer, idempotência).
- **Fluxos via HTTP** com Spring Boot test e **SQLite dedicado** (banco-modelo copiado por
  teste). Nunca H2. Casos de uso são cobertos pelos fluxos, sem mock de repositório.
- Tradutores do Pluggy com fixtures; nunca chamar o Pluggy de verdade nos testes.
- Regras de arquitetura no ArchUnit; não desligue uma regra para passar, corrija o código.

**Dados pessoais**
- Nada de dado real no repositório: bancos em `~/.financas/`, credenciais do Pluggy fora do
  repositório (`PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET` ou `~/.financas/pluggy.properties` com
  `clientId`, `clientSecret`, `itemId` e `since`, o início do histórico; ADR-0018 e ADR-0021), extratos e respostas gravadas em `amostras/`
  (no `.gitignore`). Fixtures do Pluggy são anonimizadas antes do commit.
- Teste nenhum lê as credenciais da máquina nem chama o Pluggy: o `FlowTest` desliga o agendador e
  as credenciais; as Fontes usam o `FakePluggy`. Contexto de teste novo fora do `FlowTest` repete as
  mesmas propriedades (veja o `UndoPropertyTest`).

**Processo** (ADR-0015, item 5)
- Uma branch por tarefa (`feat/`, `fix/`, `docs/`, `refactor/`, `test/`, `chore/`, `perf/`), PR com
  squash merge, título em Conventional Commits em português.
- **CI verde antes do merge.** O repositório não tem proteção de branch: a regra é esta.
- Antes de mudanças transversais, liste tudo o que será afetado e só depois implemente.
- Ao terminar uma fase: checklist, critério de pronto verificado, **handoff** e tabela de status em
  `docs/plan/README.md`, tudo **no PR da fase**. O que ficar para depois do merge vira na hora um
  PR `docs:` à parte.
- Item fora do escopo descoberto durante a fase → "Pendências descobertas" no handoff, não
  implementar.
- Decisão de arquitetura nova ou mudada → ADR em `docs/adr/`.
- `docs/dominio.md` descreve o que existe; só muda quando o código muda.

## Comandos

```powershell
cd back
mvn clean install                                  # front + back, todos os testes
mvn install -Dskip.installnodenpm -Dskip.npm       # só o back
mvn test -Dtest='dev.financas.ledger.**'           # testes de um contexto
cd ../front; npm test                              # testes do front (Vitest)
```

- JDK 25: o `java` do PATH desta máquina é o 23; o Maven usa o JDK certo via `JAVA_HOME`
  (`C:\Users\Dell\.jdks\temurin-25.0.2`).
- App atual: `subir-financas.bat` (porta 8081). App novo em dev: `subir-cofre-dev.bat` (porta
  8082, mesmo jar do `mvn install`, `GET /api/health`).
- Teste de fluxo do app novo: estenda `dev.financas.boot.support.FlowTest` (banco-modelo copiado
  por classe, cliente HTTP em `client()`).
