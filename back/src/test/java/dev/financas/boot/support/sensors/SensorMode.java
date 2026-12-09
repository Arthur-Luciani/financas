package dev.financas.boot.support.sensors;

/**
 * A chave dos sensores do acesso ao banco (ADR-0052, item 3, emendado na #558): em {@link #WARN}, o achado só vai para
 * o relatório ({@code target/sensores/resumo.md}); em {@link #FAIL}, o teste que o achou reprova. Uma chave por sensor.
 */
public enum SensorMode {

	WARN, FAIL;

	/** Leitura completa: nenhuma lista sem limite, sem exceções (#558). */
	public static final SensorMode FULL_READ = FAIL;

	/** Plano: nenhum {@code SCAN} numa tabela que cresce com o histórico (#558). */
	public static final SensorMode PLAN = FAIL;

	/** Escala: o orçamento de comandos das rotas quentes e as linhas iguais com muito histórico (#558). */
	public static final SensorMode SCALE = FAIL;

	/**
	 * Comando repetido: nenhuma releitura nem N+1 numa requisição ou execução em segundo plano, sem exceções (#565, que
	 * tirou os das gravações, do desfazer, da sincronização e dos eventos).
	 */
	public static final SensorMode REPEATED = FAIL;

	/** A chave do sensor de nome dado (o nome da seção do relatório). */
	public static SensorMode of(String sensor) {
		return switch (sensor) {
			case "Leitura completa" -> FULL_READ;
			case QueryPlanSensor.NAME -> PLAN;
			case ScaleSensor.NAME -> SCALE;
			case RepeatedStatementSensor.NAME -> REPEATED;
			default -> throw new IllegalArgumentException("sensor sem chave: " + sensor);
		};
	}

	/** Como o relatório escreve a chave. */
	String label() {
		return this == WARN ? "aviso (não reprova)" : "falha (reprova)";
	}

}
