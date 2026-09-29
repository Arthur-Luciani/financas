package dev.financas.application.statement;

import java.time.YearMonth;

/**
 * Aviso sobre a continuidade entre extratos: o import aconteceu, mas ha um buraco que o
 * usuario deve fechar.
 *
 * @param type tipo do buraco
 * @param from primeiro mes afetado
 * @param to   ultimo mes afetado (igual a {@code from} quando e um so)
 */
public record ImportWarning(Type type, YearMonth from, YearMonth to) {

	public enum Type {
		/** Ha meses sem extrato importado entre este e o vizinho. */
		MISSING_MONTHS,
		/** Os meses sao vizinhos, mas o saldo final de um nao bate com o inicial do outro. */
		BALANCE_GAP
	}
}
