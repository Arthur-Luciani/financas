package dev.financas.boot.support;

import java.nio.file.Path;

import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.boot.CofreApplication;

/**
 * Base dos testes de fluxo (ADR-0015, item 3): sobe o {@link CofreApplication} numa porta
 * aleatória, com a configuração própria do app novo, apontando para uma cópia do
 * {@link TemplateDatabase banco-modelo}.
 *
 * Cada classe de teste tem o seu contexto e a sua cópia ({@code AFTER_CLASS}): um fluxo de
 * usuário por classe, com os métodos da classe vendo o que os anteriores gravaram.
 */
@SpringBootTest(classes = CofreApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = CofreApplication.CONFIG)
@DirtiesContext(classMode = ClassMode.AFTER_CLASS)
public abstract class FlowTest {

	@TempDir
	static Path dataDir;

	@LocalServerPort
	private int port;

	@DynamicPropertySource
	static void copyOfTheTemplate(DynamicPropertyRegistry registry) {
		// chamado uma vez por contexto: a cópia é feita aqui, não no fornecedor do valor
		Path db = TemplateDatabase.copyTo(dataDir);
		registry.add("cofre.data.db-path", db::toString);
	}

	/** O arquivo do banco desta classe de teste. */
	protected static Path databaseFile() {
		return dataDir.resolve("cofre.db");
	}

	/** Cliente com o HttpClient do JDK, que suporta PATCH (o HttpURLConnection não). */
	protected RestClient client() {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.requestFactory(new JdkClientHttpRequestFactory())
			.build();
	}
}
