package dev.financas.insights.domain.overview;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A última âncora de uma conta não bate com o saldo calculado.
 *
 * @param balance    o saldo informado
 * @param computed   o saldo calculado (efetivado)
 * @param difference informado − calculado
 */
public record Divergence(long accountId, String name, LocalDate date, BigDecimal balance, BigDecimal computed,
		BigDecimal difference) {
}
