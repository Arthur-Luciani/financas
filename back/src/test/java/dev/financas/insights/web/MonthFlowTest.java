package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * O Mês sobre o Livro, pela API: o gasto pelas categorias de despesa (a mãe é a soma das partes), o
 * reembolso abatendo, o extraordinário fora do dia a dia, a receita nas entradas, a pendente em "Sem
 * categoria", e a transferência e o estorno juntados fora.
 */
class MonthFlowTest extends InsightsFlowTest {

	@Test
	void augustSpendingIncomeAndWhatStaysOut() {
		long santander = checking("Santander");
		long poupanca = account("Poupança", "SAVINGS");
		long mercado = category("Mercado");
		long lazer = category("Lazer");
		long futebol = subcategory(lazer, "Futebol");
		long salario = incomeCategory("Salário");

		spend(santander, "87.40", "2026-08-03", "ZAFFARI", mercado);
		record(santander, "40.00", "2026-08-20", "ZAFFARI", mercado);
		spend(santander, "55.00", "2026-08-10", "CLUBE", futebol);
		extraordinary(spend(santander, "9459.00", "2026-08-12", "LOJA DE MUSICA", lazer));
		record(santander, "4100.00", "2026-08-05", "EMPRESA", salario);
		long pendente = record(santander, "-30.00", "2026-08-15", "FULANO", null);
		// comprado em 31/08, lançado em 01/09: é de agosto (a data da operação)
		api().post(Map.of("accountId", santander, "amount", "-20.00", "date", "2026-08-31", "postedOn", "2026-09-01",
				"description", "PADARIA", "counterAccountId", mercado), "/api/transactions").ok();
		join(record(santander, "-500.00", "2026-08-08", "EU MESMO", null),
				record(poupanca, "500.00", "2026-08-08", "EU MESMO", null));
		join(record(santander, "-22.57", "2026-08-05", "LOJA X", null),
				record(santander, "22.57", "2026-08-07", "LOJA X", null));
		spend(santander, "10.00", "2026-09-02", "ZAFFARI", mercado);
		matchingAnchor(santander, "2026-10-09");

		JsonNode august = month("2026-08");

		assertThat(august.get("coverage").asString()).isEqualTo("PARTIAL");
		assertThat(august.get("spent").get("total").decimalValue()).isEqualByComparingTo("9611.40");
		assertThat(august.get("spent").get("dayToDay").decimalValue()).isEqualByComparingTo("152.40");
		assertThat(august.get("income").decimalValue()).isEqualByComparingTo("4100.00");
		assertThat(august.get("left").decimalValue()).isEqualByComparingTo("-5511.40");
		assertThat(august.get("pendingCount").asInt()).isEqualTo(1);

		assertThat(list(august.get("spending"))).extracting(group -> group.get("accountId").isNull() ? null
				: group.get("accountId").asLong())
			.containsExactly(lazer, mercado, null);
		JsonNode lazerGroup = group(august.get("spending"), lazer);
		assertThat(lazerGroup.get("totals").get("total").decimalValue()).isEqualByComparingTo("9514.00");
		assertThat(lazerGroup.get("totals").get("dayToDay").decimalValue()).isEqualByComparingTo("55.00");
		assertThat(list(lazerGroup.get("parts"))).extracting(part -> part.get("accountId").isNull() ? null
				: part.get("accountId").asLong())
			.containsExactly(null, futebol);
		assertThat(group(august.get("spending"), mercado).get("totals").get("total").decimalValue())
			.as("87,40 + 20,00 − 40,00 do reembolso")
			.isEqualByComparingTo("67.40");
		JsonNode uncategorized = group(august.get("spending"), null);
		assertThat(uncategorized.get("parts").get(0).get("lines").get(0).get("transactionId").asLong())
			.isEqualTo(pendente);
		assertThat(group(august.get("incomes"), salario).get("totals").get("total").decimalValue())
			.isEqualByComparingTo("4100.00");

		JsonNode september = month("2026-09");
		assertThat(september.get("coverage").asString()).isEqualTo("COVERED");
		assertThat(september.get("spent").get("total").decimalValue()).isEqualByComparingTo("10.00");
		assertThat(month("2026-07").get("coverage").asString()).isEqualTo("NONE");
	}

	@Test
	void aLineShowsTheNoteAndTheChannel() {
		long santander = checking("Banco Lilás");
		long mercado = category("Feira");
		long debit = api().post(Map.of("accountId", santander, "amount", "-80.00", "postedOn", "2026-05-04", "channel",
				"DEBIT", "description", "COMPRA CARTAO", "counterAccountId", mercado), "/api/transactions")
			.ok()
			.get("transaction")
			.get("id")
			.asLong();
		api().patch(Map.of("note", "churrasco"), "/api/transactions/{id}", debit).ok();
		long manual = api().post(Map.of("accountId", santander, "amount", "-12.00", "postedOn", "2026-05-06",
				"description", "FEIRINHA", "counterAccountId", mercado), "/api/transactions")
			.ok()
			.get("transaction")
			.get("id")
			.asLong();

		List<JsonNode> lines = list(group(month("2026-05").get("spending"), mercado).get("parts").get(0).get("lines"));

		JsonNode noted = lines.stream().filter(l -> l.get("transactionId").asLong() == debit).findFirst().orElseThrow();
		assertThat(noted.get("note").asString()).isEqualTo("churrasco");
		assertThat(noted.get("channel").asString()).isEqualTo("DEBIT");
		JsonNode plain = lines.stream().filter(l -> l.get("transactionId").asLong() == manual).findFirst().orElseThrow();
		assertThat(plain.get("note").isNull()).isTrue();
		assertThat(plain.get("channel").isNull()).isTrue();
	}

	@Test
	void anInvalidMonthIsABadRequest() {
		assertThat(api().get("/api/month/{period}", "2026-13").status()).isEqualTo(400);
	}
}
