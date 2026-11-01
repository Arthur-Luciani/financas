package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import tools.jackson.databind.JsonNode;

/**
 * O nome do CNPJ (ADR-0041, item 3): aparece na revisão e na lista de favorecidos, e o "Padronizar nomes" o propõe
 * como apelido. Mostrar não grava nada; gravar é só pelo lote.
 */
class CompanyNameFlowTest extends ClassificationFlowTest {

	private static final Instant WHEN = Instant.parse("2026-10-31T12:00:00Z");

	@Autowired
	CompanyEntryRepository entries;

	private JsonNode withDocument(long account, String date, String name, String document) {
		return record(account, "-10.00", date, "PIX", "PIX ENVIADO",
				Map.of("name", name, "document", document, "personType", "COMPANY"));
	}

	private long createPayee(JsonNode transaction) {
		return api().post(Map.of("transactionId", transaction.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
	}

	private void clearNickname(long payeeId) {
		api().put(new HashMap<>(), "/api/payees/{id}", payeeId).ok();
	}

	private JsonNode payee(long id) {
		return payees().stream().filter(p -> !p.get("id").isNull() && p.get("id").asLong() == id).findFirst().orElseThrow();
	}

	private static String text(JsonNode node) {
		return node.isNull() ? null : node.asString();
	}

	@Test
	void showsTheRegistryNameInTheReviewAndTheListOnlyWhenThereIsAnAnswer() {
		long checking = checking("Banco Nome CNPJ");
		JsonNode known = withDocument(checking, "2026-10-01", "PAG*PADARIA", "11222333000181");
		JsonNode gone = withDocument(checking, "2026-10-02", "PAG*SUMIDA", "22333444000155");
		JsonNode unknown = withDocument(checking, "2026-10-03", "PAG*NOVA", "33444555000122");
		JsonNode noDocument = pix(checking, "-5.00", "2026-10-04", "SEM DOCUMENTO");
		long knownId = createPayee(known);
		createPayee(gone);
		createPayee(unknown);
		entries.save(CompanyEntry.found(new Company("11222333000181", "PADARIA DO ZÉ", "ZE COMERCIO LTDA", "5611203"), WHEN));
		entries.save(CompanyEntry.notFound("22333444000155", WHEN));

		Map<Long, JsonNode> byTx = new HashMap<>();
		queue("2026-10").forEach(item -> byTx.put(item.get("transaction").get("id").asLong(), item));

		assertThat(text(byTx.get(known.get("id").asLong()).get("registryName"))).isEqualTo("Padaria do Zé");
		assertThat(text(byTx.get(gone.get("id").asLong()).get("registryName"))).isNull();
		assertThat(text(byTx.get(unknown.get("id").asLong()).get("registryName"))).isNull();
		assertThat(text(byTx.get(noDocument.get("id").asLong()).get("registryName"))).isNull();
		assertThat(text(payee(knownId).get("registryName"))).isEqualTo("Padaria do Zé");
		assertThat(payees().stream().filter(p -> text(p.get("registryName")) != null)).hasSize(1);
		// mostrar não grava: o apelido continua como estava (o do nome em maiúsculas do banco)
		assertThat(text(payee(knownId).get("nickname"))).isEqualTo("Pag*Padaria");
	}

	@Test
	void standardizeProposesTheRegistryNameForThePayeeWithoutNicknameAndUndoRestores() {
		long checking = checking("Banco Padroniza CNPJ");
		JsonNode fromBank = withDocument(checking, "2026-10-01", "PAG*PADARIA ZE", "44555666000199");
		JsonNode sameAsShown = withDocument(checking, "2026-10-02", "Mercado Bom", "55666777000100");
		JsonNode nicknamed = withDocument(checking, "2026-10-03", "PAG*APELIDADA", "66777888000111");
		JsonNode tooLong = withDocument(checking, "2026-10-04", "PAG*LONGA", "77888999000122");
		JsonNode upper = withDocument(checking, "2026-10-05", "LOJA CAIXA ALTA", "88999000000133");
		long fromBankId = createPayee(fromBank);
		long sameId = createPayee(sameAsShown);
		long nicknamedId = createPayee(nicknamed);
		long longId = createPayee(tooLong);
		long upperId = createPayee(upper);
		clearNickname(fromBankId);
		clearNickname(sameId);
		clearNickname(longId);
		clearNickname(upperId);
		api().put(new HashMap<>(Map.of("nickname", "Meu apelido")), "/api/payees/{id}", nicknamedId).ok();
		entries.save(CompanyEntry.found(new Company("44555666000199", "Padaria do Zé", "ZE LTDA", null), WHEN));
		entries.save(CompanyEntry.found(new Company("55666777000100", null, "MERCADO BOM", null), WHEN));
		entries.save(CompanyEntry.found(new Company("66777888000111", "Outro Nome", "X LTDA", null), WHEN));
		entries.save(CompanyEntry.found(new Company("77888999000122", "N".repeat(200), "LONGA LTDA", null), WHEN));
		entries.save(CompanyEntry.found(new Company("88999000000133", "Loja Caixa Alta", "LOJA LTDA", null), WHEN));

		List<JsonNode> preview = list(api().get("/api/payees/standardize").ok());

		assertThat(preview).hasSize(3);
		JsonNode registry = preview.stream().filter(p -> p.get("payeeId").asLong() == fromBankId).findFirst().orElseThrow();
		assertThat(registry.get("to").asString()).isEqualTo("Padaria do Zé");
		assertThat(registry.get("fromRegistry").asBoolean()).isTrue();
		// o nome do CNPJ igual ao nome mostrado não propõe; o que não cabe ou é igual cai na regra de hoje
		assertThat(preview.stream().map(p -> p.get("payeeId").asLong())).doesNotContain(sameId, nicknamedId);
		assertThat(preview.stream().filter(p -> p.get("payeeId").asLong() == longId).findFirst().orElseThrow()
			.get("fromRegistry").asBoolean()).isFalse();
		JsonNode rule = preview.stream().filter(p -> p.get("payeeId").asLong() == upperId).findFirst().orElseThrow();
		assertThat(rule.get("to").asString()).isEqualTo("Loja Caixa Alta");
		assertThat(rule.get("fromRegistry").asBoolean()).isFalse();
		assertThat(text(payee(fromBankId).get("nickname"))).isNull();

		JsonNode applied = api().post(Map.of(), "/api/payees/standardize").ok();

		assertThat(applied.get("count").asInt()).isEqualTo(3);
		assertThat(text(payee(fromBankId).get("nickname"))).isEqualTo("Padaria do Zé");
		assertThat(text(payee(nicknamedId).get("nickname"))).isEqualTo("Meu apelido");
		assertThat(text(payee(sameId).get("nickname"))).isNull();
		assertThat(text(payee(longId).get("nickname"))).isEqualTo("Pag*Longa");

		undo(applied.get("batchId").asLong()).ok();

		assertThat(text(payee(fromBankId).get("nickname"))).isNull();
		assertThat(text(payee(upperId).get("nickname"))).isNull();
	}

	@Test
	void thePendingOfARegisteredPayeeGetsTheGuessOfTheSameActivityClass() {
		long checking = checking("Banco Ramo CNPJ");
		long food = category("Alimentação Ramo");
		JsonNode lanche = withDocument(checking, "2026-10-01", "LANCHONETE UM", "55666777000122");
		JsonNode cafe = withDocument(checking, "2026-10-02", "CAFE NOVO", "66777888000133");
		createPayee(lanche);
		createPayee(cafe);
		correct(lanche.get("id").asLong(), Map.of("scope", "ONLY_THIS", "accountId", food)).ok();
		entries.save(CompanyEntry.found(new Company("55666777000122", null, "LANCHONETE UM LTDA", "5611201"), WHEN));
		entries.save(CompanyEntry.found(new Company("66777888000133", null, "CAFE NOVO LTDA", "5611203"), WHEN));

		JsonNode item = queue("2026-10").stream()
			.filter(i -> i.get("transaction").get("id").asLong() == cafe.get("id").asLong())
			.findFirst()
			.orElseThrow();

		assertThat(item.get("guesses")).hasSize(1);
		assertThat(item.get("guesses").get(0).get("basis").asString()).isEqualTo("ACTIVITY");
		assertThat(item.get("guesses").get(0).get("accountId").asLong()).isEqualTo(food);
	}
}
