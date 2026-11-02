package dev.financas.boot.infra.demo;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.EmailSettingsStore;

/** A configuração do email e do modelo na demonstração (ADR-0044): aparece vazia e não grava nem testa. */
@Component
@Primary
@Profile(DemoEnvironment.PROFILE)
public class DemoEmailSettings implements EmailSettingsStore {

	@Override
	public State state() {
		return new State("", false, "", "", "", "", "");
	}

	@Override
	public void ensureEditable() {
		throw new IllegalStateException(DemoOrders.READ_ONLY);
	}

	@Override
	public void save(Update update) {
		ensureEditable();
	}
}
