package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import dev.financas.sources.infra.pluggy.FakePluggy;

/**
 * A configuração do Pluggy pela API (ADR-0044): o arquivo das credenciais é gravado, o segredo nunca volta e o
 * teste usa o Pluggy falso. O arquivo fica na pasta temporária do teste, não no {@code target} que os outros usam.
 */
class PluggySettingsFlowTest extends FlowTest {

	private static final FakePluggy PLUGGY = new FakePluggy();

	@DynamicPropertySource
	static void pluggy(DynamicPropertyRegistry registry) {
		registry.add("cofre.pluggy.base-url", () -> PLUGGY.baseUrl().toString());
		registry.add("cofre.pluggy.credentials-file", () -> file().toString());
	}

	private static Path file() {
		return databaseFile().getParent().resolve("config").resolve("pluggy.properties");
	}

	@AfterAll
	static void stop() {
		PLUGGY.close();
	}

	@BeforeEach
	void noFile() throws IOException {
		Files.deleteIfExists(file());
	}

	private Response save(Map<String, Object> body) {
		return api().put(body, "/api/connections/settings");
	}

	@Test
	void withoutTheFileEverythingIsEmptyAndTheSecretIsNotConfigured() {
		JsonNode state = api().get("/api/connections/settings").ok();

		assertThat(state.get("clientId").asString()).isEmpty();
		assertThat(state.get("secretConfigured").asBoolean()).isFalse();
		assertThat(state.get("fromEnvironment").asBoolean()).isFalse();
		assertThat(Path.of(state.get("file").asString())).isEqualTo(file().toAbsolutePath());
	}

	@Test
	void savingWritesTheFileAndNoResponseCarriesTheSecret() throws IOException {
		Response saved = save(Map.of("clientId", FakePluggy.CLIENT_ID, "clientSecret", FakePluggy.CLIENT_SECRET,
				"itemId", "item-1", "since", "2026-01-01"));

		assertThat(saved.status()).isEqualTo(200);
		Response read = api().get("/api/connections/settings");
		Response test = api().post(null, "/api/connections/settings/test");
		for (Response response : new Response[] { saved, read, test }) {
			assertThat(response.body().toString()).doesNotContain(FakePluggy.CLIENT_SECRET);
		}
		assertThat(read.body().get("clientId").asString()).isEqualTo(FakePluggy.CLIENT_ID);
		assertThat(read.body().get("secretConfigured").asBoolean()).isTrue();
		assertThat(read.body().get("itemId").asString()).isEqualTo("item-1");
		assertThat(read.body().get("since").asString()).isEqualTo("2026-01-01");
		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).contains(FakePluggy.CLIENT_SECRET);
	}

	@Test
	void anEmptyOrMissingSecretKeepsTheSavedOneAndUnknownKeysStay() throws IOException {
		Files.createDirectories(file().getParent());
		Files.writeString(file(), "clientId=antigo\nclientSecret=guardado\noutra=chave\n", StandardCharsets.UTF_8);

		Map<String, Object> body = new HashMap<>();
		body.put("clientId", FakePluggy.CLIENT_ID);
		body.put("clientSecret", "");
		assertThat(save(body).status()).isEqualTo(200);

		String content = Files.readString(file(), StandardCharsets.UTF_8);
		assertThat(content).contains("clientSecret=guardado").contains("outra=chave").contains(FakePluggy.CLIENT_ID);
		body.remove("clientSecret");
		assertThat(save(body).status()).isEqualTo(200);
		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).contains("clientSecret=guardado");
	}

	@Test
	void aBlankValueRemovesTheKey() throws IOException {
		save(Map.of("clientId", FakePluggy.CLIENT_ID, "clientSecret", "x", "itemId", "item-1"));

		save(Map.of("itemId", ""));

		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).doesNotContain("itemId")
			.contains(FakePluggy.CLIENT_ID);
	}

	@Test
	void aSinceThatIsNotADateIsRefusedAndNothingIsWritten() {
		Response response = save(Map.of("clientId", "a", "clientSecret", "b", "since", "ontem"));

		assertThat(response.status()).isEqualTo(400);
		assertThat(response.body().get("message").asString()).contains("aaaa-mm-dd");
		assertThat(file()).doesNotExist();
	}

	@Test
	void plainTextIsRefusedWith415() {
		int status = client().put()
			.uri("/api/connections/settings")
			.contentType(MediaType.TEXT_PLAIN)
			.body("{\"clientId\":\"a\"}")
			.exchange((request, response) -> response.getStatusCode().value());

		assertThat(status).isEqualTo(415);
		assertThat(file()).doesNotExist();
	}

	@Test
	void theTestSaysWhetherPluggyAcceptsTheSavedCredentials() {
		assertThat(api().post(null, "/api/connections/settings/test").ok().get("ok").asBoolean()).isFalse();

		save(Map.of("clientId", FakePluggy.CLIENT_ID, "clientSecret", "errado"));
		JsonNode refused = api().post(null, "/api/connections/settings/test").ok();
		assertThat(refused.get("ok").asBoolean()).isFalse();
		assertThat(refused.get("message").asString()).contains("recusou");

		save(Map.of("clientSecret", FakePluggy.CLIENT_SECRET));
		JsonNode accepted = api().post(null, "/api/connections/settings/test").ok();
		assertThat(accepted.get("ok").asBoolean()).isTrue();
	}
}
