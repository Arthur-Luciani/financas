package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** A tela Transações pela API: o período pela data da operação, a busca e os filtros. */
class TransactionSearchFlowTest extends InsightsFlowTest {

	private static final String SEPTEMBER = "/api/transactions/search?from=2026-09-01&to=2026-09-30";

	private List<Long> ids(String query) {
		return list(api().get(SEPTEMBER + query).ok().get("transactions")).stream()
			.map(row -> row.get("transaction").get("id").asLong())
			.toList();
	}

	@Test
	void searchAndFiltersOverTheMonth() {
		long santander = checking("Santander");
		long poupanca = account("Poupança", "SAVINGS");
		long lazer = category("Lazer");
		long futebol = subcategory(lazer, "Futebol");
		long mercado = category("Mercado");
		long bola = spend(santander, "55.00", "2026-09-05", "CLUBE DO BAIRRO", futebol);
		long bateria = spend(santander, "2000.00", "2026-09-06", "LOJA DE MÚSICA", lazer);
		extraordinary(bateria);
		long zaffari = spend(santander, "87.40", "2026-09-07", "ZAFFARI", mercado);
		long pendente = record(santander, "-30.00", "2026-09-08", "JOÃO DA SILVA", null);
		long guardar = record(santander, "-500.00", "2026-09-09", "EU MESMO", null);
		join(guardar, record(poupanca, "500.00", "2026-09-09", "EU MESMO", null));
		spend(santander, "10.00", "2026-10-01", "ZAFFARI", mercado);

		JsonNode all = api().get(SEPTEMBER).ok();

		assertThat(ids("")).containsExactly(bola, bateria, zaffari, pendente, guardar);
		assertThat(all.get("spent").decimalValue()).isEqualByComparingTo("2172.40");
		JsonNode first = all.get("transactions").get(0);
		assertThat(first.get("name").asString()).isEqualTo("Clube do Bairro");
		assertThat(first.get("transaction").get("entries")).hasSize(2);

		assertThat(ids("&q=joao")).containsExactly(pendente);
		assertThat(ids("&q=musica")).containsExactly(bateria);
		assertThat(ids("&q=87,40")).containsExactly(zaffari);
		assertThat(ids("&categoryId=" + lazer)).containsExactly(bola, bateria);
		assertThat(api().get(SEPTEMBER + "&categoryId=" + lazer).ok().get("spent").decimalValue())
			.isEqualByComparingTo("2055.00");
		assertThat(ids("&categoryId=" + futebol)).containsExactly(bola);
		assertThat(ids("&nature=TRANSFER")).containsExactly(guardar);
		assertThat(ids("&pending=true")).containsExactly(pendente);
		assertThat(ids("&extraordinary=true")).containsExactly(bateria);
		assertThat(ids("&extraordinary=false&pending=false&nature=EXPENSE")).containsExactly(bola, zaffari);
	}

	@Test
	void aPayeeFilterBringsAllItsTransactionsOfAnyDateIncludingTheMergedNames() {
		long santander = checking("Banco do Favorecido");
		long mercado = category("Mercado do Favorecido");
		long full = spend(santander, "20.00", "2026-03-02", "MERCADO BOM PRECO", mercado);
		long cut = spend(santander, "30.00", "2026-09-03", "MERCADO BOM PREC", mercado);
		long other = spend(santander, "40.00", "2026-09-04", "PADARIA DO ZE", mercado);
		long payee = api().post(Map.of("transactionId", full), "/api/payees").ok().get("payee").get("id").asLong();
		long cutPayee = api().post(Map.of("transactionId", cut), "/api/payees").ok().get("payee").get("id").asLong();
		api().post(Map.of("otherId", cutPayee), "/api/payees/{id}/merge", payee).ok();

		List<Long> found = list(api().get("/api/transactions/search?payeeId={id}", payee).ok().get("transactions"))
			.stream()
			.map(row -> row.get("transaction").get("id").asLong())
			.toList();

		assertThat(found).containsExactlyInAnyOrder(full, cut).doesNotContain(other);
		assertThat(ids("&payeeId=" + payee)).containsExactly(cut);
		assertThat(api().get("/api/transactions/search").status()).as("sem período nem favorecido").isEqualTo(400);
	}

	@Test
	void aCounterAccountFilterWithoutPeriodBringsEverythingOfThatAccountOfAnyDate() {
		long santander = checking("Banco da Contrapartida");
		long mercado = category("Mercado da Contrapartida");
		long padaria = category("Padaria da Contrapartida");
		long antigo = spend(santander, "20.00", "2025-01-02", "MERCADO ANTIGO", mercado);
		long recente = spend(santander, "30.00", "2026-09-03", "MERCADO NOVO", mercado);
		long outra = spend(santander, "40.00", "2026-09-04", "PADARIA DO ZE", padaria);

		List<Long> found = list(api().get("/api/transactions/search?categoryId={id}", mercado).ok().get("transactions"))
			.stream()
			.map(row -> row.get("transaction").get("id").asLong())
			.toList();

		assertThat(found).containsExactlyInAnyOrder(antigo, recente).doesNotContain(outra);
	}

	@Test
	void anInvalidPeriodIsABadRequest() {
		assertThat(api().get("/api/transactions/search?from=2026-09-30&to=2026-09-01").status()).isEqualTo(400);
		assertThat(api().get("/api/transactions/search?from=2025-01-01&to=2026-09-01").status()).isEqualTo(400);
		assertThat(api().get("/api/transactions/search?from=2026-01-01&to=2027-02-05").status())
			.as("401 dias")
			.isEqualTo(400);
		assertThat(api().get("/api/transactions/search?from=2026-01-01&to=2027-02-04").status())
			.as("400 dias")
			.isEqualTo(200);
		assertThat(api().get("/api/transactions/search?from=2026-09-01&to=2026-09-30&nature=XYZ").status())
			.isEqualTo(400);
	}
}
