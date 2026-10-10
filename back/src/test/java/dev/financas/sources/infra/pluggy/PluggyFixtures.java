package dev.financas.sources.infra.pluggy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * As fixtures do Pluggy ({@code src/test/resources/pluggy}): respostas reais anonimizadas (nomes,
 * documentos, contas, ids e valores fictícios; a forma é a da API).
 */
public final class PluggyFixtures {

	public static final JsonMapper JSON = PluggyClient.mapper();

	public static final String ITEM_ID = "6f1d2c3b-0000-4000-8000-00000000a001";

	public static final String CHECKING_ID = "0a0b0c0d-0000-4000-8000-0000000c0001";

	public static final String CARD_ID = "0a0b0c0d-0000-4000-8000-0000000c0002";

	private PluggyFixtures() {
	}

	public static JsonNode read(String name) {
		try (InputStream in = PluggyFixtures.class.getResourceAsStream("/pluggy/" + name)) {
			if (in == null) {
				throw new IllegalArgumentException("Fixture inexistente: " + name);
			}
			return JSON.readTree(in);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static ObjectNode item() {
		return (ObjectNode) read("item.json");
	}

	public static List<ObjectNode> accounts() {
		List<ObjectNode> accounts = new ArrayList<>();
		read("accounts.json").path("results").forEach(node -> accounts.add((ObjectNode) node));
		return accounts;
	}

	/** As transações da conta corrente, uma cópia nova a cada chamada (os testes as alteram). */
	public static List<ObjectNode> transactions() {
		List<ObjectNode> transactions = new ArrayList<>();
		read("transactions.json").forEach(node -> transactions.add((ObjectNode) node));
		return transactions;
	}

	/** A transação de número {@code n} da fixture (o fim do id). */
	public static ObjectNode transaction(int n) {
		String suffix = String.format("%04d", n);
		return transactions().stream()
			.filter(tx -> tx.path("id").asString().endsWith(suffix))
			.findFirst()
			.orElseThrow();
	}
}
