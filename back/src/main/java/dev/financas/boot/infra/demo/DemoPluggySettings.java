package dev.financas.boot.infra.demo;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.sources.application.connection.PluggySettingsStore;

/**
 * A configuração do Pluggy na demonstração (ADR-0044): a seção aparece, não configurada, e gravar ou testar responde
 * que nada é gravado nem testado. Nenhum arquivo é lido ou criado.
 */
@Component
@Primary
@Profile(DemoEnvironment.PROFILE)
public class DemoPluggySettings implements PluggySettingsStore {

	@Override
	public State state() {
		return new State("", false, "", "", "", false);
	}

	@Override
	public void ensureEditable() {
		throw new IllegalStateException(DemoOrders.READ_ONLY);
	}

	@Override
	public void save(Update update) {
		ensureEditable();
	}

	@Override
	public TestResult test() {
		ensureEditable();
		return new TestResult(false, "");
	}
}
