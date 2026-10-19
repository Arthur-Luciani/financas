package dev.financas.boot.web.update;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import tools.jackson.databind.JsonNode;

/**
 * No desenvolvimento e nos testes, a atualização pelo app fica desligada (o serviço instalado a
 * liga): nada é consultado, e pedir uma atualização é recusado com o caminho de sempre.
 */
class UpdateDisabledFlowTest extends FlowTest {

	@Test
	void doesNotAskAnythingAndSaysWhy() {
		JsonNode status = api().get("/api/sistema/atualizacao").ok();

		assertThat(status.get("check").asString()).isEqualTo("DISABLED");
		assertThat(status.get("available").isNull()).isTrue();
		assertThat(status.get("state").asString()).isEqualTo("IDLE");
	}

	@Test
	void saysWhereTheDataLives() {
		JsonNode status = api().get("/api/sistema/atualizacao").ok();

		assertThat(status.get("dataDir").asString()).isEqualTo(databaseFile().getParent().toString());
	}

	@Test
	void refusesToUpdate() {
		Response response = api().post(Map.of("version", "99.0.0"), "/api/sistema/atualizacao");

		assertThat(response.status()).isEqualTo(409);
		assertThat(response.body().get("message").asString()).contains("instalador");
	}
}
