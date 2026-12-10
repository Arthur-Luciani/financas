package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.env.Environment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.web.client.RestClient;

import dev.financas.boot.CofreApplication;
import dev.financas.sources.application.sync.SourceGateway;

/**
 * O contexto do perfil {@code demo} (ADR-0024, item 2): sem nenhum bean que fale com o Pluggy, que leia
 * as credenciais ou que migre o app antigo; a fonte é a da demonstração, e o banco vai para a pasta da
 * demo mesmo quando alguém passa outro caminho.
 */
@SpringBootTest(classes = CofreApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { CofreApplication.CONFIG, "spring.profiles.active=demo",
				"cofre.demo.dir=target/demo-profile-test",
				// alguém tentando levar a demo para o banco de desenvolvimento: o DemoEnvironment ganha
				"cofre.data.db-path=target/nao-e-aqui/cofre.db" })
@DirtiesContext(classMode = ClassMode.AFTER_CLASS)
class DemoProfileTest {

	@Autowired
	private ApplicationContext context;

	@Autowired
	private Environment environment;

	@Autowired
	private SourceGateway gateway;

	@LocalServerPort
	private int port;

	@Test
	void hasNoBeanThatTouchesPluggyOrTheOldApp() {
		for (String name : new String[] { "dev.financas.sources.infra.pluggy.PluggySettings",
				"dev.financas.sources.infra.pluggy.PluggyGateway", "dev.financas.sources.infra.pluggy.PluggyClient",
				"dev.financas.sources.infra.pluggy.SyncScheduler",
				"dev.financas.boot.infra.migration.MigrateFromV0Runner" }) {
			assertThat(context.getBeanNamesForType(classOf(name))).as(name).isEmpty();
		}
	}

	@Autowired
	private dev.financas.boot.infra.events.EventWorkGate gate;

	@Test
	void theSeedLeavesTheBackgroundWorkGateOpen() {
		assertThat(gate.isOpen()).isTrue();
	}

	@Test
	void theSourceIsTheDemoOne() {
		assertThat(gateway).isInstanceOf(DemoGateway.class);
		assertThat(gateway.configured()).isTrue();
	}

	@Test
	void keepsTheDatabaseInTheDemoFolderWhateverWasPassed() {
		Path db = Path.of(environment.getProperty("cofre.data.db-path"));

		assertThat(db).startsWith(Path.of("target/demo-profile-test").toAbsolutePath());
		assertThat(db.getFileName().toString()).startsWith("cofre-demo-");
	}

	@Test
	void tellsInTheHealthThatItIsADemo() {
		Map<String, Object> health = RestClient.create("http://127.0.0.1:" + port).get()
			.uri("/api/health")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		assertThat(health).containsEntry("demo", true);
	}

	private static Class<?> classOf(String name) {
		try {
			return Class.forName(name);
		}
		catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
	}
}
