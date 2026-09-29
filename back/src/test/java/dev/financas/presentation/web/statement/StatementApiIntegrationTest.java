package dev.financas.presentation.web.statement;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import dev.financas.infra.statement.SantanderFixture;
import dev.financas.presentation.web.WebApplication;

/**
 * Ponta a ponta via HTTP contra um SQLite temporario: gera um PDF com o texto do extrato
 * ficticio, importa, confere que reimportar nao duplica e lista as transacoes do mes.
 */
@SpringBootTest(classes = WebApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class StatementApiIntegrationTest {

	@TempDir
	static Path tempDir;

	@DynamicPropertySource
	static void overrideDbPath(DynamicPropertyRegistry registry) {
		registry.add("financas.data.db-path", () -> tempDir.resolve("financas-test.db").toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void importsOnceAndListsTransactionsOfTheMonth() throws IOException {
		RestClient client = RestClient.create("http://localhost:" + port);
		byte[] pdf = pdfWithText(SantanderFixture.AUGUST_2026);

		Map<String, Object> first = upload(client, pdf);
		assertThat(first.get("status")).isEqualTo("IMPORTED");
		assertThat(first.get("period")).isEqualTo("2026-08");
		assertThat(first.get("transactionCount")).isEqualTo(6);
		assertThat(first.get("warnings")).isEqualTo(List.of());

		Map<String, Object> second = upload(client, pdf);
		assertThat(second.get("status")).isEqualTo("ALREADY_IMPORTED");

		List<Map<String, Object>> transactions = client.get()
			.uri("/api/transactions?period=2026-08")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
		assertThat(transactions).hasSize(6);
		assertThat(transactions.get(0).get("counterparty")).isEqualTo("MERCADO EXEMPLO");
		assertThat(transactions.get(0).get("amount")).isEqualTo(-50.0);
		assertThat(transactions.get(0).get("kind")).isEqualTo("DEBIT_CARD");
	}

	private static Map<String, Object> upload(RestClient client, byte[] pdf) {
		MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
		body.add("file", new ByteArrayResource(pdf) {
			@Override
			public String getFilename() {
				return "extrato.pdf";
			}
		});
		return client.post()
			.uri("/api/statements")
			.contentType(MediaType.MULTIPART_FORM_DATA)
			.body(body)
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});
	}

	/** PDF de uma pagina com uma linha de texto por linha de {@code text}. */
	private static byte[] pdfWithText(String text) throws IOException {
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PDPage page = new PDPage();
			document.addPage(page);
			try (PDPageContentStream content = new PDPageContentStream(document, page)) {
				content.beginText();
				content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 6);
				content.setLeading(7);
				content.newLineAtOffset(20, 770);
				for (String line : text.split("\n")) {
					content.showText(line);
					content.newLine();
				}
				content.endText();
			}
			document.save(out);
			return out.toByteArray();
		}
	}
}
