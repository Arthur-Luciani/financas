package dev.financas.boot.infra.demo;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.Profiles;

/**
 * O isolamento do perfil {@code demo} (ADR-0024, item 2): põe, à frente de todas as fontes de
 * propriedade (variáveis de ambiente e linha de comando inclusive), o banco no diretório da demonstração,
 * o Pluggy e o agendador desligados, as credenciais vazias e a atualização pelo app desligada. Recusa subir
 * se o diretório da demonstração chegar perto dos dados reais ou se a migração do app antigo estiver
 * configurada. Sem o perfil, não faz nada.
 *
 * Roda depois do carregamento do {@code cofre-demo.yml} (precisa do {@code cofre.demo.dir} dele) e é
 * registrado no {@code META-INF/spring.factories}, porque o ambiente é preparado antes do contexto.
 */
public class DemoEnvironment implements EnvironmentPostProcessor, Ordered {

	static final String PROFILE = "demo";

	static final String SOURCE_NAME = "cofreDemoIsolation";

	private static final Logger log = LoggerFactory.getLogger(DemoEnvironment.class);

	private final Path userHome;

	private final String programData;

	private final Clock clock;

	public DemoEnvironment() {
		this(Paths.get(System.getProperty("user.home")), System.getenv("ProgramData"), Clock.systemUTC());
	}

	DemoEnvironment(Path userHome, String programData, Clock clock) {
		this.userHome = userHome;
		this.programData = programData;
		this.clock = clock;
	}

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		if (!environment.acceptsProfiles(Profiles.of(PROFILE))) {
			return;
		}
		String v0 = environment.getProperty("cofre.migration.v0-db");
		if (v0 != null && !v0.isBlank()) {
			throw new IllegalStateException("A demonstração não sobe com a migração do app antigo configurada "
					+ "(cofre.migration.v0-db): ela leria dados reais. Tire essa configuração.");
		}
		String configuredDir = environment.getProperty("cofre.demo.dir");
		if (configuredDir == null || configuredDir.isBlank()) {
			throw new IllegalStateException("A demonstração precisa de cofre.demo.dir (a pasta dos dados fictícios).");
		}
		Path demoDir = DemoFolders.absolute(Paths.get(configuredDir));
		List<Path> protectedDirs = DemoFolders.protectedDirs(userHome, programData,
				environment.getProperty("cofre.demo.protected-dirs"));
		for (Path protectedDir : protectedDirs) {
			if (demoDir.startsWith(protectedDir) || protectedDir.startsWith(demoDir)) {
				throw new IllegalStateException("A pasta da demonstração (" + demoDir + ") está dentro de, ou contém, "
						+ "a pasta de dados reais " + protectedDir + ". Escolha outra em cofre.demo.dir.");
			}
		}
		if (Files.exists(demoDir.resolve("cofre.db"))) {
			throw new IllegalStateException("A pasta da demonstração (" + demoDir + ") já tem um cofre.db: "
					+ "ela só apaga os próprios bancos (cofre-demo-*.db). Escolha outra em cofre.demo.dir.");
		}
		try {
			Files.createDirectories(demoDir);
		}
		catch (IOException e) {
			throw new IllegalStateException("Não foi possível criar a pasta da demonstração: " + demoDir, e);
		}
		clean(demoDir);

		Map<String, Object> forced = new LinkedHashMap<>();
		forced.put("cofre.data.db-path", demoDir.resolve("cofre-demo-" + clock.millis() + ".db").toString());
		forced.put("cofre.pluggy.enabled", "false");
		forced.put("cofre.pluggy.sync.enabled", "false");
		forced.put("cofre.pluggy.client-id", "");
		forced.put("cofre.pluggy.client-secret", "");
		forced.put("cofre.pluggy.credentials-file", demoDir.resolve("sem-credenciais/pluggy.properties").toString());
		forced.put("cofre.pluggy.base-url", "http://127.0.0.1:9");
		// a consulta de CNPJ roda, mas contra o registro fictício (DemoCompanyRegistry): nada vai à rede
		forced.put("cofre.cnpj.base-url", "http://127.0.0.1:9");
		forced.put("cofre.cnpj.pause", "PT0S");
		// a busca de pedidos roda, mas contra a caixa fictícia (DemoOrders): a demonstração nunca fala com o Gmail
		forced.put("cofre.email.enabled", "true");
		forced.put("cofre.email.credentials-file", demoDir.resolve("sem-credenciais/email.properties").toString());
		forced.put("cofre.update.enabled", "false");
		forced.put("cofre.update.token-file", demoDir.resolve("sem-credenciais/atualizacao.properties").toString());
		forced.put("cofre.update.state-dir", demoDir.resolve("sem-atualizacao").toString());
		forced.put("cofre.backup.daily.enabled", "false");
		environment.getPropertySources().addFirst(new MapPropertySource(SOURCE_NAME, forced));
		log.info("Modo demonstração: dados fictícios em {}", demoDir);
	}

	/** Apaga só os bancos das subidas anteriores ({@code cofre-demo-*.db}, {@code -wal}, {@code -shm}) e o {@code backups/}. */
	private static void clean(Path demoDir) {
		try (DirectoryStream<Path> files = Files.newDirectoryStream(demoDir, "cofre-demo-*.db{,-wal,-shm}")) {
			for (Path file : files) {
				if (Files.isRegularFile(file)) {
					delete(file);
				}
			}
		}
		catch (IOException e) {
			log.warn("Não foi possível limpar os bancos anteriores da demonstração: {}", e.getMessage());
		}
		Path backups = demoDir.resolve("backups");
		if (Files.isDirectory(backups)) {
			try (Stream<Path> tree = Files.walk(backups)) {
				tree.sorted(Comparator.reverseOrder()).forEach(DemoEnvironment::delete);
			}
			catch (IOException e) {
				log.warn("Não foi possível limpar os backups da demonstração: {}", e.getMessage());
			}
		}
	}

	private static void delete(Path path) {
		try {
			Files.deleteIfExists(path);
		}
		catch (IOException e) {
			// arquivo preso por outro processo (uma demo ainda aberta): fica, e a subida segue com um banco novo
			log.warn("Não foi possível apagar {}: {}", path, e.getMessage());
		}
	}
}
