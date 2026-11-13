package dev.financas.boot.support.sensors;

/**
 * A chave dos sensores do acesso ao banco (ADR-0052, item 3): em {@link #WARN}, o achado só vai para o relatório
 * ({@code target/sensores/resumo.md}); em {@link #FAIL}, o teste que o achou reprova.
 */
public enum SensorMode {

	WARN, FAIL;

	/**
	 * A chave de todos os sensores, num lugar só. Nasce em aviso: a #558 corrige o que os sensores apontam, decide as
	 * exceções legítimas e a vira para {@link #FAIL}.
	 */
	public static final SensorMode CURRENT = WARN;

}
