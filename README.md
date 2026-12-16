<div align="center">

# Cofre

**Know where your money goes.** A personal finance app built on a double-entry ledger, fed by Open
Finance, that learns from your corrections and runs on your own PC.

[![CI](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml)
[![Harness score](https://github.com/Arthur-Luciani/financas/raw/badges/harness-score.svg)](https://github.com/Arthur-Luciani/financas/actions/workflows/harness-score.yml)
![Java 25](https://img.shields.io/badge/Java-25-b07219?logo=openjdk&logoColor=white)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6db33f?logo=springboot&logoColor=white)
![Angular 22](https://img.shields.io/badge/Angular-22-dd0031?logo=angular&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-local-003b57?logo=sqlite&logoColor=white)
[![License: view only](https://img.shields.io/badge/license-view%20only-lightgrey)](LICENSE)

English · [Português](README.pt-BR.md)

<img src=".github/readme/mes.png" alt="The Month screen: spending by category, income, what was left and what was out of the ordinary" width="860">

<sub>All screenshots come from the built-in demo mode: a made-up person, a made-up bank, made-up stores.</sub>

</div>

## What it does

Cofre (Portuguese for *safe*) pulls accounts and transactions from the bank through
[Pluggy](https://pluggy.ai) (Brazilian Open Finance), records every one of them in a **double-entry
ledger** and sorts each one into a category. Whatever it cannot work out lands in a monthly **review**,
where one keystroke accepts its guess, and each choice you make teaches it something for next time.

On top of the ledger sit the readings: the **Month** (where it went, what came in, what was left), the
account and its balance curve, **Trends** across months, **Recurring** bills and a short "to do" list.

| Review: a guess with its reason | Accounts: the balance, checked against the bank |
|---|---|
| <img src=".github/readme/revisao.png" alt="Review screen with a category guess and the reason for it"> | <img src=".github/readme/inicio.png" alt="Accounts screen with today's balance and the day-by-day curve"> |

## Why it is different

- **A real ledger, not a spreadsheet.** Every transaction is two or more entries that sum to zero.
  Categories are accounts, so a transfer between your own accounts or a refund is never mistaken for
  spending, and the balance is always the sum of the entries, checked against what the bank reports.
- **Facts and decisions never mix.** What the bank sent is stored as it came and only changes when the
  bank revises it. Your decisions (category, name, note, "out of the ordinary") live on top of it.
- **Everything can be undone.** Each decision is a change set with a before and an after, and the history
  screen undoes any of them.
- **Predictable classification.** Rules ordered by how specific they are, payees that remember, and a
  preview of what a rule will change before you save it. A rule is only suggested after three manual
  choices that agree.
- **Your data stays home.** One jar with a SQLite file, installed as a Windows service and bound to
  `127.0.0.1`. The phone opens it as a PWA over your private [Tailscale](https://tailscale.com) network,
  with no cloud account in between. Order emails are read by a local model ([Ollama](https://ollama.com)).

## How it fits together

### What happens to a transaction

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/vida-de-uma-transacao-escuro.svg">
  <img src=".github/readme/vida-de-uma-transacao-claro.svg" width="960" alt="The life of a transaction in six numbered steps: it arrives from the bank through Open Finance and Pluggy; sources reconciles it; the ledger records two entries that sum to zero and checks the balance against the bank; classification, by a payee rule or by you, turns the counterpart into a category; history keeps the decision as an undoable change set; insights adds it to the month.">
</picture>

1. **Arrives** from your bank, through Open Finance and Pluggy.
2. **Reconciled** by `sources` with what Cofre already knows, so nothing is counted twice.
3. **Recorded** in the `ledger` as two entries that sum to zero. The balance is checked against the bank's.
4. **Classified**: a payee rule picks the category, or you do, with one key, in the monthly review.
5. **Kept** in `history` as a change set you can undo.
6. **Counted** by `insights` in the month, the trends and the recurring bills.

More in [`docs/dominio.md`](docs/dominio.md).

### Inside the code

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/por-dentro-do-codigo-en-escuro.svg">
  <img src=".github/readme/por-dentro-do-codigo-en-claro.svg" width="960" alt="Inside the code: the contexts and their dependencies (ledger at the center; classification, sources and insights depend on it; insights also on classification; all use history; boot wires everything), and one context opened in rings: domain in plain Java at the center, application with use cases and ports, web and infra outside. Every build checks the arrows with ArchUnit, that every transaction sums to zero with jqwik, and the front-end types against the OpenAPI contract.">
</picture>

One Spring Boot app, split into contexts that may only depend on each other the way the arrows show. Inside
each one, the rules live in a plain-Java `domain`, and the outside world comes in through ports. More in
[`docs/dominio.md`](docs/dominio.md#2-contextos-e-pacotes) and [ADR-0015](docs/adr/0015-reescrita-lado-a-lado-testes-e-processo.md).

### Where it runs, and what leaves your PC

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-cofre-e-o-mundo-escuro.svg">
  <img src=".github/readme/o-cofre-e-o-mundo-claro.svg" width="960" alt="The Windows PC holds the Cofre service on 127.0.0.1:7320, its SQLite file and a local Ollama model. Pluggy delivers accounts and transactions, Gmail is searched for the amount and dates of a spending and delivers the order emails, read-only, GitHub Releases announces new versions, BrasilAPI receives only a company tax number and returns the company details, and the phone opens the app over Tailscale.">
</picture>

The service, the SQLite file and the Ollama model that reads order emails stay inside the dashed frame.

- **Comes in:** accounts, transactions and balances from Pluggy (every hour, and when you ask); order emails
  from Gmail, read-only, never changed; new versions from GitHub Releases (every 6 hours).
- **Goes out:** a payee's company tax number (CNPJ), to BrasilAPI, which answers with the company's name and
  main activity. And, with order emails turned on, a spending's amount and dates, as a search in your own Gmail.
  Nothing else.
- **Reaches it from outside:** only your phone, over your Tailscale network. The service listens on
  `127.0.0.1` only.

## Try it

- **Install:** download `Cofre-Setup-vX.Y.Z.exe` from the latest
  [release](https://github.com/Arthur-Luciani/financas/releases) and run it. The same installer updates,
  and the app offers new versions itself. Everything about the installed app (ports, folders, logs,
  rollback) is in [`docs/operacao.md`](docs/operacao.md).
- **Demo:** the same jar has a `demo` profile with seven months of an invented life, isolated from real
  data. A tour of what to show is in [`docs/desenvolvimento.md`](docs/desenvolvimento.md#demonstração).

## Develop

```bash
cd back && mvn clean install        # front + back, all tests (JDK 25; Maven fetches Node)
java -jar target/financas.jar       # http://localhost:8081, data in ~/.financas
```

Environment, frontend dev server, tests and the release flow: [`docs/desenvolvimento.md`](docs/desenvolvimento.md).
API routes: [`docs/api.md`](docs/api.md); the formal contract is
[`contrato/openapi.json`](contrato/openapi.json), generated from the backend, and the frontend types are
generated from it.

## How it is built

Cofre is written mostly by AI agents ([Claude Code](https://claude.com/claude-code)) under a strict,
written process. The docs are the contract the agents work against, so they are kept short, current and
checked by a script.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-piloto-en-escuro.svg">
  <img src=".github/readme/o-piloto-en-claro.svg" width="960" alt="The Piloto in three lanes: you, GitHub and the cloud. You put the stage contracts into the issue; piloto.yml sends each stage to a Claude Code session in the cloud; the agent works and the pull request goes up to GitHub; CI and the contract check approve it, it becomes a commit on entrega/N and the issue gets its tick. When a stage stops, the question goes up to you and the answer comes back down. At the end, the final pull request goes to main, and you merge it.">
</picture>

Large work runs on its own, one stage at a time (the *Piloto*):

1. **You prepare** the issue: one contract per stage (what to do, when to stop, when it is done).
2. **`piloto.yml` sends** the next stage to a fresh Claude Code session in the cloud.
3. **The agent works** and opens the stage's PR.
4. **CI and the contract check approve it**: it becomes a commit on `entrega/N`, the issue gets its tick, and
   the next stage starts.
5. **You merge** the final PR into `main`.

When a stage hits something its contract doesn't cover, the agent asks you on the issue (the **?**) and waits.
More in [`docs/plan/fluxo-autonomo.md`](docs/plan/fluxo-autonomo.md).

- **Every piece of work starts as an issue** with one type label, and every PR needs green CI (build and
  tests, the docs check, end-to-end journeys). Releases come out of release-please, and the app updates
  itself from them with one click ([`docs/operacao.md`](docs/operacao.md#atualizar-pelo-app)).
- **45 architecture decision records** in [`docs/adr/`](docs/adr/README.md), with a short reading order
  for the ones that matter.
- **Tests as guardrails:** TDD in the domain; property tests with jqwik (every transaction sums to zero,
  undo restores the state, rules are idempotent); HTTP flow tests over a real SQLite database; ArchUnit;
  Error Prone; weekly mutation testing with PIT; Playwright journeys with axe accessibility checks.
- **Places where the code guesses** (heuristics) are listed in [`docs/heuristicas.md`](docs/heuristicas.md),
  each with its decision record.

## References

The model came out of a study of how accounting systems and personal finance apps solve the same
problems ([`docs/estudos/redesign/03-referencias.md`](docs/estudos/redesign/03-referencias.md)). The main
sources:

- Martin Fowler, [*Accounting Patterns*](https://martinfowler.com/apsupp/accounting.pdf) and
  *Analysis Patterns*: accounts, entries, posting rules, source data separate from processing.
- David Ellerman, [*On Double-Entry Bookkeeping: The Mathematical Treatment*](https://arxiv.org/abs/1407.1898).
- Eric Evans, *Domain-Driven Design*, and Vaughn Vernon, *Implementing Domain-Driven Design*: bounded contexts.
- [Beancount](https://beancount.github.io/docs/) and plain-text accounting: balance assertions (the
  "anchors" here) and transfers that are not spending.
- [TigerBeetle](https://docs.tigerbeetle.com/coding/data-modeling/) and
  [Modern Treasury](https://docs.moderntreasury.com/docs/transaction-status-and-balances): pending vs.
  posted, immutable facts.
- Firefly III, Actual Budget, YNAB and Maybe: how personal finance apps handle transfers, refunds and
  credit cards.
- [Open Finance Brasil](https://github.com/OpenBanking-Brasil/areadesenvolvedor) and the
  [Pluggy docs](https://docs.pluggy.ai/docs/transactions).

## Docs

| | |
|---|---|
| [`docs/README.md`](docs/README.md) | map of the docs: what is current and what is a record |
| [`docs/dominio.md`](docs/dominio.md) | how Cofre works: domain, contexts, tables |
| [`docs/desenvolvimento.md`](docs/desenvolvimento.md) | build, run, test, demo, release |
| [`docs/operacao.md`](docs/operacao.md) | the installed app, CI and the agent setup |
| [`docs/adr/`](docs/adr/README.md) | architecture decisions and why |
| [`CLAUDE.md`](CLAUDE.md) | the rules every change follows (written for agents, read by humans too) |

The docs and the interface are in Brazilian Portuguese.

## License

All rights reserved. The code is published **for viewing only**: you may read it, but not use, copy,
modify or distribute it. See [`LICENSE`](LICENSE).
