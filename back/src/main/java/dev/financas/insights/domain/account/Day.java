package dev.financas.insights.domain.account;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Um ponto da curva: o saldo efetivado no fim do dia, no sinal da classe. */
public record Day(LocalDate date, BigDecimal balance) {
}
