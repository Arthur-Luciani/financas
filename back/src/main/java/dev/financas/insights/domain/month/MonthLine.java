package dev.financas.insights.domain.month;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.financas.ledger.domain.transaction.Channel;
import org.jspecify.annotations.Nullable;

/**
 * Uma transação dentro de uma parte do Mês (uma transação dividida aparece em cada parte).
 *
 * @param date        a data da operação
 * @param amount      o que conta na parte: no gasto, positivo (o reembolso, negativo); na receita,
 *                    positivo
 * @param provisional o lançamento ainda está pendente no banco (ADR-0014, item 10)
 * @param note        a anotação do usuário; nula se não há
 * @param channel     o meio do lançamento de fato (Pix, débito…); nulo se não há
 */
public record MonthLine(Long transactionId, LocalDate date, String name, BigDecimal amount, boolean extraordinary,
		boolean provisional, @Nullable String note, @Nullable Channel channel) {
}
