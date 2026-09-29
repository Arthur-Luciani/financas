package dev.financas.presentation.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/** Apoio aos testes de API: cliente HTTP, upload de extrato e PDF gerado a partir de texto. */
public final class ApiTestSupport {

	private ApiTestSupport() {
	}

	/** Cliente com o HttpClient do JDK, que suporta PATCH (o HttpURLConnection nao). */
	public static RestClient client(int port) {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.requestFactory(new JdkClientHttpRequestFactory())
			.build();
	}

	/** Importa um extrato via {@code POST /api/statements}. */
	public static Map<String, Object> upload(RestClient client, byte[] pdf) {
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
	public static byte[] pdfWithText(String text) throws IOException {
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
