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
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.EmailSettingsStore;
import dev.financas.classification.application.order.OllamaAddress;
import dev.financas.classification.application.order.OllamaStartup;
import dev.financas.classification.application.order.OrderSettings;

/**
 * As configurações do email, lidas do {@code email.properties} ao lado do banco a cada busca (como o
 * {@code pluggy.properties}; nunca no repositório): {@code usuario}, {@code senhaDeApp}, e, opcionais, {@code desde}
 * (a data ISO a partir da qual os gastos são buscados; sem ela, 90 dias antes do dia da busca) e {@code ignorar}
 * (remetentes separados por vírgula cujos emails nunca valem), {@code ollama} e {@code modelo} (o modelo local dos
 * pedidos; padrões no {@code cofre.yml}) e {@code ligarOllama} (a opção de a bandeja subir o Ollama quando o PC ligar;
 * ADR-0054; sem a chave, desligada). Sem o arquivo, ou sem usuário e senha, a busca não roda.
 */
@Component
public class EmailSettings implements OrderSettings, EmailSettingsStore, OllamaStartup {

	private static final Logger log = LoggerFactory.getLogger(EmailSettings.class);

	static final int DEFAULT_DAYS = 90;

	/** A chave de "Ligar o Ollama quando o PC ligar" (ADR-0054). */
	static final String START_KEY = "ligarOllama";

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
		if (!base.isEmpty() && !OllamaAddress.isLocal(base)) {
			log.warn("O 'ollama' do email.properties não é um endereço da própria máquina; vale o padrão");
			base = "";
		}
		return new Model(name.isEmpty() ? modelDefault : name,
				OllamaAddress.withScheme(base.isEmpty() ? ollamaDefault : base));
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

	@Override
	public State state() {
		Properties properties = read().orElseGet(Properties::new);
		Model model = model();
		return new State(value(properties, "usuario"), !blank(properties.getProperty("senhaDeApp")),
				value(properties, "desde"), value(properties, "ignorar"), model.baseUrl(), model.name(),
				file.toAbsolutePath().toString());
	}

	@Override
	public synchronized void save(Update update) {
		edit(properties -> {
			put(properties, "usuario", update.user());
			if (!blank(update.appPassword())) {
				properties.setProperty("senhaDeApp", update.appPassword().strip());
			}
			put(properties, "desde", update.since());
			put(properties, "ignorar", update.ignore());
			put(properties, "ollama", update.ollama());
			put(properties, "modelo", update.model());
		});
	}

	/** Sincronizada com as gravações: a bandeja lê a cada 5 s, e a leitura não pode cair no meio da troca do arquivo. */
	@Override
	public synchronized boolean onLogin() {
		return "true".equalsIgnoreCase(value(read().orElseGet(Properties::new), START_KEY));
	}

	@Override
	public synchronized void saveOnLogin(boolean enabled) {
		edit(properties -> {
			if (enabled) {
				properties.setProperty(START_KEY, "true");
			}
			else {
				properties.remove(START_KEY);
			}
		});
	}

	/** Lê o arquivo inteiro, muda o que a tela conhece e grava de volta: as chaves que ela não conhece ficam. */
	private void edit(Consumer<Properties> change) {
		Properties properties;
		try {
			properties = AtomicProperties.read(file);
		}
		catch (IOException e) {
			// ler falhou: gravar a partir de um arquivo vazio apagaria a senha e as chaves que a tela não conhece
			throw new IllegalStateException("Não foi possível ler " + file + " antes de gravar: " + e.getMessage(), e);
		}
		change.accept(properties);
		try {
			AtomicProperties.write(file, properties);
		}
		catch (IOException e) {
			throw new IllegalStateException("Não foi possível gravar " + file + ": " + e.getMessage(), e);
		}
	}

	private static void put(Properties properties, String key, String value) {
		if (value == null) {
			return;
		}
		if (value.isBlank()) {
			properties.remove(key);
		}
		else {
			properties.setProperty(key, value.strip());
		}
	}

	private static String value(Properties properties, String key) {
		String value = properties.getProperty(key);
		return value == null ? "" : value.strip();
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
