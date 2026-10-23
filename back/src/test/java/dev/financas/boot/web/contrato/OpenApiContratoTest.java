package dev.financas.boot.web.contrato;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import dev.financas.boot.support.FlowTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * O contrato da API nasce do back (ADR-0032): o esquema que o springdoc gera dos controllers e records de
 * {@code web/} tem de ser igual ao {@code contrato/openapi.json} versionado, de onde o front gera os tipos.
 * Com {@code -Dcontrato.atualizar=true} o arquivo é reescrito em vez de conferido.
 */
@Import(ContratoConfig.class)
// o nome completo da classe no esquema: AccountView existe em mais de um contexto, e Row, Item, Totals também
@TestPropertySource(properties = "springdoc.use-fqn=true")
class OpenApiContratoTest extends FlowTest {

	private static final Path CONTRATO = Path.of("..", "contrato", "openapi.json");

	private static final JsonMapper JSON = JsonMapper.builder()
		.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, SerializationFeature.INDENT_OUTPUT)
		.build();

	@Test
	void theCommittedContractIsTheOneTheBackGenerates() throws IOException {
		JsonNode generated = JSON.readTree(client().get().uri("/v3/api-docs").retrieve().body(String.class));
		String expected = JSON.writeValueAsString(generated) + "\n";

		if (Boolean.getBoolean("contrato.atualizar")) {
			Files.createDirectories(CONTRATO.getParent());
			Files.writeString(CONTRATO, expected, StandardCharsets.UTF_8);
			return;
		}

		assertThat(CONTRATO).as("contrato/openapi.json: rode `mvn test -Dtest=OpenApiContratoTest -Dcontrato.atualizar=true`")
			.exists();
		assertThat(Files.readString(CONTRATO, StandardCharsets.UTF_8))
			.as("contrato/openapi.json desatualizado: rode `mvn test -Dtest=OpenApiContratoTest -Dcontrato.atualizar=true` (em back/) e `npm run api:gerar` (em front/)")
			.isEqualTo(expected);
	}
}
