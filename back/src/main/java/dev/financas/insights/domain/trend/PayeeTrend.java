package dev.financas.insights.domain.trend;

import dev.financas.insights.domain.month.Totals;

/**
 * Um favorecido dentro de uma categoria, na janela.
 *
 * @param average a média por mês coberto por inteiro da janela (o parcial fica fora, como nas
 *                categorias); nula sem mês coberto
 * @param months  em quantos meses apareceu
 */
public record PayeeTrend(Long payeeId, String name, Totals total, Totals average, int months) {
}
