package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import tools.jackson.databind.JsonNode;

/**
 * O nome do CNPJ (ADR-0046, item 2): é o nome do favorecido sem apelido, na revisão e na lista, calculado e não
 * gravado; o "Padronizar nomes" não o propõe como apelido.
 */
class CompanyNameFlowTest extends ClassificationFlowTest {

	private static final Instant WHEN = Instant.parse("2026-10-31T12:00:00Z");

	@Autowired
	CompanyEntryRepository entries;

	@Autowired
	Reclassifier reclassifier;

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
	void showsTheCompanyNameInTheReviewAndTheListOnlyWhenThereIsAnAnswer() {
		long checking = checking("Banco Nome CNPJ");
		JsonNode known = withDocument(checking, "2026-10-01", "PAG*PADARIA", "11222333000181");
		JsonNode gone = withDocument(checking, "2026-10-02", "PAG*SUMIDA", "22333444000155");
		JsonNode unknown = withDocument(checking, "2026-10-03", "PAG*NOVA", "33444555000122");
		JsonNode noDocument = pix(checking, "-5.00", "2026-10-04", "SEM DOCUMENTO");
		long knownId = createPayee(known);
		long goneId = createPayee(gone);
		long unknownId = createPayee(unknown);
		clearNickname(knownId);
		clearNickname(goneId);
		clearNickname(unknownId);
		entries.save(CompanyEntry.found(new Company("11222333000181", "PADARIA DO ZÉ", "ZE COMERCIO LTDA", "5611203"), WHEN));
		entries.save(CompanyEntry.notFound("22333444000155", WHEN));
		reclassifier.refreshResolutions(null);

		Map<Long, JsonNode> byTx = new HashMap<>();
		queue("2026-10").forEach(item -> byTx.put(item.get("transaction").get("id").asLong(), item));

		JsonNode shown = byTx.get(known.get("id").asLong());
		assertThat(text(shown.get("payeeName"))).isEqualTo("Padaria do Zé");
		assertThat(text(shown.get("name"))).isEqualTo("Padaria do Zé");
		assertThat(shown.has("registryName")).isFalse();
		assertThat(text(byTx.get(gone.get("id").asLong()).get("payeeName"))).isEqualTo("Pag*Sumida");
		assertThat(text(byTx.get(unknown.get("id").asLong()).get("payeeName"))).isEqualTo("Pag*Nova");
		assertThat(text(byTx.get(noDocument.get("id").asLong()).get("payeeName"))).isEqualTo("Sem Documento");
		assertThat(text(payee(knownId).get("name"))).isEqualTo("Padaria do Zé");
		assertThat(text(payee(knownId).get("nameSource"))).isEqualTo("COMPANY");
		assertThat(text(payee(goneId).get("nameSource"))).isEqualTo("REPORTED");
		// mostrar não grava: o apelido continua vazio
		assertThat(text(payee(knownId).get("nickname"))).isNull();
	}

	@Test
	void standardizeSkipsWhoShowsTheCompanyNameAndOnlyFormatsTheBankNameOfTheOthers() {
		long checking = checking("Banco Padroniza CNPJ");
		JsonNode withCompany = withDocument(checking, "2026-10-01", "PAG*PADARIA ZE", "44555666000199");
		JsonNode withoutAnswer = withDocument(checking, "2026-10-02", "PAG*SEM RESPOSTA", "55666777000100");
		JsonNode nicknamed = withDocument(checking, "2026-10-03", "PAG*APELIDADA", "66777888000111");
		long withCompanyId = createPayee(withCompany);
		long withoutAnswerId = createPayee(withoutAnswer);
		long nicknamedId = createPayee(nicknamed);
		clearNickname(withCompanyId);
		clearNickname(withoutAnswerId);
		api().put(new HashMap<>(Map.of("nickname", "Meu apelido")), "/api/payees/{id}", nicknamedId).ok();
		entries.save(CompanyEntry.found(new Company("44555666000199", "Padaria do Zé", "ZE LTDA", null), WHEN));
		entries.save(CompanyEntry.found(new Company("66777888000111", "Outro Nome", "X LTDA", null), WHEN));

		List<JsonNode> preview = list(api().get("/api/payees/standardize").ok());

		// o banco é compartilhado com os outros testes da classe: só os favorecidos deste importam
		List<Long> mine = List.of(withCompanyId, withoutAnswerId, nicknamedId);
		assertThat(preview.stream().map(p -> p.get("payeeId").asLong()).filter(mine::contains))
			.containsExactly(withoutAnswerId);
		JsonNode proposal = preview.stream().filter(p -> p.get("payeeId").asLong() == withoutAnswerId).findFirst().orElseThrow();
		assertThat(proposal.get("payeeId").asLong()).isEqualTo(withoutAnswerId);
		assertThat(proposal.get("to").asString()).isEqualTo("Pag*Sem Resposta");
		assertThat(proposal.has("fromRegistry")).isFalse();

		JsonNode applied = api().post(Map.of(), "/api/payees/standardize").ok();

		assertThat(text(payee(withoutAnswerId).get("nickname"))).isEqualTo("Pag*Sem Resposta");
		assertThat(text(payee(withCompanyId).get("nickname"))).isNull();
		assertThat(text(payee(nicknamedId).get("nickname"))).isEqualTo("Meu apelido");

		undo(applied.get("batchId").asLong()).ok();

		assertThat(text(payee(withoutAnswerId).get("nickname"))).isNull();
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
