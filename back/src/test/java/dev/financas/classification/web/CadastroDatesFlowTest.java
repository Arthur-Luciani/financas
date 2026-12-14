package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.MutableClock;

/**
 * A regra e o favorecido guardam quando foram criados e mudados (ADR-0033, item 3): só o que eles decidem
 * conta como mudança (reordenar não), e o desfazer volta às datas de antes. A lista das regras conta as criadas nos
 * últimos 7 dias (#627, etapa 2).
 */
@Import(CadastroDatesFlowTest.FixedClock.class)
class CadastroDatesFlowTest extends ClassificationFlowTest {

	private static final Instant NOW = Instant.parse("2026-10-23T15:00:00Z");

	private static final MutableClock CLOCK = new MutableClock(NOW, ZoneId.of("America/Sao_Paulo"));

	@Autowired
	private JdbcClient jdbc;

	@AfterEach
	void resetClock() {
		CLOCK.set(NOW);
	}

	@Test
	void aRuleIsStampedWhenCreatedAndWhenWhatItDecidesChanges() {
		long market = category("Mercado");
		long greens = category("Hortifruti");
		Map<String, Object> asCreated = Map.of("counterpartyOp", "IS", "counterpartyText", "Feira", "counterAccountId",
				market);
		JsonNode created = createRule(asCreated).ok().get("rule");
		long id = created.get("id").asLong();
		long other = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Sacolão", "counterAccountId",
				greens)).ok().get("rule").get("id").asLong();
		assertThat(created.get("createdAt").asString()).isEqualTo(NOW.toString());
		assertThat(created.get("updatedAt").asString()).isEqualTo(NOW.toString());

		CLOCK.advance(Duration.ofDays(1));
		// o favorecido de outro teste da classe já deixou a regra dele (ADR-0036): a nova ordem leva todas
		List<Long> order = new ArrayList<>(List.of(id, other));
		rules().forEach(r -> {
			long each = r.get("rule").get("id").asLong();
			if (!order.contains(each)) {
				order.add(each);
			}
		});
		api().put(Map.of("ids", order), "/api/rules/order").ok();
		assertThat(rule(id).get("updatedAt").asString()).isEqualTo(NOW.toString());

		CLOCK.advance(Duration.ofDays(1));
		long changeSet = api().put(Map.of("counterpartyOp", "IS", "counterpartyText", "Feira", "counterAccountId", greens),
				"/api/rules/{id}", id).ok().get("changeSetId").asLong();
		JsonNode edited = rule(id);
		assertThat(edited.get("createdAt").asString()).isEqualTo(NOW.toString());
		assertThat(edited.get("updatedAt").asString()).isEqualTo(NOW.plus(Duration.ofDays(2)).toString());

		undo(changeSet).ok();
		assertThat(rule(id).get("updatedAt").asString()).isEqualTo(NOW.toString());
	}

	@Test
	void aPayeeIsStampedWhenCreatedAndWhenItsDefaultChanges() {
		long checking = checking("Itaú");
		JsonNode tx = pixToPerson(checking, "-55.00", "2026-08-04", "Beltrano Augusto");
		JsonNode created = api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok().get("payee");
		assertThat(created.get("createdAt").asString()).isEqualTo(NOW.toString());

		CLOCK.advance(Duration.ofHours(3));
		JsonNode changed = api().put(new HashMap<>(Map.of("nickname", "Beltrano")), "/api/payees/{id}",
				created.get("id").asLong()).ok().get("payee");

		assertThat(changed.get("createdAt").asString()).isEqualTo(NOW.toString());
		assertThat(changed.get("updatedAt").asString()).isEqualTo(NOW.plus(Duration.ofHours(3)).toString());
	}

	@Test
	void theListOfPayeesTellsWhenEachOneWasCreatedAndChanged() {
		long checking = checking("Santander");
		long people = category("Amigos");
		JsonNode tx = pixToPerson(checking, "-55.00", "2026-08-04", "Fulana Sobral");
		pix(checking, "-9.00", "2026-08-05", "Banca da Esquina");
		long id = api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok().get("payee")
			.get("id").asLong();
		CLOCK.advance(Duration.ofDays(1));
		payeeRule(id, people);

		JsonNode listed = payees().stream().filter(p -> p.get("id").asLong() == id).findFirst().orElseThrow();
		assertThat(listed.get("createdAt").asString()).isEqualTo(NOW.toString());
		assertThat(listed.get("updatedAt").asString()).isEqualTo(NOW.plus(Duration.ofDays(1)).toString());
		JsonNode seen = payees().stream().filter(p -> p.get("id").isNull()).findFirst().orElseThrow();
		assertThat(seen.get("createdAt").isNull()).isTrue();
		assertThat(seen.get("updatedAt").isNull()).isTrue();
	}

	@Test
	void theRulesOfTheWeekAreTheOnesCreatedInTheLastSevenDaysWithoutTheUndated() {
		long gifts = category("Presentes");
		int before = recentRules();

		CLOCK.set(NOW.minus(Duration.ofDays(8)));
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Loja Antiga", "counterAccountId", gifts)).ok();
		CLOCK.set(NOW);
		assertThat(recentRules()).isEqualTo(before);

		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Loja Nova", "counterAccountId", gifts)).ok();
		assertThat(recentRules()).isEqualTo(before + 1);

		// a de antes das datas (sem criação) não conta, mesmo mudada agora
		long undated = createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Loja sem Data", "counterAccountId",
				gifts)).ok().get("rule").get("id").asLong();
		jdbc.sql("UPDATE rule SET created_at = NULL WHERE id = :id").param("id", undated).update();
		assertThat(recentRules()).isEqualTo(before + 1);

		// sete dias corridos: a criada agora conta até completar 7 dias, e sai depois
		CLOCK.set(NOW.plus(Duration.ofDays(7)).minus(Duration.ofMinutes(1)));
		int lastMinute = recentRules();
		CLOCK.set(NOW.plus(Duration.ofDays(7)).plus(Duration.ofMinutes(1)));
		assertThat(recentRules()).isLessThan(lastMinute);
	}

	private int recentRules() {
		return api().get("/api/rules").ok().get("counts").get("recent").asInt();
	}

	private JsonNode rule(long id) {
		return rules().stream().map(r -> r.get("rule")).filter(r -> r.get("id").asLong() == id).findFirst()
			.orElseThrow();
	}

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return CLOCK;
		}
	}
}
