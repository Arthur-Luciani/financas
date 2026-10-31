package dev.financas.classification.infra.company;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import dev.financas.classification.application.company.CompanyRegistry.Lookup;

/**
 * A conexão de verdade com a BrasilAPI (ADR-0041, item 7): consulta o CNPJ do Banco do Brasil (empresa pública) pelo
 * cliente e pelo tradutor de produção e confere a forma da resposta, não os valores. Fora do {@code mvn install}
 * (grupo {@code externo}); roda no workflow {@code brasilapi.yml}, porque a nuvem do Claude Code não alcança a API.
 */
@Tag("externo")
class BrasilApiConexaoTest {

	@Test
	void theRealApiStillAnswersInTheShapeWeTranslate() {
		BrasilApiClient client = new BrasilApiClient(URI.create("https://brasilapi.com.br"), Duration.ZERO);

		Lookup lookup = client.lookup("00000000000191");

		assertThat(lookup).isInstanceOfSatisfying(Lookup.Found.class, found -> {
			assertThat(found.company().legalName()).isNotBlank();
			assertThat(found.company().cnae()).matches("\\d{7}");
		});
	}
}
