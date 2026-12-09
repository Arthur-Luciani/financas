package dev.financas.boot.web.scale;

import java.time.YearMonth;

import dev.financas.boot.support.sensors.ScaleSensor.History;

/**
 * O fluxo de escala com muito histórico (ADR-0052): o mesmo do {@link ScaleFlowTest}, num banco seu, com os onze meses
 * anteriores ao pedido também na primeira sincronização (a conta nova lê os doze meses; a já ligada só os últimos 30
 * dias, então os meses não podem chegar depois). As rotas pedem o mesmo mês: o que crescer veio de ler o que a rota não
 * pediu.
 */
class ScaleManyFlowTest extends ScaleFlowTest {

	@Override
	History history() {
		return History.MANY;
	}

	@Override
	YearMonth firstMonth() {
		return MONTH.minusMonths(11);
	}

}
