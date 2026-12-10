package dev.financas.boot.infra.demo;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.OllamaStartup;

/** A opção de ligar o Ollama na demonstração (ADR-0054): aparece desligada e não grava. */
@Component
@Primary
@Profile(DemoEnvironment.PROFILE)
public class DemoOllamaStartup implements OllamaStartup {

	@Override
	public boolean onLogin() {
		return false;
	}

	@Override
	public void saveOnLogin(boolean enabled) {
		ensureChangeable();
	}

	@Override
	public void ensureChangeable() {
		throw new IllegalStateException(DemoOrders.READ_ONLY);
	}
}
