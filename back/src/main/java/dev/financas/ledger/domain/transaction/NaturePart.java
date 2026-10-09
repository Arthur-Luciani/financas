package dev.financas.ledger.domain.transaction;

import java.math.BigDecimal;

/**
 * Uma parte da transação e a sua natureza: uma transação dividida entre gasto e transferência
 * tem duas partes.
 *
 * @param amount o valor da parte, sempre positivo (a direção sai do sinal dos lançamentos)
 */
public record NaturePart(Nature nature, BigDecimal amount) {
}
