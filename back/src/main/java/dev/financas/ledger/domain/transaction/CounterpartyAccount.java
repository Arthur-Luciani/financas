package dev.financas.ledger.domain.transaction;

/** A conta da contraparte, como a fonte informou. Qualquer parte pode faltar. */
public record CounterpartyAccount(String bank, String branch, String number) {
}
