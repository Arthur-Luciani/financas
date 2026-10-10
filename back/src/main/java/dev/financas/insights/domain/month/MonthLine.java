package dev.financas.insights.domain.month;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Uma transação dentro de uma parte do Mês (uma transação dividida aparece em cada parte).
 *
 * @param date        a data da operação
 * @param amount      o que conta na parte: no gasto, positivo (o reembolso, negativo); na receita,
 *                    positivo
 * @param provisional o lançamento ainda está pendente no banco (ADR-0014, item 10)
 */
public record MonthLine(Long transactionId, LocalDate date, String name, BigDecimal amount, boolean extraordinary,
		boolean provisional) {
}
