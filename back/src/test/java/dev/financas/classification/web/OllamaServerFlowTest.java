package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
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
import dev.financas.boot.support.MutableClock;
import dev.financas.classification.infra.order.FakeOllama;

/**
 * Ligar o Ollama pelo Cofre e pela bandeja (ADR-0054), pela API: o estado, o pedido de ligar entregue à
 * bandeja até ela confirmar, a opção de ligar ao entrar no Windows e o que acontece sem a bandeja ou sem o Ollama instalado. O Ollama é o
 * {@link FakeOllama}; a bandeja é o teste, que faz a consulta que ela faz.
 */
@Import(OllamaServerFlowTest.FakeConfig.class)
class OllamaServerFlowTest extends FlowTest {

	@TestConfiguration
	static class FakeConfig {

		@Bean
		@Primary
		FakeOllama fakeOllama() {
			return new FakeOllama();
		}

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(Instant.parse("2026-12-10T12:00:00Z"), ZoneId.of("America/Sao_Paulo"));
		}
	}

	@DynamicPropertySource
	static void email(DynamicPropertyRegistry registry) {
		registry.add("cofre.email.credentials-file", () -> file().toString());
	}

	private static Path file() {
		return databaseFile().getParent().resolve("config-ollama").resolve("email.properties");
	}

	@Autowired
	FakeOllama ollama;

	@Autowired
	MutableClock clock;

	/** Cada teste começa uma hora depois do anterior: a fala da bandeja (30 s) e o pedido (90 s) já venceram. */
	@BeforeEach
	void clean() throws IOException {
		clock.advance(Duration.ofHours(1));
		ollama.down = true;
		Files.deleteIfExists(file());
	}

	private JsonNode state() {
		return api().get("/api/orders/ollama").ok();
	}

	/** A consulta da bandeja. */
	private JsonNode tray(boolean installed, boolean launching) {
		return api().post(Map.of("installed", installed, "launching", launching), "/api/orders/ollama/tray").ok();
	}

	@Test
	void withoutTheTrayAndWithoutTheOllamaItSaysThereIsNoTray() {
		JsonNode state = state();

		assertThat(state.get("status").asString()).isEqualTo("NO_TRAY");
		assertThat(state.get("startOnLogin").asBoolean()).isFalse();
	}

	@Test
	void anOllamaThatRespondsIsRunningWithNoTray() {
		ollama.down = false;

		assertThat(state().get("status").asString()).isEqualTo("RUNNING");
	}

	@Test
	void theTrayTellsWhetherItIsInstalled() {
		tray(false, false);
		assertThat(state().get("status").asString()).isEqualTo("NOT_INSTALLED");

		tray(true, false);
		assertThat(state().get("status").asString()).isEqualTo("STOPPED");
	}

	@Test
	void theTrayThatWentQuietMeansThereIsNoTrayAnymore() {
		tray(true, false);
		assertThat(state().get("status").asString()).isEqualTo("STOPPED");

		clock.advance(Duration.ofSeconds(31));

		assertThat(state().get("status").asString()).isEqualTo("NO_TRAY");
	}

	@Test
	void startingWithoutTheTrayIsRefusedWithTheReason() {
		Response refused = api().post(null, "/api/orders/ollama/start");

		assertThat(refused.status()).isEqualTo(409);
		assertThat(refused.body().get("message").asString()).contains("bandeja");
		assertThat(state().get("status").asString()).isEqualTo("NO_TRAY");
	}

	@Test
	void startingWithoutTheOllamaInstalledIsRefusedAndTheTrayIsNotAsked() {
		tray(false, false);

		Response refused = api().post(null, "/api/orders/ollama/start");

		assertThat(refused.status()).isEqualTo(409);
		assertThat(refused.body().get("message").asString()).contains("não está instalado");
		assertThat(tray(false, false).get("startRequested").asBoolean()).isFalse();
	}

	@Test
	void theStartRequestKeepsReachingTheTrayUntilItConfirmsTheLaunchAndTheStateIsStartingUntilTheOllamaResponds() {
		tray(true, false);

		JsonNode requested = api().post(null, "/api/orders/ollama/start").ok();
		assertThat(requested.get("status").asString()).isEqualTo("STARTING");

		JsonNode answer = tray(true, false);
		assertThat(answer.get("startRequested").asBoolean()).isTrue();
		assertThat(answer.get("running").asBoolean()).isFalse();
		// uma resposta perdida não perde o pedido: a bandeja ainda não contou que subiu o servidor
		assertThat(tray(true, false).get("startRequested").asBoolean()).isTrue();
		assertThat(state().get("status").asString()).isEqualTo("STARTING");

		assertThat(tray(true, true).get("startRequested").asBoolean()).isFalse();
		assertThat(state().get("status").asString()).isEqualTo("STARTING");
		assertThat(tray(true, true).get("startRequested").asBoolean()).isFalse();

		ollama.down = false;
		JsonNode up = tray(true, false);
		assertThat(up.get("running").asBoolean()).isTrue();
		assertThat(up.get("startRequested").asBoolean()).isFalse();
		assertThat(state().get("status").asString()).isEqualTo("RUNNING");
	}

	@Test
	void aLaunchThatDidNotComeUpGoesBackToStopped() {
		tray(true, false);
		api().post(null, "/api/orders/ollama/start").ok();
		tray(true, true);

		tray(true, false);

		assertThat(state().get("status").asString()).isEqualTo("STOPPED");
		assertThat(tray(true, false).get("startRequested").asBoolean()).isFalse();
	}

	@Test
	void anUnansweredRequestExpires() {
		tray(true, false);
		api().post(null, "/api/orders/ollama/start").ok();

		clock.advance(Duration.ofSeconds(91));

		assertThat(tray(true, false).get("startRequested").asBoolean()).isFalse();
		assertThat(state().get("status").asString()).isEqualTo("STOPPED");
	}

	@Test
	void aRequestDoesNotFireAfterTheOllamaCameUpByItselfAndWentDownAgain() {
		tray(true, false);
		api().post(null, "/api/orders/ollama/start").ok();

		ollama.down = false;
		tray(true, false);
		ollama.down = true;

		assertThat(tray(true, false).get("startRequested").asBoolean()).isFalse();
		assertThat(state().get("status").asString()).isEqualTo("STOPPED");
	}

	@Test
	void startingAnOllamaThatIsAlreadyRunningOrStartingChangesNothing() {
		tray(true, false);
		api().post(null, "/api/orders/ollama/start").ok();
		assertThat(api().post(null, "/api/orders/ollama/start").ok().get("status").asString()).isEqualTo("STARTING");
		assertThat(tray(true, true).get("startRequested").asBoolean()).isFalse();

		ollama.down = false;
		assertThat(api().post(null, "/api/orders/ollama/start").ok().get("status").asString()).isEqualTo("RUNNING");
		assertThat(tray(true, false).get("startRequested").asBoolean()).isFalse();
	}

	@Test
	void theTrayReceivesTheHostAndPortOfTheAddressInSystemSoTheServerItStartsListensThere() throws IOException {
		// sem a chave no arquivo vale o endereço padrão (o do teste, que aponta para uma porta fechada)
		assertThat(tray(true, false).get("address").asString()).isEqualTo("127.0.0.1:9");

		Files.createDirectories(file().getParent());
		Files.writeString(file(), "ollama=http://127.0.0.1:11500\n", StandardCharsets.UTF_8);
		assertThat(tray(true, false).get("address").asString()).isEqualTo("127.0.0.1:11500");

		api().put(Map.of("ollama", "localhost:11600"), "/api/orders/settings").ok();
		assertThat(tray(true, false).get("address").asString()).isEqualTo("localhost:11600");
		assertThat(tray(true, true).get("address").asString()).isEqualTo("localhost:11600");
	}

	@Test
	void theTrayNeverReceivesAnAddressFromOutsideTheMachine() throws IOException {
		Files.createDirectories(file().getParent());
		Files.writeString(file(), "ollama=http://exemplo.com:11434\n", StandardCharsets.UTF_8);

		// o arquivo editado à mão com um endereço de fora vale o padrão, como no resto do Cofre (ADR-0044, item 1)
		JsonNode answer = tray(true, false);

		assertThat(answer.get("address").asString()).isEqualTo("127.0.0.1:9");
		assertThat(answer.toString()).doesNotContain("exemplo.com");
	}

	@Test
	void theStartupOptionStartsOffAndIsWrittenToTheFileAndReadByTheTray() throws IOException {
		assertThat(state().get("startOnLogin").asBoolean()).isFalse();
		assertThat(tray(true, false).get("startOnLogin").asBoolean()).isFalse();

		Response on = api().put(Map.of("onLogin", true), "/api/orders/ollama/startup");

		assertThat(on.status()).isEqualTo(200);
		assertThat(on.body().get("startOnLogin").asBoolean()).isTrue();
		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).contains("ligarOllama=true");
		assertThat(state().get("startOnLogin").asBoolean()).isTrue();
		assertThat(tray(true, false).get("startOnLogin").asBoolean()).isTrue();

		assertThat(api().put(Map.of("onLogin", false), "/api/orders/ollama/startup").ok().get("startOnLogin").asBoolean())
			.isFalse();
		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).doesNotContain("ligarOllama");
		assertThat(tray(true, false).get("startOnLogin").asBoolean()).isFalse();
	}

	@Test
	void theStartupOptionKeepsTheOtherKeysOfTheFileAndTheOtherWayAround() throws IOException {
		Files.createDirectories(file().getParent());
		Files.writeString(file(), "usuario=eu@gmail.com\nsenhaDeApp=guardada\nmodelo=meu-modelo\n", StandardCharsets.UTF_8);

		api().put(Map.of("onLogin", true), "/api/orders/ollama/startup").ok();
		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).contains("senhaDeApp=guardada", "usuario=eu@gmail.com",
				"ligarOllama=true");

		api().put(Map.of("model", "outro-modelo"), "/api/orders/settings").ok();
		assertThat(Files.readString(file(), StandardCharsets.UTF_8)).contains("ligarOllama=true", "modelo=outro-modelo");
		assertThat(api().get("/api/orders/settings").ok().toString()).doesNotContain("guardada");
	}

	@Test
	void theStartupOptionWithoutAValueOrAsPlainTextIsRefused() throws IOException {
		assertThat(api().put(Map.of(), "/api/orders/ollama/startup").status()).isEqualTo(400);

		int status = client().put()
			.uri("/api/orders/ollama/startup")
			.contentType(MediaType.TEXT_PLAIN)
			.body("{\"onLogin\":true}")
			.exchange((request, response) -> response.getStatusCode().value());

		assertThat(status).isEqualTo(415);
		assertThat(file()).doesNotExist();
	}
}
