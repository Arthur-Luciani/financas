package dev.financas.infra.statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.application.statement.UnreadableStatementException;
import dev.financas.domain.statement.ParsedStatement;
import dev.financas.presentation.web.ApiTestSupport;

/** O leitor identifica o arquivo pelo conteudo, nunca pelo nome ou pela extensao. */
class ContentStatementReaderTest {

	private final ContentStatementReader reader = new ContentStatementReader(List.of(new SantanderStatementParser()));

	@Test
	void readsSantanderPdfRecognizedByContent() throws IOException {
		ParsedStatement statement = reader.read(ApiTestSupport.pdfWithText(SantanderFixture.AUGUST_2026));

		assertThat(statement.account()).isEqualTo("santander:1234/01.000000-1");
		assertThat(statement.checkBalances().ok()).isTrue();
	}

	@Test
	void pdfThatIsNotAKnownStatementListsSupportedFormats() throws IOException {
		byte[] invoice = ApiTestSupport.pdfWithText("NOTA FISCAL DE SERVICO\nTotal R$ 10,00");

		assertThatThrownBy(() -> reader.read(invoice)).isInstanceOf(UnreadableStatementException.class)
			.hasMessageContaining("É um PDF, mas não é um extrato")
			.hasMessageContaining("extrato mensal do Santander (PDF)");
	}

	@Test
	void ofxIsRecognizedButNotSupportedYet() {
		byte[] ofx = "OFXHEADER:100\nDATA:OFXSGML\n<OFX><BANKMSGSRSV1>".getBytes(StandardCharsets.US_ASCII);

		assertThatThrownBy(() -> reader.read(ofx)).isInstanceOf(UnreadableStatementException.class)
			.hasMessageContaining("OFX");
	}

	@Test
	void anythingElseIsNotAStatement() {
		byte[] text = "data;valor\n03/08;9,90".getBytes(StandardCharsets.UTF_8);

		assertThatThrownBy(() -> reader.read(text)).isInstanceOf(UnreadableStatementException.class)
			.hasMessageContaining("Não é um PDF de extrato");
	}

	@Test
	void recognizesOnlyByTheSantanderMarkers() {
		SantanderStatementParser santander = new SantanderStatementParser();
		assertThat(santander.recognizes(SantanderFixture.AUGUST_2026)).isTrue();
		assertThat(santander.recognizes("Extrato de conta corrente\nSALDO EM 31/07 10,00")).isFalse();
	}
}
