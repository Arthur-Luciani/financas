package dev.financas.boot.web.update;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import dev.financas.boot.application.update.UpdateLauncher;
import dev.financas.boot.domain.update.AppVersion;
import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FakeGitHub;
import dev.financas.boot.support.FlowTest;
import dev.financas.boot.support.MutableClock;
import tools.jackson.databind.JsonNode;

/**
 * Atualizar pelo app (I3; ADR-0025, item 8), com um GitHub falso e uma tarefa falsa que só anota o
 * disparo. As releases são montadas a partir da versão deste build (a do {@code /api/health}).
 * Cada teste começa 7 h depois do anterior: a consulta guardada (6 h) já venceu.
 */
@Import(UpdateFlowTest.Fakes.class)
class UpdateFlowTest extends FlowTest {

	private static final FakeGitHub GITHUB = new FakeGitHub();

	@TempDir
	static Path updateDir;

	@Autowired
	private MutableClock clock;

	@Autowired
	private FakeLauncher launcher;

	private AppVersion current;

	@DynamicPropertySource
	static void update(DynamicPropertyRegistry registry) throws IOException {
		Path token = updateDir.resolve("atualizacao.properties");
		Files.writeString(token, "githubToken=" + FakeGitHub.TOKEN + "\n");
		registry.add("cofre.update.enabled", () -> "true");
		registry.add("cofre.update.api-base-url", () -> GITHUB.baseUrl().toString());
		registry.add("cofre.update.repository", () -> FakeGitHub.REPOSITORY);
		registry.add("cofre.update.installer-prefix", () -> "App-Setup-");
		registry.add("cofre.update.token-file", token::toString);
		registry.add("cofre.update.state-dir", () -> updateDir.resolve("estado").toString());
		registry.add("cofre.update.timeout", () -> "PT1S");
	}

	@BeforeEach
	void aFreshStart() throws IOException {
		GITHUB.reset();
		launcher.reset();
		clock.advance(Duration.ofHours(7));
		Files.writeString(tokenFile(), "githubToken=" + FakeGitHub.TOKEN + "\n");
		deleteState();
		current = AppVersion.parse(api().get("/api/health").ok().get("version").asString());
	}

	@AfterAll
	static void stopGitHub() {
		GITHUB.close();
	}

	@Test
	void withoutANewerReleaseThereIsNothingToOffer() {
		GITHUB.publish(current.tag(), "### Features\n\n* o que já está aqui\n");

		JsonNode status = status();

		assertThat(status.get("current").asString()).isEqualTo(current.toString());
		assertThat(status.get("check").asString()).isEqualTo("OK");
		assertThat(status.get("available").isNull()).isTrue();
		assertThat(status.get("notes")).isEmpty();
		assertThat(status.get("state").asString()).isEqualTo("IDLE");
		assertThat(status.get("dataDir").asString()).isEqualTo(databaseFile().getParent().toString());
	}

	@Test
	void offersTheNewestReleaseWithTheNotesOfEverythingInBetween() {
		GITHUB.publish(current.tag(), "* atual\n");
		GITHUB.publish(patch(1).tag(), "### Bug Fixes\n\n* corrige algo ([#1](https://x/1)) ([abc1234](https://x/c))\n");
		GITHUB.publish(minor(1).tag(), "### Features\n\n* tela nova\n");

		JsonNode status = status();

		assertThat(status.get("available").asString()).isEqualTo(minor(1).toString());
		JsonNode notes = status.get("notes");
		assertThat(notes).hasSize(2);
		assertThat(notes.get(0).get("version").asString()).isEqualTo(minor(1).toString());
		assertThat(notes.get(0).get("sections").get(0).get("title").asString()).isEqualTo("Novidades");
		assertThat(notes.get(1).get("sections").get(0).get("items").get(0).asString()).isEqualTo("corrige algo");
	}

	@Test
	void aReleaseWithoutTheInstallerOrAPreReleaseIsNotOffered() {
		GITHUB.release(minor(1).tag(), false, false, "* sem instalador", "app.jar");
		GITHUB.release(minor(2).tag(), false, true, "* pré", "App-Setup-" + minor(2).tag() + ".exe",
				"App-Setup-" + minor(2).tag() + ".exe.sha256");
		GITHUB.release(minor(3).tag(), true, false, "* rascunho", "App-Setup-" + minor(3).tag() + ".exe",
				"App-Setup-" + minor(3).tag() + ".exe.sha256");

		assertThat(status().get("available").isNull()).isTrue();
	}

	@Test
	void aRefusedTokenSaysSoAndNeverFails() {
		GITHUB.failWith(401);

		Response response = api().get("/api/sistema/atualizacao");

		assertThat(response.status()).isEqualTo(200);
		assertThat(response.body().get("check").asString()).isEqualTo("TOKEN_REJECTED");
		assertThat(response.body().get("available").isNull()).isTrue();
		assertThat(response.body().get("tokenFile").asString()).isEqualTo(tokenFile().toString());
	}

	@Test
	void withoutTheTokenFileItDoesNotEvenAsk() throws IOException {
		Files.delete(tokenFile());

		assertThat(status().get("check").asString()).isEqualTo("NO_TOKEN");
		assertThat(GITHUB.requests()).isEmpty();
	}

	@Test
	void aSlowGitHubIsUnavailableNotAnError() {
		GITHUB.publish(minor(1).tag(), "* nova");
		GITHUB.delay(Duration.ofSeconds(3));

		Response response = api().get("/api/sistema/atualizacao");

		assertThat(response.status()).isEqualTo(200);
		assertThat(response.body().get("check").asString()).isEqualTo("UNAVAILABLE");
	}

	@Test
	void theAnswerIsKeptForSixHoursAndAFailureForFiveMinutes() {
		GITHUB.failWith(500);
		assertThat(status().get("check").asString()).isEqualTo("UNAVAILABLE");

		GITHUB.failWith(0);
		GITHUB.publish(minor(1).tag(), "* nova");
		clock.advance(Duration.ofMinutes(4));
		assertThat(status().get("check").asString()).isEqualTo("UNAVAILABLE");
		clock.advance(Duration.ofMinutes(2));
		assertThat(status().get("available").asString()).isEqualTo(minor(1).toString());

		GITHUB.publish(minor(2).tag(), "* mais nova");
		clock.advance(Duration.ofHours(5));
		assertThat(status().get("available").asString()).isEqualTo(minor(1).toString());
		clock.advance(Duration.ofHours(1));
		assertThat(status().get("available").asString()).isEqualTo(minor(2).toString());
		assertThat(GITHUB.requests()).hasSize(3);
	}

	@Test
	void verifyingIgnoresTheKeptAnswerButAsksAtMostOnceAMinute() {
		GITHUB.publish(current.tag(), "* atual");
		JsonNode first = status();
		assertThat(first.get("available").isNull()).isTrue();
		assertThat(Instant.parse(first.get("checkedAt").asString())).isEqualTo(clock.instant());

		GITHUB.publish(minor(1).tag(), "* nova");
		clock.advance(Duration.ofMinutes(2));
		assertThat(status().get("available").isNull()).as("o GET segue com a consulta guardada").isTrue();
		JsonNode verified = verify();
		assertThat(verified.get("available").asString()).isEqualTo(minor(1).toString());
		assertThat(Instant.parse(verified.get("checkedAt").asString())).isEqualTo(clock.instant());
		assertThat(status().get("available").asString()).as("e a guarda").isEqualTo(minor(1).toString());

		GITHUB.publish(minor(2).tag(), "* mais nova");
		clock.advance(Duration.ofSeconds(30));
		assertThat(verify().get("available").asString()).as("menos de 60 s: a consulta guardada")
			.isEqualTo(minor(1).toString());
		assertThat(GITHUB.requests()).hasSize(2);

		clock.advance(Duration.ofSeconds(31));
		assertThat(verify().get("available").asString()).isEqualTo(minor(2).toString());
		assertThat(GITHUB.requests()).hasSize(3);
	}

	@Test
	void aFailedVerificationIsAnAnswerNotAnError() throws IOException {
		GITHUB.failWith(503);
		Response unavailable = api().post(null, "/api/sistema/atualizacao/verificar");
		assertThat(unavailable.status()).isEqualTo(200);
		assertThat(unavailable.body().get("check").asString()).isEqualTo("UNAVAILABLE");

		// a falha também conta para os 60 s: nem com o token de volta ele pergunta de novo antes
		GITHUB.failWith(0);
		clock.advance(Duration.ofSeconds(20));
		assertThat(verify().get("check").asString()).isEqualTo("UNAVAILABLE");
		clock.advance(Duration.ofSeconds(41));
		assertThat(verify().get("check").asString()).isEqualTo("OK");

		Files.delete(tokenFile());
		clock.advance(Duration.ofMinutes(1));
		assertThat(verify().get("check").asString()).isEqualTo("NO_TOKEN");
	}

	@Test
	void aNewReleaseStillWithoutTheInstallerIsAskedAgainInFiveMinutes() {
		GITHUB.release(minor(1).tag(), false, false, "* nova", "app.jar");
		assertThat(status().get("available").isNull()).isTrue();

		// o job do instalador anexou o .exe e o .sha256
		GITHUB.reset();
		GITHUB.publish(minor(1).tag(), "* nova");
		clock.advance(Duration.ofMinutes(6));

		assertThat(status().get("available").asString()).isEqualTo(minor(1).toString());
	}

	@Test
	void aRequestForTheVersionNowRunningIsDoneEvenWithoutResult() throws IOException {
		// a versão nova já subiu e a tarefa ainda não gravou o resultado (ou foi instalada à mão)
		Files.createDirectories(updateDir.resolve("estado"));
		Files.writeString(updateDir.resolve("estado").resolve("pedido.json"),
				"{\"versao\":\"%s\",\"pedidoEm\":\"%s\"}".formatted(current, clock.instant()));

		assertThat(status().get("state").asString()).isEqualTo("IDLE");
	}

	@Test
	void updatingWritesTheRequestAndStartsTheTask() throws IOException {
		GITHUB.publish(minor(1).tag(), "* nova");

		Response response = api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao");

		assertThat(response.status()).isEqualTo(202);
		assertThat(response.body().get("state").asString()).isEqualTo("RUNNING");
		assertThat(launcher.launches()).hasSize(1);
		String request = Files.readString(updateDir.resolve("estado").resolve("pedido.json"));
		assertThat(request).contains("\"versao\"").contains(minor(1).toString()).contains("\"pedidoEm\"");
		assertThat(status().get("state").asString()).isEqualTo("RUNNING");
	}

	@Test
	void onlyTheOfferedVersionCanBeAskedFor() {
		GITHUB.publish(minor(1).tag(), "* nova");

		Response wrong = api().post(Map.of("version", minor(2).toString()), "/api/sistema/atualizacao");
		Response invalid = api().post(Map.of("version", "nova"), "/api/sistema/atualizacao");

		assertThat(wrong.status()).isEqualTo(409);
		assertThat(wrong.body().get("message").asString()).contains(minor(2).toString());
		assertThat(invalid.status()).isEqualTo(400);
		assertThat(launcher.launches()).isEmpty();
	}

	@Test
	void oneUpdateAtATime() {
		GITHUB.publish(minor(1).tag(), "* nova");
		api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao").ok();

		Response again = api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao");

		assertThat(again.status()).isEqualTo(409);
		assertThat(launcher.launches()).hasSize(1);
	}

	@Test
	void aTaskThatDoesNotStartLeavesNothingRunning() {
		GITHUB.publish(minor(1).tag(), "* nova");
		launcher.failNext();

		Response response = api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao");

		assertThat(response.status()).isEqualTo(409);
		assertThat(response.body().get("message").asString()).contains("Não deu para iniciar a atualização");
		assertThat(status().get("state").asString()).isEqualTo("IDLE");
	}

	@Test
	void aRequestWithoutResultAfterThirtyMinutesFailed() {
		GITHUB.publish(minor(1).tag(), "* nova");
		api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao").ok();

		clock.advance(Duration.ofMinutes(31));
		JsonNode status = status();

		assertThat(status.get("state").asString()).isEqualTo("FAILED");
		assertThat(status.get("reason").asString()).contains("não terminou");
		// falhou: pode pedir de novo
		assertThat(api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao").status())
			.isEqualTo(202);
	}

	@Test
	void theResultTheTaskWroteIsRead() throws IOException {
		GITHUB.publish(minor(1).tag(), "* nova");
		api().post(Map.of("version", minor(1).toString()), "/api/sistema/atualizacao").ok();
		String requestedAt = new tools.jackson.databind.json.JsonMapper()
			.readTree(Files.readString(updateDir.resolve("estado").resolve("pedido.json")))
			.get("pedidoEm")
			.asString();
		// o que o motor grava: o resultado do pedido, com o instante dele
		Files.writeString(updateDir.resolve("estado").resolve("resultado.json"), """
				{ "ok": false, "versao": "%s", "motivo": "A versão %s não subiu; voltou para a %s, com o banco de antes.",
				  "pedidoEm": "%s", "quando": "%s" }
				""".formatted(minor(1), minor(1), current, requestedAt, clock.instant()));

		JsonNode status = status();

		assertThat(status.get("state").asString()).isEqualTo("FAILED");
		assertThat(status.get("reason").asString()).contains("voltou para a " + current);
		assertThat(status.get("last").get("succeeded").asBoolean()).isFalse();
		assertThat(status.get("last").get("version").asString()).isEqualTo(minor(1).toString());
	}

	@Test
	void anUnreadableResultIsIgnored() throws IOException {
		Files.createDirectories(updateDir.resolve("estado"));
		Files.writeString(updateDir.resolve("estado").resolve("resultado.json"), "ok|1.2.0");

		JsonNode status = status();

		assertThat(status.get("state").asString()).isEqualTo("IDLE");
		assertThat(status.get("last").isNull()).isTrue();
	}

	private JsonNode status() {
		return api().get("/api/sistema/atualizacao").ok();
	}

	private JsonNode verify() {
		return api().post(null, "/api/sistema/atualizacao/verificar").ok();
	}

	private AppVersion minor(int plus) {
		return new AppVersion(current.major(), current.minor() + plus, 0);
	}

	private AppVersion patch(int plus) {
		return new AppVersion(current.major(), current.minor(), current.patch() + plus);
	}

	private static Path tokenFile() {
		return updateDir.resolve("atualizacao.properties");
	}

	private static void deleteState() throws IOException {
		for (String name : List.of("pedido.json", "resultado.json")) {
			Files.deleteIfExists(updateDir.resolve("estado").resolve(name));
		}
	}

	/** A tarefa falsa: anota cada disparo; pode falhar no próximo. */
	static final class FakeLauncher implements UpdateLauncher {

		private final List<Instant> launches = new CopyOnWriteArrayList<>();

		private volatile boolean fail;

		@Override
		public boolean available() {
			return true;
		}

		@Override
		public void launch() {
			if (fail) {
				fail = false;
				throw new IllegalStateException("schtasks: acesso negado");
			}
			launches.add(Instant.now());
		}

		void failNext() {
			fail = true;
		}

		void reset() {
			launches.clear();
			fail = false;
		}

		List<Instant> launches() {
			return List.copyOf(launches);
		}
	}

	@TestConfiguration
	static class Fakes {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(Instant.parse("2026-10-15T12:00:00Z"), ZoneId.of("America/Sao_Paulo"));
		}

		@Bean
		@Primary
		FakeLauncher fakeLauncher() {
			return new FakeLauncher();
		}
	}
}
