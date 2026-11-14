package dev.financas.boot.support.sensors;

import java.util.Objects;

/**
 * Um achado de um sensor do banco (ADR-0052): o sensor, onde está, o que é e como corrigir. Dois achados com os
 * mesmos campos são o mesmo achado.
 *
 * @param sensor o nome do sensor, que vira a seção do relatório
 * @param where onde está (a classe e o método, a rota, a unidade)
 * @param what o que foi visto
 * @param fix o que fazer
 */
public record Finding(String sensor, String where, String what, String fix) {

	public Finding {
		Objects.requireNonNull(sensor, "sensor");
		Objects.requireNonNull(where, "where");
		Objects.requireNonNull(what, "what");
		Objects.requireNonNull(fix, "fix");
	}

	/** O achado numa linha, para o relatório e para a mensagem do modo falha. */
	public String line() {
		return where + ": " + what + ". Correção: " + fix;
	}

}
