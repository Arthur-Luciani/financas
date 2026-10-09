package dev.financas.ledger.domain.account;

/** O que é de cada tipo de conta, fora das colunas comuns (ADR-0014, item 2). */
public sealed interface AccountDetails permits BankDetails {
}
