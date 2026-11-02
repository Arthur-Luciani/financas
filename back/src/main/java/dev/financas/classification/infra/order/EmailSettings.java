package dev.financas.classification.infra.order;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.OrderSettings;

/**
 * As configurações do email, lidas do {@code email.properties} ao lado do banco a cada rodada (como o
 * {@code pluggy.properties}; nunca no repositório): {@code usuario}, {@code senhaDeApp}, e, opcionais, {@code desde}
 * (a data ISO a partir da qual os gastos são buscados; sem ela, 90 dias antes do dia da rodada) e {@code ignorar}
 * (remetentes separados por vírgula cujos emails nunca valem), {@code ollama} e {@code modelo} (o modelo local dos
 * pedidos; padrões no {@code cofre.yml}). Sem o arquivo, ou sem usuário e senha, a busca não roda.
 */
@Component
public class EmailSettings implements OrderSettings {

	private static final Logger log = LoggerFactory.getLogger(EmailSettings.class);

	static final int DEFAULT_DAYS = 90;

	private final Path file;

	private final String ollamaDefault;

	private final String modelDefault;

	private final Clock clock;

	public EmailSettings(@Value("${cofre.email.credentials-file}") String file,
			@Value("${cofre.email.ollama-default}") String ollamaDefault,
			@Value("${cofre.email.model-default}") String modelDefault, Clock clock) {
		this.file = Path.of(file);
		this.ollamaDefault = ollamaDefault;
		this.modelDefault = modelDefault;
		this.clock = clock;
	}

	/** O usuário e a senha de app, se estiverem no arquivo. */
	public Optional<Credentials> credentials() {
		return load().map(properties -> new Credentials(properties.getProperty("usuario").strip(),
				properties.getProperty("senhaDeApp").strip()));
	}

	@Override
	public Optional<Search> current() {
		return load().map(properties -> {
			LocalDate since = LocalDate.now(clock).minusDays(DEFAULT_DAYS);
			String configured = properties.getProperty("desde", "").strip();
			if (!configured.isEmpty()) {
				try {
					since = LocalDate.parse(configured);
				}
				catch (DateTimeParseException e) {
					log.warn("O 'desde' do email.properties não é uma data ISO (aaaa-mm-dd): {}", configured);
				}
			}
			List<String> ignore = Arrays.stream(properties.getProperty("ignorar", "").split(","))
				.map(String::strip)
				.filter(entry -> !entry.isEmpty())
				.toList();
			return new Search(since, ignore);
		});
	}

	/**
	 * O modelo local: o endereço do Ollama ({@code ollama}) e o nome do modelo ({@code modelo}), lidos a cada uso;
	 * sem o arquivo ou sem a chave valem os padrões. Endereço fora da própria máquina é ignorado com um aviso, para o
	 * texto do email nunca sair do PC (ADR-0044, item 1).
	 */
	public Model model() {
		Properties properties = read().orElseGet(Properties::new);
		String name = properties.getProperty("modelo", "").strip();
		String base = properties.getProperty("ollama", "").strip();
		if (!base.isEmpty() && !isLocal(base)) {
			log.warn("O 'ollama' do email.properties não é um endereço da própria máquina; vale o padrão");
			base = "";
		}
		return new Model(name.isEmpty() ? modelDefault : name, base.isEmpty() ? ollamaDefault : base);
	}

	/** O endereço é da própria máquina ({@code localhost}, {@code 127.0.0.1} ou {@code ::1}) e é http(s)? */
	static boolean isLocal(String address) {
		try {
			String stripped = address.strip();
			java.net.URI uri = java.net.URI.create(stripped.contains("://") ? stripped : "http://" + stripped);
			String scheme = uri.getScheme();
			String host = uri.getHost();
			return host != null && ("http".equals(scheme) || "https".equals(scheme))
					&& (host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]")
							|| host.equals("::1"));
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	private Optional<Properties> read() {
		if (!Files.isRegularFile(file)) {
			return Optional.empty();
		}
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			properties.load(reader);
		}
		catch (IOException e) {
			log.warn("Não foi possível ler o {}: {}", file, e.getMessage());
			return Optional.empty();
		}
		return Optional.of(properties);
	}

	private Optional<Properties> load() {
		Optional<Properties> read = read();
		if (read.isEmpty()) {
			return read;
		}
		Properties properties = read.get();
		if (blank(properties.getProperty("usuario")) || blank(properties.getProperty("senhaDeApp"))) {
			return Optional.empty();
		}
		return Optional.of(properties);
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}

	/** O modelo local: o nome no Ollama e o endereço dele. */
	public record Model(String name, String baseUrl) {
	}

	/** A senha de app nunca aparece no {@code toString}. */
	public record Credentials(String user, String appPassword) {

		@Override
		public String toString() {
			return "Credentials[user=" + user + "]";
		}
	}
}
