package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * Sem credencial: a conexão existe, mas a sincronização explica o que falta. Prova também que os
 * testes não leem as credenciais desta máquina (o {@code FlowTest} desliga tudo).
 */
class NoCredentialsFlowTest extends FlowTest {

	@Test
	void withoutCredentialsTheSyncSaysWhatIsMissing() {
		long id = api().post(Map.of("itemId", PluggyFixtures.ITEM_ID), "/api/connections")
			.ok()
			.get("connection")
			.get("id")
			.asLong();
		JsonNode connection = api().get("/api/connections").ok().get(0);
		assertThat(connection.get("credentials").asString()).isEqualTo("MISSING");

		Response response = api().post(null, "/api/connections/{id}/sync", id);

		assertThat(response.status()).isEqualTo(409);
		// cita o arquivo configurado (o do FlowTest; no serviço, o de ProgramData), não um caminho fixo
		assertThat(response.body().get("message").asString()).contains("PLUGGY_CLIENT_ID")
			.contains("sem-credenciais-pluggy.properties")
			.doesNotContain("~/.financas");
	}
}
