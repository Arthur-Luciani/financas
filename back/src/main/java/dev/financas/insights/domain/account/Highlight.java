package dev.financas.insights.domain.account;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Uma transação para marcar na curva: entrada (menos rendimento e estorno) ou extraordinária.
 *
 * @param date   a data do lançamento na conta
 * @param amount o efeito na conta, no sinal da classe
 */
public record Highlight(Long transactionId, LocalDate date, String name, BigDecimal amount, boolean extraordinary) {
}
