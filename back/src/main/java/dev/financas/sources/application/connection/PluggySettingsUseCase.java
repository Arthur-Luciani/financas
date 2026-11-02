package dev.financas.sources.application.connection;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.stereotype.Component;

import dev.financas.sources.application.connection.PluggySettingsStore.State;
import dev.financas.sources.application.connection.PluggySettingsStore.TestResult;
import dev.financas.sources.application.connection.PluggySettingsStore.Update;

/** Ler, gravar e testar a configuração do Pluggy (ADR-0044). Quem recusa o inválido é este caso de uso. */
@Component
public class PluggySettingsUseCase {

	private final PluggySettingsStore store;

	public PluggySettingsUseCase(PluggySettingsStore store) {
		this.store = store;
	}

	public State state() {
		return store.state();
	}

	public State save(Update update) {
		store.ensureEditable();
		String since = update.since();
		if (since != null && !since.isBlank()) {
			try {
				LocalDate.parse(since.strip());
			}
			catch (DateTimeParseException e) {
				throw new IllegalArgumentException("O início do histórico deve ser uma data no formato aaaa-mm-dd");
			}
		}
		store.save(update);
		return store.state();
	}

	public TestResult test() {
		store.ensureEditable();
		return store.test();
	}
}
