package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * Revisar com "Lembrar a categoria" (ADR-0002; ADR-0033, item 2): "Sempre para" grava só a categoria
 * padrão do favorecido e as pendentes dele saem da fila juntas; o nome digitado é desta transação;
 * desfazer volta tudo, inclusive o cadastro.
 */
class ReviewFlowTest extends ClassificationFlowTest {

	@Test
	void rememberingKeepsTheTypedNameOnThisOneTakesTheOthersAlongAndUndoBringsEverythingBack() {
		long checking = checking("Santander");
		long market = category("Mercado");
		JsonNode first = pix(checking, "-87.40", "2026-08-03", "Primor Supermerca");
		JsonNode second = pix(checking, "-40.10", "2026-08-10", "PRIMOR SUPERMERCA");
		JsonNode third = pix(checking, "-12.00", "2026-08-20", "Primor  Supermerca");
		JsonNode other = pix(checking, "-30.00", "2026-08-21", "Uber do Brasil");
		assertThat(queue("2026-08")).hasSize(4);

		JsonNode decision = review(first.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", market, "title", "Compra do mês")).ok();

		assertThat(counterAccount(decision.get("transaction"))).isEqualTo(market);
		assertThat(decision.get("transaction").get("source").asString()).isEqualTo("RULE");
		// o nome digitado é desta transação; o favorecido só ganha a categoria (ADR-0033, item 2)
		assertThat(decision.get("transaction").get("title").asString()).isEqualTo("Compra do mês");
		assertThat(decision.get("resolution").get("name").asString()).isEqualTo("Compra do mês");
		assertThat(payeesWithRuleTo(market))
			.singleElement()
			.satisfies(p -> assertThat(p.get("nickname").isNull()).isTrue());
		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong)
			.containsExactly(second.get("id").asLong(), third.get("id").asLong());
		assertThat(queue("2026-08")).singleElement()
			.satisfies(item -> assertThat(item.get("transaction").get("id").asLong()).isEqualTo(other.get("id").asLong()));
		// as que saíram junto ficam com o nome delas, não com o digitado
		assertThat(resolution(third.get("id").asLong()).get("name").asString()).isEqualTo("Primor  Supermerca");
		assertThat(api().get("/api/history?limit=1").ok().get("changeSets").get(0).get("summary").asString())
			.startsWith("Sempre para ")
			.endsWith(" → Mercado");
		long changeSet = decision.get("changeSetId").asLong();

		undo(changeSet).ok();

		assertThat(queue("2026-08")).hasSize(4);
		assertThat(pending(transaction(first.get("id").asLong()))).isTrue();
		assertThat(transaction(first.get("id").asLong()).get("title").isNull()).isTrue();
		assertThat(payeesWithRuleTo(market)).isEmpty();
		assertThat(resolution(first.get("id").asLong()).get("name").asString()).isEqualTo("Primor Supermerca");
	}

	@Test
	void rememberingLeavesThePayeeNicknameAlone() {
		long checking = checking("Caixa");
		long bakery = category("Padaria");
		JsonNode named = pix(checking, "-9.00", "2026-05-02", "PAG*JOSE");
		JsonNode bread = pix(checking, "-12.50", "2026-05-09", "PAG*JOSE");
		// o apelido vem da sidebar, sem categoria: as duas continuam pendentes
		correct(named.get("id").asLong(), Map.of("scope", "PAYEE", "title", "Padaria do Zé")).ok();
		assertThat(queue("2026-05")).hasSize(2);

		JsonNode decision = review(bread.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", bakery, "title", "Pão de queijo")).ok();

		assertThat(decision.get("transaction").get("title").asString()).isEqualTo("Pão de queijo");
		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(named.get("id").asLong());
		assertThat(resolution(named.get("id").asLong()).get("name").asString()).isEqualTo("Padaria do Zé");
		assertThat(payeesWithRuleTo(bakery))
			.singleElement()
			.satisfies(p -> assertThat(p.get("nickname").asString()).isEqualTo("Padaria do Zé"));
	}

	@Test
	void theQueueSaysWhereTheNameComesFromSoTheScreenOnlyShowsAnOwnNameAlongsideThePayee() {
		long checking = checking("Origem do nome");
		JsonNode plain = pix(checking, "-30.00", "2026-04-02", "Floricultura Aurora");
		JsonNode titled = pix(checking, "-15.00", "2026-04-05", "Papelaria Horizonte");
		api().patch(Map.of("title", "Remédio da gripe"), "/api/transactions/{id}", titled.get("id").asLong()).ok();

		List<JsonNode> pending = queue("2026-04");

		assertThat(pending).filteredOn(i -> i.get("transaction").get("id").asLong() == titled.get("id").asLong())
			.singleElement()
			.satisfies(i -> {
				assertThat(i.get("nameSource").asString()).isEqualTo("MANUAL");
				assertThat(i.get("name").asString()).isEqualTo("Remédio da gripe");
				assertThat(i.get("payeeName").asString()).isNotEqualTo("Remédio da gripe");
			});
		assertThat(pending).filteredOn(i -> i.get("transaction").get("id").asLong() == plain.get("id").asLong())
			.singleElement()
			.satisfies(i -> assertThat(i.get("nameSource").asString()).isIn("NICKNAME", "REPORTED"));
	}

	@Test
	void rememberingWithoutATypedNameKeepsTheTitleAndTheSameNameAsThePayeeHasNone() {
		long checking = checking("Original");
		long pharmacy = category("Farmácia");
		JsonNode titled = pix(checking, "-30.00", "2026-04-02", "Drogaria Bela");
		JsonNode plain = pix(checking, "-15.00", "2026-04-05", "Drogaria Bela");
		api().patch(Map.of("title", "Remédio da gripe"), "/api/transactions/{id}", titled.get("id").asLong()).ok();

		JsonNode decision = review(titled.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", pharmacy)).ok();

		assertThat(decision.get("transaction").get("title").asString()).isEqualTo("Remédio da gripe");
		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(plain.get("id").asLong());

		JsonNode glasses = pix(checking, "-220.00", "2026-04-20", "OTICA LUX");
		JsonNode same = review(glasses.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", pharmacy, "title", resolution(glasses.get("id").asLong()).get("name").asString())).ok();

		assertThat(same.get("transaction").get("title").isNull()).isTrue();
	}

	@Test
	void theQueueNamesThePayeeEvenWithoutRegistrationOrWithATitle() {
		long checking = checking("Next");
		JsonNode titled = pix(checking, "-19.90", "2026-01-05", "BANCA DO CENTRO");
		api().patch(Map.of("title", "Revista"), "/api/transactions/{id}", titled.get("id").asLong()).ok();

		assertThat(queue("2026-01")).singleElement().satisfies(item -> {
			assertThat(item.get("name").asString()).isEqualTo("Revista");
			assertThat(item.get("payeeName").asString()).isEqualTo("Banca do Centro");
		});
	}

	@Test
	void theItemSaysWhichPendingOfAnyMonthLeaveWithItAndTheDecisionTakesExactlyThose() {
		long checking = checking("Banco Pan");
		long gym = category("Musculação");
		JsonNode august = pix(checking, "-99.90", "2026-08-05", "Zamp Academia");
		JsonNode sameMonth = pix(checking, "-99.90", "2026-08-25", "ZAMP ACADEMIA");
		JsonNode july = pix(checking, "-99.90", "2026-07-05", "Zamp Academia");
		JsonNode september = pix(checking, "-99.90", "2026-09-05", "Zamp Academia");
		JsonNode alreadyDecided = pix(checking, "-15.00", "2026-06-05", "Zamp Academia");
		correct(alreadyDecided.get("id").asLong(), Map.of("scope", "ONLY_THIS", "accountId", category("Lanche"))).ok();
		record(checking, "-2.50", "2026-08-07", "FEE", "TARIFA", null);
		List<Long> expected = List.of(july.get("id").asLong(), sameMonth.get("id").asLong(),
				september.get("id").asLong());

		assertThat(queue("2026-08")).allSatisfy(i -> {
			assertThat(i.has("alike")).isFalse();
			assertThat(i.has("remember")).isFalse();
		});
		JsonNode decision = review(august.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", gym)).ok();

		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactlyElementsOf(expected.stream()
			.sorted()
			.toList());
		assertThat(pending(transaction(alreadyDecided.get("id").asLong()))).isFalse();
		assertThat(counterAccount(transaction(alreadyDecided.get("id").asLong()))).isNotEqualTo(gym);
	}

	@Test
	void theItemGuessesFromWhereThePayeeWentAndHasNoGuessWithoutBase() {
		long checking = checking("Banco Lume");
		long market = category("Mercearia");
		long snack = category("Lanchinho");
		for (String[] before : new String[][] { { "2026-03-02", "Mercearia" }, { "2026-03-09", "Lanchinho" },
				{ "2026-03-16", "Mercearia" } }) {
			long id = pix(checking, "-12.00", before[0], "Empório Lume").get("id").asLong();
			correct(id, Map.of("scope", "ONLY_THIS", "accountId", before[1].equals("Mercearia") ? market : snack)).ok();
		}
		JsonNode guessed = pix(checking, "-14.00", "2026-04-02", "EMPORIO LUME");
		JsonNode unknown = pix(checking, "-80.00", "2026-04-03", "Oficina Quilombo");

		List<JsonNode> queue = queue("2026-04");

		assertThat(queue).filteredOn(i -> i.get("transaction").get("id").asLong() == guessed.get("id").asLong())
			.singleElement()
			.satisfies(item -> {
				assertThat(item.get("guesses")).extracting(g -> g.get("accountId").asLong())
					.containsExactly(market, snack);
				JsonNode first = item.get("guesses").get(0);
				assertThat(first.get("basis").asString()).isEqualTo("PAYEE");
				assertThat(first.get("count").asInt()).isEqualTo(2);
				assertThat(first.get("total").asInt()).isEqualTo(3);
			});
		assertThat(queue).filteredOn(i -> i.get("transaction").get("id").asLong() == unknown.get("id").asLong())
			.singleElement()
			.satisfies(item -> assertThat(item.get("guesses")).isEmpty());
	}

	@Test
	void anyTransactionHasTheSameGuessesAsTheReviewClassifiedOrNot() {
		long checking = checking("Banco Sereno");
		long bakery = category("Panificadora");
		long sweets = category("Doceria");
		List<Long> classified = new ArrayList<>();
		for (String[] before : new String[][] { { "2026-06-02", "Panificadora" }, { "2026-06-09", "Doceria" },
				{ "2026-06-16", "Panificadora" } }) {
			long id = pix(checking, "-9.00", before[0], "Forno Sereno").get("id").asLong();
			correct(id, Map.of("scope", "ONLY_THIS", "accountId", before[1].equals("Panificadora") ? bakery : sweets))
				.ok();
			classified.add(id);
		}
		long pending = pix(checking, "-11.00", "2026-07-02", "FORNO SERENO").get("id").asLong();
		long unknown = pix(checking, "-70.00", "2026-07-03", "Vidraçaria Nascente").get("id").asLong();

		List<JsonNode> ofThePending = list(api().get("/api/transactions/{id}/guesses", pending).ok());
		assertThat(ofThePending).extracting(g -> g.get("accountId").asLong()).containsExactly(bakery, sweets);
		assertThat(ofThePending.getFirst().get("basis").asString()).isEqualTo("PAYEE");
		assertThat(ofThePending.getFirst().get("count").asInt()).isEqualTo(2);
		assertThat(ofThePending.getFirst().get("total").asInt()).isEqualTo(3);
		JsonNode inTheQueue = queue("2026-07").stream()
			.filter(i -> i.get("transaction").get("id").asLong() == pending)
			.findFirst()
			.orElseThrow();
		assertThat(inTheQueue.get("guesses")).isEqualTo(api().get("/api/transactions/{id}/guesses", pending).ok());

		// a classificada também tem palpite (a folha de correção abre em qualquer uma), sem contar a si mesma: a categoria
		// que ela tem hoje não é base para corrigi-la
		List<JsonNode> ofTheClassified = list(api().get("/api/transactions/{id}/guesses", classified.get(1)).ok());
		assertThat(ofTheClassified).extracting(g -> g.get("accountId").asLong()).containsExactly(bakery);
		assertThat(ofTheClassified.getFirst().get("count").asInt()).isEqualTo(2);
		assertThat(ofTheClassified.getFirst().get("total").asInt()).isEqualTo(2);
		assertThat(list(api().get("/api/transactions/{id}/guesses", unknown).ok())).isEmpty();
		long oneOff = pix(checking, "-300.00", "2026-07-04", "Marmoraria Aurora").get("id").asLong();
		correct(oneOff, Map.of("scope", "ONLY_THIS", "accountId", sweets)).ok();
		assertThat(list(api().get("/api/transactions/{id}/guesses", oneOff).ok())).isEmpty();
		assertThat(api().get("/api/transactions/{id}/guesses", 999_999).status()).isEqualTo(404);
	}

	@Test
	void aPersonAlsoStartsRememberingTheCategory() {
		long checking = checking("PicPay");
		pixToPerson(checking, "-50.00", "2026-02-04", "Fulana de Tal");

		assertThat(queue("2026-02")).singleElement()
			.satisfies(item -> assertThat(item.get("payeeName").asString()).isEqualTo("Fulana de Tal"));
	}

	@Test
	void theReviewRefusesARuleThatDoesNotIncludeTheTransaction() {
		long checking = checking("C6");
		long sport = category("Esporte");
		JsonNode tx = pix(checking, "-55.00", "2026-03-10", "Quadra Central");

		var refused = review(tx.get("id").asLong(),
				Map.of("scope", "RULE", "accountId", sport, "payeeOfTransaction", true, "rule", Map.of("direction", "IN")));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(pending(transaction(tx.get("id").asLong()))).isTrue();
	}

	@Test
	void theReviewRefusesARuleFromATransactionThatIsNotPending() {
		long checking = checking("Safra");
		long sport = category("Natação");
		long tx = pix(checking, "-55.00", "2026-03-10", "Quadra Central").get("id").asLong();
		review(tx, Map.of("scope", "ONLY_THIS", "accountId", sport)).ok();

		var refused = review(tx, Map.of("scope", "RULE", "accountId", sport, "payeeOfTransaction", true,
				"rule", Map.of("direction", "OUT")));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("A regra da revisão parte de uma transação pendente");
	}

	@Test
	void aPaymentIntermediaryIsRememberedLikeAnyPayee() {
		long checking = checking("Inter");
		long shopping = category("Compras");
		JsonNode first = pix(checking, "-80.00", "2026-06-04", "PIX Marketplace");
		JsonNode second = pix(checking, "-35.00", "2026-06-12", "PIX MARKETPLACE");
		assertThat(queue("2026-06")).hasSize(2);

		JsonNode decision = review(first.get("id").asLong(), Map.of("scope", "PAYEE", "accountId", shopping)).ok();

		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong).containsExactly(second.get("id").asLong());
		assertThat(counterAccount(transaction(second.get("id").asLong()))).isEqualTo(shopping);
		assertThat(payeesWithRuleTo(shopping)).hasSize(1);
		assertThat(counterAccount(pix(checking, "-20.00", "2026-06-20", "PIX Marketplace"))).isEqualTo(shopping);
	}

	@Test
	void outOfRoutineWhileRememberingForThePayeeMarksOnlyThisOne() {
		long checking = checking("Bradesco");
		long gifts = category("Presentes");
		JsonNode first = pix(checking, "-350.00", "2026-07-03", "Loja de Brinquedos");
		JsonNode second = pix(checking, "-40.00", "2026-07-10", "Loja de Brinquedos");
		JsonNode third = pix(checking, "-25.00", "2026-07-20", "Loja de Brinquedos");

		JsonNode decision = review(first.get("id").asLong(),
				Map.of("scope", "PAYEE", "accountId", gifts, "extraordinary", true)).ok();

		JsonNode tx = decision.get("transaction");
		assertThat(counterAccount(tx)).isEqualTo(gifts);
		assertThat(tx.get("source").asString()).isEqualTo("MANUAL");
		assertThat(tx.get("extraordinary").asBoolean()).isTrue();
		assertThat(decision.get("leftTheQueue")).extracting(JsonNode::asLong)
			.containsExactly(second.get("id").asLong(), third.get("id").asLong());
		assertThat(List.of(transaction(second.get("id").asLong()), transaction(third.get("id").asLong())))
			.allSatisfy(other -> {
				assertThat(counterAccount(other)).isEqualTo(gifts);
				assertThat(other.get("source").asString()).isEqualTo("RULE");
				assertThat(other.get("extraordinary").asBoolean()).isFalse();
			});
		assertThat(payeesWithRuleTo(gifts)).hasSize(1);
		assertThat(api().get("/api/history?limit=1").ok().get("changeSets").get(0).get("summary").asString())
			.endsWith("· esta fora da rotina");

		undo(decision.get("changeSetId").asLong()).ok();

		assertThat(List.of(first, second, third))
			.allSatisfy(t -> assertThat(pending(transaction(t.get("id").asLong()))).isTrue());
		assertThat(transaction(first.get("id").asLong()).get("extraordinary").asBoolean()).isFalse();
		assertThat(payeesWithRuleTo(gifts)).isEmpty();
	}

	@Test
	void onlyThisClassifiesJustThisOneAsManual() {
		long checking = checking("Itaú");
		long market = category("Feira");
		JsonNode one = pix(checking, "-20.00", "2026-09-03", "Barraca do Zé");
		JsonNode two = pix(checking, "-25.00", "2026-09-04", "Barraca do Zé");

		JsonNode decision = review(one.get("id").asLong(), Map.of("accountId", market, "title", "Pastel")).ok();

		assertThat(decision.get("transaction").get("source").asString()).isEqualTo("MANUAL");
		assertThat(decision.get("transaction").get("title").asString()).isEqualTo("Pastel");
		assertThat(decision.get("leftTheQueue")).isEmpty();
		assertThat(pending(transaction(two.get("id").asLong()))).isTrue();
	}

	@Test
	void aDecisionNeedsAnAccount() {
		long checking = checking("Nubank");
		JsonNode tx = pix(checking, "-1.00", "2026-09-05", "Banca");

		var refused = review(tx.get("id").asLong(), Map.of("scope", "ONLY_THIS"));

		assertThat(refused.status()).isEqualTo(400);
		assertThat(refused.body().get("message").asString()).isEqualTo("Informe a conta da classificação");
	}
}
