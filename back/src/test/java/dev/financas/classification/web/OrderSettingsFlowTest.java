package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import dev.financas.classification.infra.order.FakeMailbox;
import dev.financas.classification.infra.order.FakeOllama;

/**
 * A configuração do Gmail e do modelo local pela API (ADR-0044): o {@code email.properties} é gravado, a senha nunca
 * volta, e os testes usam o Gmail e o Ollama falsos. O arquivo fica na pasta temporária do teste.
 */
@Import(OrderSettingsFlowTest.FakeConfig.class)
class OrderSettingsFlowTest extends FlowTest {

	private static final String PASSWORD = "senha-de-app-secreta";

	@TestConfiguration
	static class FakeConfig {

		@Bean
		@Primary
		FakeMailbox fakeMailbox() {
			return new FakeMailbox();
		}

		@Bean
		@Primary
		FakeOllama fakeOllama() {
			return new FakeOllama();
		}
	}

	@DynamicPropertySource
	static void email(DynamicPropertyRegistry registry) {
		registry.add("cofre.email.credentials-file", () -> file().toString());
	}

	private static Path file() {
		return databaseFile().getParent().resolve("config").resolve("email.properties");
	}

	@Autowired
	FakeMailbox mailbox;

	@Autowired
	FakeOllama ollama;

	@BeforeEach
	void clean() throws IOException {
		Files.deleteIfExists(file());
		mailbox.refusingLogin = false;
		ollama.down = false;
		ollama.missingModel = false;
	}

	private Response save(Map<String, Object> body) {
		return api().put(body, "/api/orders/settings");
	}

	@Test
	void withoutTheFileEverythingIsEmptyAndTheDefaultsApply() {
		JsonNode state = api().get("/api/orders/settings").ok();

		assertThat(state.get("user").asString()).isEmpty();
		assertThat(state.get("passwordConfigured").asBoolean()).isFalse();
		assertThat(state.get("since").asString()).isEmpty();
		assertThat(state.get("ollama").asString()).isEqualTo("http://127.0.0.1:9");
		assertThat(state.get("model").asString()).startsWith("hf.co/");
		assertThat(Path.of(state.get("file").asString())).isEqualTo(file().toAbsolutePath());
	}

	@Test
	void savingWritesTheFileAndNoResponseCarriesThePassword() throws IOException {
		Response saved = save(Map.of("user", "eu@gmail.com", "appPassword", PASSWORD, "since", "2026-01-01", "ignore",
				"banco.example, outro.example", "model", "outro-modelo"));

		assertThat(saved.status()).isEqualTo(200);
		Response read = api().get("/api/orders/settings");
		for (Response response : new Response[] { saved, read, api().post(null, "/api/orders/settings/test/gmail") }) {
			assertThat(response.body().toString()).doesNotContain(PASSWORD);
		}
		assertThat(read.body().get("user").asString()).isEqualTo("eu@gmail.com");
		assertThat(read.body().get("passwordConfigured").asBoolean()).isTrue();
		assertThat(read.body().get("since").asString()).isEqualTo("2026-01-01");
		assertThat(read.body().get("ignore").asString()).isEqualTo("banco.example, outro.example");
		assertThat(read.body().get("model").asString()).isEqualTo("outro-modelo");
		String content = Files.readString(file(), StandardCharsets.UTF_8);
		assertThat(content).contains("senhaDeApp=" + PASSWORD).contains("usuario=eu@gmail.com");
	}

	@Test
	void aMissingOrEmptyPasswordKeepsTheSavedOneAndAnEmptyUserRemovesTheUser() throws IOException {
		Files.createDirectories(file().getParent());
		Files.writeString(file(), "usuario=antigo@gmail.com\nsenhaDeApp=guardada\noutra=chave\n", StandardCharsets.UTF_8);

		Map<String, Object> body = new HashMap<>();
		body.put("user", "novo@gmail.com");
		body.put("appPassword", "");
		assertThat(save(body).status()).isEqualTo(200);
		String content = Files.readString(file(), StandardCharsets.UTF_8);
		assertThat(content).contains("senhaDeApp=guardada").contains("outra=chave").contains("usuario=novo@gmail.com");

		assertThat(save(Map.of("user", "")).status()).isEqualTo(200);
		content = Files.readString(file(), StandardCharsets.UTF_8);
		assertThat(content).doesNotContain("usuario").contains("senhaDeApp=guardada");
		assertThat(api().get("/api/orders/settings").ok().get("user").asString()).isEmpty();
	}

	@Test
	void invalidValuesAreRefusedWithAMessageAndNothingIsWritten() {
		Response since = save(Map.of("since", "ontem"));
		Response remote = save(Map.of("ollama", "http://exemplo.com:11434"));
		Response model = save(Map.of("model", ""));

		assertThat(since.status()).isEqualTo(400);
		assertThat(since.body().get("message").asString()).contains("aaaa-mm-dd");
		assertThat(remote.status()).isEqualTo(400);
		assertThat(remote.body().get("message").asString()).contains("própria máquina");
		assertThat(model.status()).isEqualTo(400);
		assertThat(file()).doesNotExist();
	}

	@Test
	void anAddressOnTheMachineIsAccepted() {
		assertThat(save(Map.of("ollama", "localhost:11434")).status()).isEqualTo(200);

		assertThat(api().get("/api/orders/settings").ok().get("ollama").asString()).isEqualTo("http://localhost:11434");
	}

	@Test
	void plainTextIsRefusedWith415() {
		int status = client().put()
			.uri("/api/orders/settings")
			.contentType(MediaType.TEXT_PLAIN)
			.body("{\"user\":\"a\"}")
			.exchange((request, response) -> response.getStatusCode().value());

		assertThat(status).isEqualTo(415);
		assertThat(file()).doesNotExist();
	}

	@Test
	void theOllamaTestSaysWhetherItIsUp() {
		assertThat(api().post(null, "/api/orders/settings/test/ollama").ok().get("ok").asBoolean()).isTrue();

		ollama.down = true;
		JsonNode down = api().post(null, "/api/orders/settings/test/ollama").ok();
		assertThat(down.get("ok").asBoolean()).isFalse();
		assertThat(down.get("message").asString()).isNotBlank();
	}

	@Test
	void theModelTestTellsToPullAMissingModel() {
		assertThat(api().post(null, "/api/orders/settings/test/modelo").ok().get("ok").asBoolean()).isTrue();

		ollama.missingModel = true;
		JsonNode missing = api().post(null, "/api/orders/settings/test/modelo").ok();
		assertThat(missing.get("ok").asBoolean()).isFalse();
		assertThat(missing.get("message").asString()).contains("ollama pull");
	}

	@Test
	void theGmailTestReportsARefusedLogin() {
		assertThat(api().post(null, "/api/orders/settings/test/gmail").ok().get("ok").asBoolean()).isTrue();

		mailbox.refusingLogin = true;
		JsonNode refused = api().post(null, "/api/orders/settings/test/gmail").ok();
		assertThat(refused.get("ok").asBoolean()).isFalse();
		assertThat(refused.get("message").asString()).contains("recusou");
	}

	@Test
	void anUnknownItemIsRefused() {
		assertThat(api().post(null, "/api/orders/settings/test/fax").status()).isEqualTo(400);
	}
}
