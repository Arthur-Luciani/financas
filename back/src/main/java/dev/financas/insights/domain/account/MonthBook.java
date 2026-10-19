package dev.financas.insights.domain.account;

import java.math.BigDecimal;
import java.time.YearMonth;

import dev.financas.insights.domain.coverage.CoverageLevel;

/**
 * Um mês da conta em livro-caixa: saldo inicial + entradas − saídas = saldo final (efetivados, no
 * sinal da classe). Cada transação entra pelo que move na conta no mês, nunca somada às outras do dia:
 * o estorno dentro do mês não é entrada nem saída.
 *
 * @param coverage quanto do mês está conferido por âncora
 */
public record MonthBook(YearMonth period, BigDecimal opening, BigDecimal income, BigDecimal outflow,
		BigDecimal closing, CoverageLevel coverage) {
}
