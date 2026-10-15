# Redesenho do domínio: material de estudo

> **Status:** material para pensar, não plano de refatoração. Escrito em 2026-10-08, antes da
> integração com o Pluggy (Open Finance). Nada aqui é decisão: as decisões viram ADRs.
>
> **Decidido no [ADR-0014](../../adr/0014-livro-em-partida-dobrada.md) (2026-10-09):** partida
> dobrada completa (e não o híbrido do documento 4, D3), categorias como contas de despesa e
> receita, natureza derivada das contas, fontes separadas do domínio, PDF fora como fonte ativa,
> pendentes no Mês. Cartão e aplicação automática ficam para depois.

## O problema

O Cofre nasceu em cima de **uma fonte** (o PDF mensal do Santander) e o domínio foi
desenhado a partir dela. O extrato virou a espinha do modelo:

- a transação **pertence a um extrato** e é identificada pela posição da linha no PDF;
- a **conta não existe**: é um texto dentro do extrato (`santander:0938/01.027295-4`);
- o **saldo** só existe nas bordas do documento (saldo inicial e final do mês);
- os **meses que existem** são os meses importados;
- o **tipo** da transação é o vocabulário do Santander traduzido (`PIX_SENT`,
  `INVESTMENT_YIELD`…), e decide categorização, resumo do mês e telas;
- a **natureza** da operação (entrada, transferência própria, estorno) virou uma
  **categoria** ("Não é gasto").

A tese que deveria ter guiado o desenho, e que este material tenta reconstruir, é outra:

> **O Cofre é um sistema financeiro pessoal. Contas têm lançamentos; lançamentos formam
> operações; operações são classificadas. O extrato em PDF, o Pluggy e qualquer outra
> coisa são *fontes*: elas informam fatos sobre as contas, e o domínio não sabe de onde
> vieram.**

O que já existe de bom (categorias, favorecidos, regras, histórico, recorrentes,
tendências) precisa ser **preservado**. O que muda é o chão em que isso está apoiado.

## Como ler

| # | Documento | Pergunta que responde |
|---|---|---|
| 1 | [Inventário de comportamentos](01-inventario-de-comportamentos.md) | O que o Cofre faz hoje, e o que é domínio × particularidade da fonte? |
| 2 | [Mapa do acoplamento](02-mapa-do-acoplamento.md) | Onde exatamente a importação vazou para o domínio, e o que isso impede? |
| 3 | [Referências](03-referencias.md) | O que a academia, os ledgers e os apps de finanças pessoais dizem? |
| 4 | [Conceitos e trade-offs](04-conceitos-e-tradeoffs.md) | Quais são as decisões de modelagem, com alternativas e custos? |
| 5 | [Esboço de modelo](05-esboco-de-modelo.md) | Como ficaria um modelo pensado no domínio, com os casos reais? |

Quem tiver pouco tempo: o **README**, a seção "Resumo" do documento 2 e o documento 5.

## Vocabulário proposto

Os termos abaixo são usados em todo o material. Eles são **propostas**; alguns substituem
nomes atuais.

| Termo | Inglês (código) | O que é | Hoje |
|---|---|---|---|
| **Conta** | `Account` | Um lugar onde o seu dinheiro (ou a sua dívida) está: conta corrente, poupança, cartão, aplicação, carteira | texto dentro do `Statement` |
| **Lançamento** | `Entry` | Um fato numa conta: "nesta data, este valor entrou/saiu desta conta". É o que a instituição informa | `Transaction` (os fatos dela) |
| **Operação** | `Operation` (ou `Transaction`) | A interpretação econômica: um gasto, uma receita, uma transferência entre contas suas, o pagamento da fatura. Agrupa 1 ou mais lançamentos | `Transaction` (as decisões dela) |
| **Natureza** | `Nature` | O tipo econômico da operação: gasto, receita, transferência, pagamento de fatura, aplicação/resgate, estorno, tarifa… | parte do `TransactionKind` + categoria "Não é gasto" |
| **Meio** | `Channel` / `Method` | Como o dinheiro andou: Pix, TED, boleto, débito, crédito | parte do `TransactionKind` |
| **Contraparte** | `Counterparty` | Quem está do outro lado: pessoa, empresa, ou você mesmo | texto `counterparty` + `Payee` |
| **Âncora de saldo** | `BalanceAssertion` | "Em tal data, o saldo desta conta era X", segundo uma fonte | saldo inicial/final do `Statement` |
| **Fonte** | `Source` | De onde vêm os fatos: PDF do Santander, Pluggy, digitação | o próprio extrato |
| **Registro de origem** | `SourceRecord` | O dado bruto como a fonte entregou (linha do PDF, JSON do Pluggy), guardado para sempre | `raw_text`, `statement_file` |
| **Conciliação** | `Reconciliation` | Casar registros de origem com lançamentos (dedupe, pendente→efetivado, PDF × Pluggy) e conferir saldos | `StatementMatcher`, `checkBalances` |

## O que ficou de fora

- Orçamento (metas por categoria), investimentos com cotas e preços, multi-moeda,
  múltiplos usuários. O modelo deixa espaço, mas não detalha.
- A interface. O material é sobre o domínio; as telas atuais são usadas só como
  comportamentos a preservar.
- Um plano de migração. Ele depende das decisões do documento 4.
