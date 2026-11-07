package dev.financas.classification.infra.company;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import dev.financas.classification.application.company.CompanyRegistry.Lookup;

/** O tradutor da BrasilAPI com respostas fictícias no formato dela (nunca a API de verdade). */
class BrasilApiTranslatorTest {

	private static final String CNPJ = "11222333000181";

	private final BrasilApiTranslator translator = new BrasilApiTranslator();

	private static String fixture(String name) throws IOException {
		return Files.readString(Path.of("src/test/resources/brasilapi", name), StandardCharsets.UTF_8);
	}

	@Test
	void translatesAFullAnswer() throws IOException {
		Lookup lookup = translator.translate(CNPJ, 200, fixture("achou.json"));

		assertThat(lookup).isInstanceOfSatisfying(Lookup.Found.class, found -> {
			assertThat(found.company().tradeName()).isEqualTo("CANTINA DO PORTO");
			assertThat(found.company().legalName()).isEqualTo("CANTINA DO PORTO ALIMENTOS LTDA");
			assertThat(found.company().cnae()).isEqualTo("5611203");
			assertThat(found.company().cnaeDescription()).isEqualTo("Lanchonetes, casas de chá, de sucos e similares");
		});
	}

	@Test
	void emptyTradeNameCountsAsNoneAndShortCnaeGetsLeadingZero() throws IOException {
		Lookup lookup = translator.translate(CNPJ, 200, fixture("sem-fantasia.json"));

		assertThat(lookup).isInstanceOfSatisfying(Lookup.Found.class, found -> {
			assertThat(found.company().tradeName()).isNull();
			assertThat(found.company().displayName()).isEqualTo("Porto Alimentos Ltda");
			assertThat(found.company().cnae()).isEqualTo("0111301");
		});
	}

	@Test
	void nullCnaeIsKept() throws IOException {
		assertThat(translator.translate(CNPJ, 200, fixture("sem-cnae.json")))
			.isInstanceOfSatisfying(Lookup.Found.class, found -> {
				assertThat(found.company().cnae()).isNull();
				assertThat(found.company().cnaeDescription()).isNull();
			});
	}

	@Test
	void answerWithoutLegalNameOrUnreadableIsUnavailable() throws IOException {
		assertThat(translator.translate(CNPJ, 200, fixture("sem-razao-social.json")))
			.isInstanceOf(Lookup.Unavailable.class);
		assertThat(translator.translate(CNPJ, 200, "<html>")).isInstanceOf(Lookup.Unavailable.class);
	}

	@Test
	void notFoundIs404AndTheRestIsUnavailable() {
		assertThat(translator.translate(CNPJ, 404, "{\"message\":\"CNPJ não encontrado\"}"))
			.isInstanceOf(Lookup.NotFound.class);
		assertThat(translator.translate(CNPJ, 400, "{\"message\":\"CNPJ inválido\"}"))
			.isInstanceOf(Lookup.NotFound.class);
		assertThat(translator.translate(CNPJ, 429, "")).isInstanceOf(Lookup.Unavailable.class);
		assertThat(translator.translate(CNPJ, 500, "")).isInstanceOf(Lookup.Unavailable.class);
		assertThat(translator.translate(CNPJ, 503, "")).isInstanceOf(Lookup.Unavailable.class);
	}
}
