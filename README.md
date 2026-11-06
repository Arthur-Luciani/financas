<div align="center">

# Cofre

**Know where your money goes.** A personal finance app built on a double-entry ledger, fed by Open
Finance, that learns from your corrections and runs on your own PC.

[![CI](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Arthur-Luciani/financas/actions/workflows/ci.yml)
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

| Review: a guess with its reason | Home: the balance, checked against the bank |
|---|---|
| <img src=".github/readme/revisao.png" alt="Review screen with a category guess and the reason for it"> | <img src=".github/readme/inicio.png" alt="Home screen with today's balance and the day-by-day curve"> |

## Why it is different

- **A real ledger, not a spreadsheet.** Every transaction is two or more entries that sum to zero.
  Categories are accounts, so a transfer between your own accounts or a refund is never mistaken for
  spending, and the balance is always the sum of the entries, checked against what the bank reports.
- **Facts and decisions never mix.** What the bank sent is stored as it came and only changes when the
  bank revises it. Your decisions (category, name, note, "out of the ordinary") live on top of it.
- **Everything can be undone.** Each decision is a batch with a before and an after, and the history
  screen undoes any of them.
- **Predictable classification.** Rules ordered by how specific they are, payees that remember, and a
  preview of what a rule will change before you save it. A rule is only suggested after three manual
  choices that agree.
- **Your data stays home.** One jar with a SQLite file, installed as a Windows service and bound to
  `127.0.0.1`. The phone opens it as a PWA over your private [Tailscale](https://tailscale.com) network,
  with no cloud account in between. Order emails are read by a local model ([Ollama](https://ollama.com)).

## How it fits together

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/vida-de-uma-transacao-escuro.svg">
  <img src=".github/readme/vida-de-uma-transacao-claro.svg" width="960" alt="The life of a transaction: it arrives from the bank through Open Finance and Pluggy, sources reconciles it, the ledger records two entries that sum to zero (the checking account and an unclassified counterpart), classification turns the counterpart into a category, history records the decision as an undoable batch, and insights adds it to the month.">
</picture>

The life of a transaction, left to right: it arrives from the bank through Open Finance and Pluggy;
`sources` reconciles it with what it already knows; the `ledger` records two entries that sum to zero, the
checking account and a counterpart still *to classify* (hatched); `classification` turns that counterpart
into a category through a rule, a payee or your review; `history` keeps the decision as a batch that can
be undone; and `insights` adds it to the month.

The backend is one Spring Boot app split into bounded contexts (`ledger`, `classification`, `sources`,
`insights`, `history`), each with `domain`, `application`, `infra` and `web` layers. The domain is plain
Java, with immutable entities and invariants checked in the constructor. ArchUnit keeps the dependencies
pointing the right way. The full map, with the tables, is in [`docs/dominio.md`](docs/dominio.md).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-cofre-e-o-mundo-escuro.svg">
  <img src=".github/readme/o-cofre-e-o-mundo-claro.svg" width="960" alt="The Windows PC holds the Cofre service on 127.0.0.1:7320, its SQLite file and a local Ollama model. Pluggy delivers accounts and transactions, Gmail delivers order emails read-only, GitHub Releases announces new versions, BrasilAPI receives only a company tax number, and the phone opens the app over Tailscale.">
</picture>

Everything inside the dashed frame stays on the PC: the service, the SQLite file and the Ollama model that reads
order emails. What crosses the frame: Pluggy delivers accounts and transactions (every hour and on demand), Gmail
is read over IMAP and never changed, only the company tax number (CNPJ) goes to BrasilAPI, GitHub Releases tells
the app about new versions, and the phone reaches the service through your Tailscale network.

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
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/o-piloto-escuro.svg">
  <img src=".github/readme/o-piloto-claro.svg" width="960" alt="An issue prepared with one contract per stage; piloto.yml starts an agent session per stage; each session opens a pull request that CI and conferir-contrato must approve before it is squash-merged into entrega/N and ticked; a stop condition makes the session ask the person and wait; with every stage ticked, a final pull request goes to main and the person merges it.">
</picture>

Large work runs on its own (the *Piloto*): you prepare an issue with a contract per stage; `piloto.yml` starts a
fresh agent session for each stage; the session opens a PR, and only when CI and `conferir-contrato` approve it
is it squash-merged into the delivery branch and ticked. When a stage hits one of its "stop if" conditions, the
session asks you on the issue and waits. With every stage ticked, a final PR goes to `main`, and that merge is
always yours.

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
