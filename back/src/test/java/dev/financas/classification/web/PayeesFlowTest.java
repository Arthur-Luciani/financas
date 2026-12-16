package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;

/**
 * A tela Favorecidos (ADR-0008): o nome cortado é sugerido para juntar; juntar leva as regras do outro;
 * desfazer recria o outro com os mesmos identificadores e regras.
 */
class PayeesFlowTest extends ClassificationFlowTest {

	@Autowired
	CompanyEntryRepository companies;

	@Test
	void theEntryCarriesTheCompanyCardTheCountPerIdentifierAndTheDetailedSuggestion() {
		long checking = checking("Conta Ficha");
		long matriz = payeeWithDocument(checking, "Padaria Ficha", "13245678000190", "2026-08-02");
		long filial = payeeWithDocument(checking, "Ficha Centro", "13245678000270", "2026-08-03");
		payeeWithDocument(checking, "Ficha Centro", "13245678000270", "2026-08-09");
		companies.save(CompanyEntry.found(new Company("13245678000190", "Padaria Ficha", "FICHA COMERCIO LTDA", "1091102",
				"Fabricação de produtos de padaria e confeitaria"), java.time.Instant.parse("2026-10-01T00:00:00Z")));

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == matriz).findFirst().orElseThrow();

		JsonNode company = entry.get("company");
		assertThat(company.get("cnpj").asString()).isEqualTo("13245678000190");
		assertThat(company.get("legalName").asString()).isEqualTo("Ficha Comercio Ltda");
		assertThat(company.get("tradeName").asString()).isEqualTo("Padaria Ficha");
		assertThat(company.get("activity").asString()).startsWith("Fabricação de produtos de padaria");
		assertThat(list(entry.get("identifiers"))).allSatisfy(i -> assertThat(i.get("transactionCount").asInt()).isEqualTo(1));
		assertThat(entry.get("firstDate").asString()).isEqualTo("2026-08-02");
		JsonNode suggestion = list(entry.get("mergeSuggestions")).getFirst();
		assertThat(suggestion.get("payeeId").asLong()).isEqualTo(filial);
		assertThat(suggestion.get("transactionCount").asInt()).isEqualTo(2);
		assertThat(suggestion.get("firstDate").asString()).isEqualTo("2026-08-03");
		assertThat(suggestion.get("lastDate").asString()).isEqualTo("2026-08-09");
		assertThat(suggestion.get("cnpj").asString()).isEqualTo("13245678000270");
		assertThat(payees().stream().filter(p -> p.get("id").asLong() == filial).findFirst().orElseThrow().get("company").isNull())
			.isTrue();
	}

	@Test
	void notTheSameDismissesTheSuggestionForBothSidesAndItDoesNotComeBack() {
		long checking = checking("Conta Diferentes");
		long a = payeeWithDocument(checking, "Loja Diferente", "24356789000190", "2026-08-02");
		long b = payeeWithDocument(checking, "Diferente Shopping", "24356789000270", "2026-08-03");
		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == a).findFirst().orElseThrow();
		String signature = list(entry.get("mergeSuggestions")).getFirst().get("signature").asString();
		int chip = api().get("/api/payees").ok().get("mergeCount").asInt();
		assertThat(merging()).contains(a, b);

		api().post(Map.of("signature", signature), "/api/payees/merge-suggestions/dismissed").ok();
		api().post(Map.of("signature", signature), "/api/payees/merge-suggestions/dismissed").ok();

		for (long id : new long[] { a, b }) {
			assertThat(list(payees().stream().filter(p -> p.get("id").asLong() == id).findFirst().orElseThrow()
				.get("mergeSuggestions"))).isEmpty();
		}
		assertThat(api().get("/api/payees").ok().get("mergeCount").asInt()).as("o chip baixa pelos dois lados")
			.isEqualTo(chip - 2);
		assertThat(merging()).doesNotContain(a, b);
	}

	/** Os favorecidos do filtro "Juntar?". */
	private List<Long> merging() {
		return list(api().get("/api/payees?filter=MERGE&limit=200").ok()).stream()
			.filter(p -> !p.get("id").isNull())
			.map(p -> p.get("id").asLong())
			.toList();
	}

	@Test
	void mergingACutNameAndUndoingIt() {
		long checking = checking("Santander");
		long people = category("Pessoas");
		JsonNode full = pix(checking, "-10.00", "2026-08-02", "Rosana Aparecida Dias Lima");
		JsonNode cut = pix(checking, "-20.00", "2026-08-03", "ROSANA APARECIDA DIAS LIM");
		long rosana = api().post(Map.of("transactionId", full.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		long other = api().post(Map.of("transactionId", cut.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		long rule = createRule(Map.of("payeeId", other, "direction", "OUT", "amountMin", "20", "amountMax", "20",
				"title", "Presente")).ok().get("rule").get("id").asLong();

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == rosana).findFirst().orElseThrow();
		assertThat(list(entry.get("mergeSuggestions"))).singleElement()
			.satisfies(s -> assertThat(s.get("payeeId").asLong()).isEqualTo(other))
			.satisfies(s -> assertThat(s.get("reason").asString()).isEqualTo("TRUNCATED_NAME"));

		JsonNode merged = api().post(Map.of("otherId", other), "/api/payees/{id}/merge", rosana).ok();
		assertThat(list(merged.get("payee").get("identifiers"))).hasSize(2);
		assertThat(rules().stream().filter(r -> r.get("rule").get("id").asLong() == rule).findFirst().orElseThrow()
			.get("rule").get("payeeId").asLong()).isEqualTo(rosana);
		long nicknameChangeSet = api().put(new HashMap<>(Map.of("nickname", "Rosana")), "/api/payees/{id}", rosana).ok()
			.get("changeSetId").asLong();
		long ruleChangeSet = createRule(Map.of("payeeId", rosana, "counterAccountId", people)).ok().get("changeSetId").asLong();
		assertThat(counterAccount(transaction(full.get("id").asLong()))).isEqualTo(people);

		undo(ruleChangeSet).ok();
		undo(nicknameChangeSet).ok();
		undo(merged.get("changeSetId").asLong()).ok();

		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).map(p -> p.get("id").asLong()))
			.contains(rosana, other);
		assertThat(rules().stream().filter(r -> r.get("rule").get("id").asLong() == rule).findFirst().orElseThrow()
			.get("rule").get("payeeId").asLong()).isEqualTo(other);
		assertThat(pending(transaction(full.get("id").asLong()))).isTrue();
	}

	@Test
	void branchesOfTheSameCompanyAreSuggestedToJoinByTheCnpjBase() {
		long checking = checking("Conta Filiais");
		long matriz = payeeWithDocument(checking, "Padaria Estrela", "12345678000190", "2026-08-02");
		long filial = payeeWithDocument(checking, "Estrela Centro", "12345678000270", "2026-08-03");
		long other = payeeWithDocument(checking, "Mercado Bom Preço", "87654321000100", "2026-08-04");

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == matriz).findFirst().orElseThrow();
		assertThat(list(entry.get("mergeSuggestions"))).singleElement().satisfies(s -> {
			assertThat(s.get("payeeId").asLong()).isEqualTo(filial);
			assertThat(s.get("reason").asString()).isEqualTo("SAME_COMPANY");
		});
		JsonNode unrelated = payees().stream().filter(p -> p.get("id").asLong() == other).findFirst().orElseThrow();
		assertThat(list(unrelated.get("mergeSuggestions"))).isEmpty();

		api().post(Map.of("otherId", filial), "/api/payees/{id}/merge", matriz).ok();
		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).map(p -> p.get("id").asLong()))
			.contains(matriz)
			.doesNotContain(filial);
	}

	private long payeeWithDocument(long account, String name, String document, String date) {
		JsonNode tx = record(account, "-10.00", date, "PIX", "PIX ENVIADO",
				Map.of("name", name, "document", document, "personType", "COMPANY"));
		return api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok().get("payee").get("id")
			.asLong();
	}

	@Test
	void standardizingNamesFillsOnlyTheEmptyNicknamesInOneChangeSetThatUndoes() {
		long checking = checking("Nubank");
		JsonNode padaria = pix(checking, "-10.00", "2026-09-02", "PADARIA DO ZÉ LTDA");
		JsonNode mercado = pix(checking, "-20.00", "2026-09-03", "MERCADO BOM PRECO");
		JsonNode ifood = pix(checking, "-30.00", "2026-09-04", "iFood");
		long padariaId = createPayee(padaria);
		long mercadoId = createPayee(mercado);
		long ifoodId = createPayee(ifood);
		// o favorecido nasce sem apelido; o que foi dado por você tem de sobreviver
		api().put(new HashMap<>(Map.of("nickname", "MERCADÃO DO BAIRRO")), "/api/payees/{id}", mercadoId).ok();
		assertThat(nickname(ifoodId)).isNull();

		JsonNode preview = api().get("/api/payees/standardize").ok();
		// o banco é da classe toda: os favorecidos de outros testes sem apelido também entram na prévia, só os daqui importam
		assertThat(list(preview).stream().filter(p -> List.of(padariaId, mercadoId, ifoodId).contains(p.get("payeeId").asLong())))
			.singleElement()
			.satisfies(p -> {
				assertThat(p.get("payeeId").asLong()).isEqualTo(padariaId);
				assertThat(p.get("from").asString()).isEqualTo("PADARIA DO ZÉ LTDA");
				assertThat(p.get("to").asString()).isEqualTo("Padaria do Zé Ltda");
			});
		assertThat(nickname(padariaId)).isNull();

		JsonNode applied = api().post(Map.of(), "/api/payees/standardize").ok();
		assertThat(applied.get("count").asInt()).isEqualTo(list(preview).size());
		assertThat(nickname(padariaId)).isEqualTo("Padaria do Zé Ltda");
		assertThat(nickname(mercadoId)).isEqualTo("MERCADÃO DO BAIRRO");
		assertThat(nickname(ifoodId)).isNull();
		assertThat(resolution(padaria.get("id").asLong()).get("name").asString()).isEqualTo("Padaria do Zé Ltda");
		assertThat(list(api().get("/api/payees/standardize").ok())).isEmpty();
		assertThat(api().post(Map.of(), "/api/payees/standardize").ok().get("changeSetId").isNull()).isTrue();

		undo(applied.get("changeSetId").asLong()).ok();
		assertThat(nickname(padariaId)).isNull();
		assertThat(nickname(mercadoId)).isEqualTo("MERCADÃO DO BAIRRO");
	}

	@Test
	void anUppercaseNameLongerThanTheNicknameLimitIsLeftOutInsteadOfFailingTheChangeSet() {
		long checking = checking("Bradesco");
		JsonNode longName = pix(checking, "-10.00", "2026-09-02",
				"SHPP BRASIL INSTITUICAO DE PAGAMENTO E SERVICOS DE PAGAMENTOS LTDA");
		JsonNode shortName = pix(checking, "-20.00", "2026-09-03", "CONFEITARIA DO ZÉ LTDA");
		long longId = createPayee(longName);
		long shortId = createPayee(shortName);

		List<JsonNode> preview = list(api().get("/api/payees/standardize").ok());
		assertThat(preview.stream().filter(p -> List.of(longId, shortId).contains(p.get("payeeId").asLong())))
			.singleElement()
			.satisfies(p -> assertThat(p.get("payeeId").asLong()).isEqualTo(shortId));
		assertThat(api().post(Map.of(), "/api/payees/standardize").ok().get("count").asInt()).isEqualTo(preview.size());
		assertThat(nickname(shortId)).isEqualTo("Confeitaria do Zé Ltda");
		assertThat(nickname(longId)).isNull();
	}

	@Test
	void aNewPayeeFromAnUppercaseNameStartsWithoutNicknameAndShowsTheNameStandardized() {
		long checking = checking("C6");
		JsonNode tx = pix(checking, "-10.00", "2026-09-02", "LOJA DO JOAO");

		long id = createPayee(tx);

		assertThat(nickname(id)).isNull();
		assertThat(resolution(tx.get("id").asLong()).get("name").asString()).isEqualTo("Loja do Joao");
	}

	@Test
	void anUppercaseNameWithoutPayeeIsShownStandardizedAndStillFoundInUppercase() {
		long checking = checking("Inter");
		JsonNode tx = pix(checking, "-10.00", "2026-09-02", "EMPORIO SEM CADASTRO");

		assertThat(resolution(tx.get("id").asLong()).get("name").asString()).isEqualTo("Emporio Sem Cadastro");
		assertThat(payees().stream().map(p -> p.get("name").asString())).contains("Emporio Sem Cadastro");
	}

	@Test
	void theListCarriesTheRuleHintOnlyForThePayeeThatNeedsARule() {
		long checking = checking("Pede Regra Bank");
		String recent = java.time.LocalDate.now(java.time.ZoneId.systemDefault()).minusDays(3).toString();
		long a = category("Pede Regra Cat A");
		long b = category("Pede Regra Cat B");
		for (String[] each : new String[][] { { "-10.00", "A" }, { "-12.00", "A" }, { "-14.00", "A" }, { "-30.00", "B" } }) {
			correct(pix(checking, each[0], recent, "Sacolao Pede Regra").get("id").asLong(),
					Map.of("accountId", each[1].equals("A") ? a : b)).ok();
		}
		// a regra proposta nasce desta, e os 3 de 10 a 14 são a base dela (ADR-0040)
		pix(checking, "-11.00", recent, "Sacolao Pede Regra");
		pix(checking, "-5.00", recent, "Sacolao Calmo");

		assertThat(payees().stream()
			.filter(p -> p.get("name").asString().equals("Sacolao Pede Regra"))
			.findFirst()
			.orElseThrow()
			.get("ruleHint")
			.get("text")
			.asString()).isEqualTo("4 à mão em 2 categorias diferentes nos últimos 90 dias");
		assertThat(payees().stream()
			.filter(p -> p.get("name").asString().equals("Sacolao Calmo"))
			.findFirst()
			.orElseThrow()
			.get("ruleHint")
			.isNull()).isTrue();
	}

	private long createPayee(JsonNode transaction) {
		return api().post(Map.of("transactionId", transaction.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
	}

	private String nickname(long payeeId) {
		JsonNode nickname = payees().stream()
			.filter(p -> !p.get("id").isNull() && p.get("id").asLong() == payeeId)
			.findFirst()
			.orElseThrow()
			.get("nickname");
		return nickname.isNull() ? null : nickname.asString();
	}

	@Test
	void separatingANameLeavesTheClassifiedWhereTheyAreAndTheNextOnesGoToReview() {
		long checking = checking("Itaú");
		long market = category("Mercadinho");
		JsonNode a = pix(checking, "-10.00", "2026-09-02", "Aurora");
		JsonNode b = pix(checking, "-20.00", "2026-09-03", "AuroraVilanova");
		long aurora = api().post(Map.of("transactionId", a.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		api().post(Map.of("name", "AuroraVilanova"), "/api/payees/{id}/merge", aurora).ok();
		payeeRule(aurora, market);
		assertThat(counterAccount(transaction(b.get("id").asLong()))).isEqualTo(market);

		api().post(Map.of("kind", "NAME", "value", "AURORAVILANOVA"), "/api/payees/{id}/separate", aurora).ok();

		// o que já foi classificado fica (ADR-0036: sem exceção da identidade); a próxima do nome separado é pendente
		assertThat(counterAccount(transaction(b.get("id").asLong()))).isEqualTo(market);
		assertThat(counterAccount(transaction(a.get("id").asLong()))).isEqualTo(market);
		assertThat(pending(pix(checking, "-30.00", "2026-09-04", "AuroraVilanova"))).isTrue();
	}

	@Test
	void theListTellsTheAccountsOfItsOwnTransactionsAndARuleToAnotherAccountClassifiesThem() {
		long checking = checking("Banco Azul");
		long savings = savings("Poupança Azul");
		JsonNode sent = pix(checking, "-50.00", "2026-09-04", "Teodoro");
		long teodoro = api().post(Map.of("transactionId", sent.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();

		JsonNode entry = payees().stream().filter(p -> p.get("id").asLong() == teodoro).findFirst().orElseThrow();
		assertThat(list(entry.get("factAccountIds")).stream().map(JsonNode::asLong)).containsExactly(checking);
		assertThat(pending(transaction(sent.get("id").asLong()))).isTrue();

		payeeRule(teodoro, savings);
		assertThat(counterAccount(transaction(sent.get("id").asLong()))).isEqualTo(savings);
	}

	@Test
	void joiningBringsTransactionsFromTheAccountOfARuleAndIsRefused() {
		long checking = checking("Banco Verde");
		long savings = savings("Poupança Verde");
		JsonNode fromChecking = pix(checking, "-30.00", "2026-09-05", "Valquíria Souza");
		JsonNode fromSavings = pix(savings, "-40.00", "2026-09-06", "VALQUIRIA SOUZA SANTOS");
		pix(savings, "-45.00", "2026-09-07", "VALQUIRIA S");
		long valquiria = api().post(Map.of("transactionId", fromChecking.get("id").asLong()), "/api/payees").ok()
			.get("payee").get("id").asLong();
		api().put(new HashMap<>(Map.of("nickname", "Valquíria")), "/api/payees/{id}", valquiria).ok();
		payeeRule(valquiria, savings);
		long other = api().post(Map.of("transactionId", fromSavings.get("id").asLong()), "/api/payees").ok()
			.get("payee").get("id").asLong();

		var merged = api().post(Map.of("otherId", other), "/api/payees/{id}/merge", valquiria);
		var named = api().post(Map.of("name", "VALQUIRIA S"), "/api/payees/{id}/merge", valquiria);

		String refusal = "\"Poupança Verde\" é a conta das transações de Valquíria: uma regra do favorecido para ela seria uma transferência para ela mesma";
		assertThat(merged.status()).isEqualTo(400);
		assertThat(merged.body().get("message").asString()).isEqualTo(refusal);
		assertThat(named.status()).isEqualTo(400);
		assertThat(named.body().get("message").asString()).isEqualTo(refusal);
		assertThat(payees().stream().filter(p -> !p.get("id").isNull()).map(p -> p.get("id").asLong()))
			.contains(valquiria, other);
		assertThat(counterAccount(transaction(fromChecking.get("id").asLong()))).isEqualTo(savings);
	}

	@Test
	void correctingByThePayeeWithTheAccountOfItsOtherTransactionsIsRefused() {
		long checking = checking("Banco Roxo");
		long savings = savings("Poupança Roxa");
		JsonNode fromChecking = pix(checking, "-60.00", "2026-09-08", "Wanderley");
		pix(savings, "-70.00", "2026-09-09", "Wanderley");

		var refused = correct(fromChecking.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", savings, "title", "Wander"));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo(
				"\"Poupança Roxa\" é a conta das transações de Wander: uma regra do favorecido para ela seria uma transferência para ela mesma");
		assertThat(pending(transaction(fromChecking.get("id").asLong()))).isTrue();
		assertThat(payees().stream().filter(p -> p.get("name").asString().equals("Wanderley")).map(p -> p.get("id")))
			.allMatch(JsonNode::isNull);
	}

	@Test
	void joiningDropsTheDirectionRuleOfTheAbsorbedPayeeThatTheOneKeptCoversAndMovesTheOthers() {
		long checking = checking("Banco Cinza");
		long market = category("Mercado Cinza");
		long bakery = category("Padaria Cinza");
		long gifts = category("Presentes Cinza");
		long kept = createPayee(pix(checking, "-10.00", "2026-09-02", "Casa Cinza"));
		long absorbed = createPayee(pix(checking, "-20.00", "2026-09-03", "Casa Cinza Loja"));
		createRule(Map.of("payeeId", kept, "direction", "IN", "counterAccountId", market)).ok();
		payeeRule(absorbed, bakery);
		createRule(Map.of("payeeId", absorbed, "direction", "IN", "counterAccountId", gifts)).ok();

		api().post(Map.of("otherId", absorbed), "/api/payees/{id}/merge", kept).ok();

		// a de entrada do absorvido sai (a do que fica já cobre a entrada); a sem direção, que ele não cobre, passa
		assertThat(payeeRules(kept)).extracting(rule -> rule.get("counterAccountId").asLong())
			.containsExactlyInAnyOrder(market, bakery);
		assertThat(payeeRules(absorbed)).isEmpty();
	}

	private List<JsonNode> payeeRules(long payee) {
		return rules().stream()
			.map(entry -> entry.get("rule"))
			.filter(rule -> !rule.get("payeeId").isNull() && rule.get("payeeId").asLong() == payee)
			.toList();
	}
}
