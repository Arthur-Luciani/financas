package dev.financas.presentation.web.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import dev.financas.application.statement.ImportResult;
import dev.financas.application.statement.ImportWarning;

/** DTO de saida de {@code POST /api/statements}. */
public record ImportResultResponse(String status, String account, YearMonth period, BigDecimal openingBalance,
		BigDecimal closingBalance, int transactionCount, int pendingCount, BalanceCheckResponse balanceCheck,
		List<WarningResponse> warnings, boolean archived) {

	public static ImportResultResponse from(ImportResult result) {
		var check = result.balanceCheck();
		return new ImportResultResponse(result.status().name(), result.account(), result.period(),
				result.openingBalance(), result.closingBalance(), result.transactionCount(), result.pendingCount(),
				new BalanceCheckResponse(check.ok(), check.expectedClosing(), check.computedClosing(),
						check.difference(), check.firstMismatchDate()),
				result.warnings().stream().map(WarningResponse::from).toList(), result.archived());
	}

	public record BalanceCheckResponse(boolean ok, BigDecimal expectedClosing, BigDecimal computedClosing,
			BigDecimal difference, LocalDate firstMismatchDate) {
	}

	public record WarningResponse(String type, YearMonth from, YearMonth to) {

		static WarningResponse from(ImportWarning warning) {
			return new WarningResponse(warning.type().name(), warning.from(), warning.to());
		}
	}
}
