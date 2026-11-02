package dev.financas.sources.infra.pluggy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Properties;

import dev.financas.sources.application.connection.PluggySettingsStore;
import dev.financas.sources.application.sync.SourceException;

/**
 * Grava o {@code pluggy.properties} (ADR-0044): reescreve o arquivo inteiro pelo {@link Properties}, de modo que as
 * chaves que a tela não conhece ficam. O segredo só entra; nenhum método o devolve. O teste usa o que está gravado.
 */
public class PluggySettingsFile implements PluggySettingsStore {

	private final PluggyProperties properties;

	private final PluggySettings settings;

	private final PluggyClient client;

	public PluggySettingsFile(PluggyProperties properties, PluggySettings settings, PluggyClient client) {
		this.properties = properties;
		this.settings = settings;
		this.client = client;
	}

	@Override
	public State state() {
		Properties file = readOrEmpty();
		boolean fromEnvironment = hasText(properties.clientId()) && hasText(properties.clientSecret());
		return new State(value(file, "clientId"), hasText(file.getProperty("clientSecret")),
				value(file, "itemId"), value(file, "since"), settings.credentialsFile().toString(), fromEnvironment);
	}

	@Override
	public synchronized void save(Update update) {
		Path path = properties.credentialsPath();
		Properties file = readOrEmpty();
		put(file, "clientId", update.clientId());
		if (hasText(update.clientSecret())) {
			file.setProperty("clientSecret", update.clientSecret().strip());
		}
		put(file, "itemId", update.itemId());
		put(file, "since", update.since());
		try {
			AtomicProperties.write(path, file);
		}
		catch (IOException e) {
			throw new IllegalStateException("Não foi possível gravar " + path + ": " + e.getMessage(), e);
		}
	}

	@Override
	public TestResult test() {
		if (settings.credentials().isEmpty()) {
			return new TestResult(false, "Informe o clientId e o clientSecret do Pluggy e grave antes de testar.");
		}
		try {
			client.authenticate();
			return new TestResult(true, hasText(properties.clientId()) && hasText(properties.clientSecret())
					? "O Pluggy aceitou as credenciais das variáveis de ambiente (as do arquivo não foram testadas)."
					: "O Pluggy aceitou as credenciais.");
		}
		catch (SourceException e) {
			return new TestResult(false, e.getMessage());
		}
	}

	private Properties readOrEmpty() {
		try {
			return AtomicProperties.read(properties.credentialsPath());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void put(Properties file, String key, String value) {
		if (value == null) {
			return;
		}
		if (value.isBlank()) {
			file.remove(key);
		}
		else {
			file.setProperty(key, value.strip());
		}
	}

	private static String value(Properties file, String key) {
		String value = file.getProperty(key);
		return value == null ? "" : value.strip();
	}

	private static boolean hasText(String text) {
		return text != null && !text.isBlank();
	}
}
