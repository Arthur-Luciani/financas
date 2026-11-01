package dev.financas.classification.infra.company;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.company.CompanyRegistry.Lookup;
import dev.financas.classification.domain.company.Company;

/**
 * Traduz a resposta da BrasilAPI ({@code /api/cnpj/v1/{cnpj}}) no que o Cofre usa: {@code razao_social},
 * {@code nome_fantasia} e {@code cnae_fiscal}. 404 é "não existe"; 429, 5xx, JSON ilegível ou sem razão social é
 * "indisponível" (a rodada seguinte tenta de novo).
 */
final class BrasilApiTranslator {

	private static final int CNAE_LENGTH = 7;

	private final JsonMapper json = JsonMapper.builder().build();

	Lookup translate(String cnpj, int status, String body) {
		// 400 é CNPJ malformado ou de dígito verificador errado: permanente, como o 404 (senão travaria a fila)
		if (status == 404 || status == 400) {
			return new Lookup.NotFound();
		}
		if (status != 200) {
			return new Lookup.Unavailable("a BrasilAPI respondeu " + status);
		}
		try {
			JsonNode root = json.readTree(body);
			String legalName = text(root, "razao_social");
			if (legalName == null) {
				return new Lookup.Unavailable("a resposta da BrasilAPI veio sem razão social");
			}
			return new Lookup.Found(new Company(cnpj, text(root, "nome_fantasia"), legalName, cnae(root)));
		}
		catch (JacksonException | IllegalArgumentException e) {
			return new Lookup.Unavailable("a resposta da BrasilAPI não pôde ser lida");
		}
	}

	private static String text(JsonNode root, String field) {
		JsonNode node = root.get(field);
		if (node == null || node.isNull()) {
			return null;
		}
		String value = node.asString().strip();
		return value.isEmpty() ? null : value;
	}

	/** {@code cnae_fiscal} vem numérico: 111301 vira {@code 0111301}. */
	private static String cnae(JsonNode root) {
		JsonNode node = root.get("cnae_fiscal");
		if (node == null || node.isNull()) {
			return null;
		}
		String digits = node.asString().replaceAll("\\D", "");
		if (digits.isEmpty() || digits.length() > CNAE_LENGTH || Long.parseLong(digits) == 0) {
			return null;
		}
		return "0".repeat(CNAE_LENGTH - digits.length()) + digits;
	}
}
