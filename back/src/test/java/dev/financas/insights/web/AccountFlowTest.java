package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * A tela Conta pela API: o saldo calculado com a abertura pela âncora, a curva e o livro mês a mês, a
 * divergência, e o patrimônio somando duas contas.
 */
class AccountFlowTest extends InsightsFlowTest {

	@Test
	void netWorthSumsTwoAccountsAndEachAccountHasItsCurveBookAndDivergence() {
		long santander = checking("Santander");
		long poupanca = account("Poupança", "SAVINGS");
		long mercado = category("Mercado");
		long salario = incomeCategory("Salário");
		spend(santander, "100.00", "2026-08-05", "ZAFFARI", mercado);
		record(santander, "4100.00", "2026-09-05", "EMPRESA", salario);
		anchor(santander, "2026-09-30", "5000.00");
		record(poupanca, "2000.00", "2026-08-10", "EU MESMO", null);
		matchingAnchor(poupanca, "2026-09-30");
		anchor(poupanca, "2026-10-09", "2500.00");

		JsonNode netWorth = api().get("/api/net-worth").ok();

		assertThat(netWorth.get("date").asString()).isEqualTo("2026-10-10");
		assertThat(netWorth.get("total").decimalValue()).isEqualByComparingTo("7000.00");
		assertThat(netWorth.get("assets").decimalValue()).isEqualByComparingTo("7000.00");
		assertThat(netWorth.get("liabilities").decimalValue()).isEqualByComparingTo("0.00");
		assertThat(list(netWorth.get("accounts"))).extracting(account -> account.get("name").asString(),
				account -> money(account.get("balance")),
				account -> account.get("lastAnchor").get("matches").asBoolean())
			.containsExactly(tuple("Santander", "5000.00", true), tuple("Poupança", "2000.00", false));
		assertThat(api().get("/api/net-worth?date=2026-08-31").ok().get("total").decimalValue())
			.isEqualByComparingTo("2900.00");

		JsonNode activity = api().get("/api/accounts/{id}/activity", santander).ok();

		assertThat(activity.get("balance").decimalValue()).isEqualByComparingTo("5000.00");
		assertThat(list(activity.get("days"))).extracting(day -> day.get("date").asString(),
				day -> money(day.get("balance")))
			.containsExactly(tuple("2026-08-04", "1000.00"), tuple("2026-08-05", "900.00"),
					tuple("2026-08-31", "900.00"), tuple("2026-09-05", "5000.00"), tuple("2026-09-30", "5000.00"));
		assertThat(list(activity.get("months"))).extracting(month -> month.get("period").asString(),
				month -> money(month.get("opening")),
				month -> money(month.get("income")),
				month -> money(month.get("outflow")),
				month -> money(month.get("closing")), month -> month.get("coverage").asString())
			.containsExactly(tuple("2026-08", "1000.00", "0.00", "100.00", "900.00", "PARTIAL"),
					tuple("2026-09", "900.00", "4100.00", "0.00", "5000.00", "COVERED"));
		assertThat(list(activity.get("highlights"))).extracting(highlight -> money(highlight.get("amount")))
			.containsExactly("4100.00");
		assertThat(activity.get("coverage").get(0).get("from").asString()).isEqualTo("2026-08-05");

		JsonNode diverging = api().get("/api/accounts/{id}/activity", poupanca).ok();
		assertThat(diverging.get("lastAnchor").get("difference").decimalValue()).isEqualByComparingTo("500.00");
		assertThat(list(diverging.get("coverage"))).singleElement()
			.satisfies(range -> assertThat(range.get("to").asString()).isEqualTo("2026-09-30"));

		assertThat(api().get("/api/accounts/{id}/activity", mercado).status()).isEqualTo(400);
		assertThat(api().get("/api/accounts/{id}/activity", 999_999).status()).isEqualTo(404);
	}
}
