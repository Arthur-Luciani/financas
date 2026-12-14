package dev.financas.insights.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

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
		// lançadas à mão, todas já efetivadas: só as pendentes no banco não traz nenhuma (a demonstração tem as pendentes)
		assertThat(ids("&provisional=true")).isEmpty();
		assertThat(ids("&provisional=true&q=joao")).isEmpty();
		assertThat(ids("&provisional=false")).containsExactly(bola, bateria, zaffari, pendente, guardar);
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
		// sem período, só as pendentes no banco passa pelo filtro do Java: nenhuma aqui, e o total diz isso
		assertThat(api().get("/api/transactions/search?payeeId={id}&provisional=true", payee).ok().get("total").asInt())
			.isZero();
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
	void withoutPeriodThePayeeComesOnePageAtATimeWithTheTotalAndTheSpendingOfAll() {
		long santander = checking("Banco da Página");
		long mercado = category("Mercado da Página");
		List<Long> all = new ArrayList<>();
		String[] dates = { "2023-11-03", "2024-01-10", "2024-01-10", "2024-04-22", "2024-09-01" };
		for (int i = 0; i < dates.length; i++) {
			all.add(spend(santander, (10 + i) + ".00", dates[i], "MERCADO DA PAGINA", mercado));
		}
		long other = spend(santander, "99.00", "2024-09-02", "PADARIA DA PAGINA", mercado);
		long payee = api().post(Map.of("transactionId", all.getFirst()), "/api/payees").ok().get("payee").get("id")
			.asLong();

		JsonNode first = api().get("/api/transactions/search?payeeId={id}&limit=2", payee).ok();
		JsonNode second = api().get("/api/transactions/search?payeeId={id}&limit=2&offset=2", payee).ok();
		JsonNode third = api().get("/api/transactions/search?payeeId={id}&limit=2&offset=4", payee).ok();

		assertThat(Stream.of(first, second, third).flatMap(page -> idsOf(page).stream()).toList())
			.as("as páginas, na ordem da data e do id, são a lista inteira")
			.containsExactlyElementsOf(all)
			.doesNotContain(other);
		assertThat(idsOf(first)).hasSize(2);
		assertThat(idsOf(third)).hasSize(1);
		assertThat(List.of(first, second, third)).allSatisfy(page -> {
			assertThat(page.get("total").asInt()).isEqualTo(5);
			assertThat(page.get("spent").decimalValue()).as("o gasto de todas, não só da página")
				.isEqualByComparingTo("60.00");
		});
		assertThat(idsOf(api().get("/api/transactions/search?payeeId={id}", payee).ok()))
			.as("sem página pedida, a primeira (até 50)")
			.containsExactlyElementsOf(all);

		JsonNode byText = api().get("/api/transactions/search?payeeId={id}&q=12,00&limit=1", payee).ok();
		assertThat(idsOf(byText)).containsExactly(all.get(2));
		assertThat(byText.get("total").asInt()).isEqualTo(1);
		assertThat(byText.get("spent").decimalValue()).isEqualByComparingTo("12.00");
		JsonNode byNature = api().get("/api/transactions/search?payeeId={id}&nature=EXPENSE&limit=2&offset=2", payee)
			.ok();
		assertThat(idsOf(byNature)).as("a natureza fica no Java, em lotes, com a mesma página")
			.containsExactly(all.get(2), all.get(3));
		assertThat(byNature.get("total").asInt()).isEqualTo(5);
		assertThat(byNature.get("spent").decimalValue()).isEqualByComparingTo("60.00");
		JsonNode byCategory = api().get("/api/transactions/search?categoryId={id}&limit=4&offset=4", mercado).ok();
		assertThat(idsOf(byCategory)).containsExactly(all.get(4), other);
		assertThat(byCategory.get("total").asInt()).isEqualTo(6);
		assertThat(byCategory.get("spent").decimalValue()).isEqualByComparingTo("159.00");

		assertThat(api().get("/api/transactions/search?payeeId={id}&limit=0", payee).status()).isEqualTo(400);
		assertThat(api().get("/api/transactions/search?payeeId={id}&limit=201", payee).status()).isEqualTo(400);
		assertThat(api().get("/api/transactions/search?payeeId={id}&offset=-1", payee).status()).isEqualTo(400);
	}

	private static List<Long> idsOf(JsonNode page) {
		return list(page.get("transactions")).stream().map(row -> row.get("transaction").get("id").asLong()).toList();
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
