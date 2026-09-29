package dev.financas.domain.statement;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Resultado da conferencia de saldos de um extrato lido: saldo inicial + movimentacoes
 * precisa dar exatamente o saldo final impresso pelo banco. Se nao der, alguma linha nao
 * foi lida (ou foi lida errada) e o extrato nao deve ser importado.
 *
 * @param expectedClosing   saldo final impresso no extrato
 * @param computedClosing   saldo inicial + soma das linhas lidas
 * @param firstMismatchDate primeiro dia em que o saldo parcial impresso pelo banco nao bate
 *                          com o acumulado lido (ajuda a achar a linha perdida); nulo se
 *                          todos os saldos parciais bateram
 */
public record BalanceCheck(BigDecimal expectedClosing, BigDecimal computedClosing, LocalDate firstMismatchDate) {

	public boolean ok() {
		return expectedClosing.compareTo(computedClosing) == 0 && firstMismatchDate == null;
	}

	public BigDecimal difference() {
		return expectedClosing.subtract(computedClosing);
	}
}
