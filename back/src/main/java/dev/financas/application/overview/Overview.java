package dev.financas.application.overview;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * Visao geral para a casca do app: o seletor de meses e o bloco "A fazer".
 *
 * @param months     do primeiro ao ultimo mes importado, em ordem; os buracos entre eles
 *                   aparecem com {@code imported = false}
 * @param latest     ultimo mes importado (onde o app abre); nulo se nada foi importado
 * @param toImport   meses ja fechados sem extrato, em ordem: os buracos entre os
 *                   importados e os meses fechados depois do ultimo
 * @param toReview   meses com transacoes pendentes, em ordem, um item por mes
 * @param ruleCount  quantas coisas o cadastro ja categoriza sozinho: favorecidos com
 *                   categoria padrao ou "sou eu" e regras ligadas que dao categoria
 */
public record Overview(List<Month> months, YearMonth latest, List<YearMonth> toImport, List<PendingMonth> toReview,
		long ruleCount) {

	public record Month(YearMonth period, boolean imported) {
	}

	/**
	 * @param count  transacoes pendentes do mes
	 * @param amount soma das saidas pendentes (positivo): o gasto ainda sem categoria
	 */
	public record PendingMonth(YearMonth period, int count, BigDecimal amount) {
	}
}
