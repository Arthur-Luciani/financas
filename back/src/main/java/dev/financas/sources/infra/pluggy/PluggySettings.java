package dev.financas.sources.infra.pluggy;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Onde estão as credenciais e o item do Pluggy: as propriedades (variáveis de ambiente) primeiro,
 * depois o arquivo. O arquivo é relido a cada pedido, para valer sem reiniciar o app.
 */
public class PluggySettings {

	private static final Logger log = LoggerFactory.getLogger(PluggySettings.class);

	private final PluggyProperties properties;

	public PluggySettings(PluggyProperties properties) {
		this.properties = properties;
	}

	public Optional<PluggyCredentials> credentials() {
		if (hasText(properties.clientId()) && hasText(properties.clientSecret())) {
			return Optional.of(new PluggyCredentials(properties.clientId(), properties.clientSecret()));
		}
		Properties file = file();
		String clientId = file.getProperty("clientId");
		String clientSecret = file.getProperty("clientSecret");
		return hasText(clientId) && hasText(clientSecret)
				? Optional.of(new PluggyCredentials(clientId, clientSecret)) : Optional.empty();
	}

	/** O arquivo das credenciais configurado ({@code cofre.pluggy.credentials-file}), absoluto. */
	public Path credentialsFile() {
		return properties.credentialsPath().toAbsolutePath();
	}

	/** O item a conectar: o do arquivo, senão o da propriedade. */
	public Optional<String> itemId() {
		String fromFile = file().getProperty("itemId");
		if (hasText(fromFile)) {
			return Optional.of(fromFile.strip());
		}
		return hasText(properties.itemId()) ? Optional.of(properties.itemId().strip()) : Optional.empty();
	}

	/**
	 * O início do histórico (a primeira sincronização não lê antes dele): o do arquivo ({@code since}),
	 * senão o da propriedade. Data que não se entende é ignorada, com um aviso no log.
	 */
	public Optional<LocalDate> since() {
		String fromFile = file().getProperty("since");
		String value = hasText(fromFile) ? fromFile : properties.since();
		if (!hasText(value)) {
			return Optional.empty();
		}
		try {
			return Optional.of(LocalDate.parse(value.strip()));
		}
		catch (DateTimeParseException e) {
			log.warn("Início do histórico do Pluggy ignorado (use yyyy-MM-dd): {}", value);
			return Optional.empty();
		}
	}

	private Properties file() {
		Properties file = new Properties();
		Path path = properties.credentialsPath();
		if (Files.isRegularFile(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				file.load(reader);
			}
			catch (IOException e) {
				log.warn("Não foi possível ler {}: {}", path, e.getMessage());
			}
		}
		return file;
	}

	private static boolean hasText(String text) {
		return text != null && !text.isBlank();
	}
}
