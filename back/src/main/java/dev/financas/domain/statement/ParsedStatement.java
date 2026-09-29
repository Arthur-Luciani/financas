package dev.financas.domain.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

/**
 * Extrato mensal como lido do arquivo do banco, ainda nao persistido.
 *
 * @param account        identificacao da conta (ex.: "0938/01.027295-4")
 * @param period         mes do extrato
 * @param openingBalance saldo no fim do mes anterior ("SALDO EM 31/07")
 * @param closingBalance saldo no fim do mes ("SALDO EM 31/08")
 * @param lines          movimentacoes na ordem em que aparecem no extrato
 */
public record ParsedStatement(String account, YearMonth period, BigDecimal openingBalance,
		BigDecimal closingBalance, List<StatementLine> lines) {

	public ParsedStatement {
		Objects.requireNonNull(account, "account must not be null");
		Objects.requireNonNull(period, "period must not be null");
		Objects.requireNonNull(openingBalance, "openingBalance must not be null");
		Objects.requireNonNull(closingBalance, "closingBalance must not be null");
		lines = List.copyOf(lines);
	}

	/**
	 * Confere o saldo final e, de quebra, cada saldo parcial que o banco imprime no fim de
	 * cada dia - assim, se faltar uma linha, da para saber em que dia ela estava.
	 */
	public BalanceCheck checkBalances() {
		BigDecimal running = openingBalance;
		LocalDate firstMismatch = null;
		for (StatementLine line : lines) {
			running = running.add(line.amount());
			if (firstMismatch == null && line.balanceAfter() != null
					&& line.balanceAfter().compareTo(running) != 0) {
				firstMismatch = line.postingDate();
			}
		}
		return new BalanceCheck(closingBalance, running, firstMismatch);
	}
}
