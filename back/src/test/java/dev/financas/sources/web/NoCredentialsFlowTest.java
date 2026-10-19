package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.boot.support.FlowTest;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * Sem credencial: a conexão existe, mas a sincronização explica o que falta. Prova também que os
 * testes não leem as credenciais desta máquina (o {@code FlowTest} desliga tudo). O arquivo das
 * credenciais do {@code FlowTest} fica fora da pasta do banco, como numa configuração manual.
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
		// o arquivo configurado (cofre.pluggy.credentials-file), não o pluggy.properties ao lado do banco
		String credentialsFile = connection.get("credentialsFile").asString();
		Path file = Path.of(credentialsFile);
		assertThat(file).isAbsolute().hasFileName("sem-credenciais-pluggy.properties");
		assertThat(file.startsWith(databaseFile().getParent())).as("fora da pasta do banco").isFalse();

		Response response = api().post(null, "/api/connections/{id}/sync", id);

		assertThat(response.status()).isEqualTo(409);
		// a mensagem cita o mesmo arquivo que a tela (no serviço, o de ProgramData), não um caminho fixo
		assertThat(response.body().get("message").asString()).contains("PLUGGY_CLIENT_ID")
			.contains(credentialsFile)
			.doesNotContain("~/.financas");
	}
}
