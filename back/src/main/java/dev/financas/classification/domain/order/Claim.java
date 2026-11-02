package dev.financas.classification.domain.order;

import java.time.LocalDate;

/** O que a busca de uma transação achou, para o desempate entre transações que disputam o mesmo pedido. */
public record Claim(long transactionId, LocalDate date, SearchOutcome outcome) {
}
