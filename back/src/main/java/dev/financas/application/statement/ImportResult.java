package dev.financas.application.statement;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import dev.financas.domain.statement.BalanceCheck;

/**
 * Resultado de {@link ImportStatementUseCase}.
 *
 * @param status           o que aconteceu com o arquivo
 * @param account          conta do extrato
 * @param period           mes do extrato
 * @param openingBalance   saldo inicial impresso
 * @param closingBalance   saldo final impresso
 * @param transactionCount quantas movimentacoes foram lidas
 * @param pendingCount     quantas ficaram para a revisao (0 se nada foi gravado)
 * @param balanceCheck     conferencia de saldos (relevante quando {@code BALANCE_MISMATCH})
 * @param warnings         avisos que nao impedem o import (ex.: mes faltando)
 * @param archived         o arquivo do extrato foi guardado agora (num import novo, ou ao
 *                         reenviar o PDF de um mes importado antes de guardar; ADR-0010)
 */
public record ImportResult(Status status, String account, YearMonth period, BigDecimal openingBalance,
		BigDecimal closingBalance, int transactionCount, int pendingCount, BalanceCheck balanceCheck,
		List<ImportWarning> warnings, boolean archived) {

	public enum Status {
		/** Lido, saldos conferidos e gravado. */
		IMPORTED,
		/** Este mes desta conta ja tinha sido importado - nada foi gravado. */
		ALREADY_IMPORTED,
		/** Os saldos nao batem com o que foi lido - nada foi gravado. */
		BALANCE_MISMATCH
	}
}
