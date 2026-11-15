package dev.financas.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** O plano de contas sob demanda (#558, etapa 8): por ids, por nível, por busca e a árvore em páginas. */
class AccountsOnDemandFlowTest extends LedgerFlowTest {

	@Test
	void onDemandReadsReturnWhatThePlanWouldShowAtThatPlace() {
		long santander = checking("Banco Demanda");
		long leisure = category("Lazer Demanda");
		long football = subcategory(leisure, "Futebol Demanda");
		long health = category("Saúde Demanda");
		long pharmacy = subcategory(health, "Farmácia Demanda");
		long archived = category("Velha Demanda");
		api().patch(Map.of("archived", true), "/api/accounts/{id}", archived).ok();

		// por ids: a pedida, arquivada inclusive, e a mãe dela
		List<JsonNode> byIds = list(api().get("/api/accounts?ids={a}&ids={b}", football, archived).ok());
		assertThat(byIds).extracting(a -> a.get("id").asLong()).containsExactlyInAnyOrder(football, leisure, archived);

		// as de topo de uma classe, com quantas filhas ativas têm
		List<JsonNode> tops = list(api().get("/api/accounts/options/tops?klass=EXPENSE").ok());
		assertThat(tops).extracting(o -> o.get("account").get("name").asString())
			.contains("Lazer Demanda", "Saúde Demanda")
			.doesNotContain("Velha Demanda", "Futebol Demanda");
		assertThat(tops).filteredOn(o -> o.get("account").get("id").asLong() == leisure)
			.singleElement()
			.satisfies(o -> assertThat(o.get("children").asInt()).isEqualTo(1));

		// as filhas ao expandir
		assertThat(list(api().get("/api/accounts/options/children?parent={a}&parent={b}", leisure, health).ok()))
			.extracting(a -> a.get("id").asLong())
			.containsExactly(football, pharmacy);

		// as suas contas: a corrente entra, a categoria não
		assertThat(list(api().get("/api/accounts/options/own").ok())).extracting(a -> a.get("id").asLong())
			.contains(santander)
			.doesNotContain(leisure);

		// a busca pelo caminho inteiro, sem acento nem caixa, e o "exato" que esconde o criar
		JsonNode found = api().get("/api/accounts/options/search?q={q}", "sau farm").ok();
		assertThat(list(found.get("hits"))).singleElement().satisfies(hit -> {
			assertThat(hit.get("account").get("id").asLong()).isEqualTo(pharmacy);
			assertThat(hit.get("parent").get("id").asLong()).isEqualTo(health);
		});
		assertThat(found.get("exact").asBoolean()).isFalse();
		assertThat(api().get("/api/accounts/options/search?q={q}", "lazer demanda futebol demanda").ok().get("exact")
			.asBoolean()).isTrue();
		assertThat(api().get("/api/accounts/options/search?q={q}", "velha").ok().get("hits")).isEmpty();
	}

	@Test
	void theCategoryTreeComesInPagesWithTheArchivedLast() {
		long a = category("Arvore A");
		long a1 = subcategory(a, "Arvore A1");
		long b = category("Arvore B");
		long gone = category("Arvore Velha");
		api().patch(Map.of("archived", true), "/api/accounts/{id}", gone).ok();

		JsonNode all = api().get("/api/accounts/tree?klass=EXPENSE&limit=200").ok();
		List<JsonNode> rows = list(all.get("rows"));
		List<Long> ids = rows.stream().map(r -> r.get("account").get("id").asLong()).toList();
		assertThat(ids.indexOf(a1)).isEqualTo(ids.indexOf(a) + 1);
		assertThat(ids.indexOf(gone)).isGreaterThan(ids.indexOf(b));
		assertThat(rows).filteredOn(r -> r.get("account").get("id").asLong() == a1)
			.singleElement()
			.satisfies(r -> {
				assertThat(r.get("rank").asInt()).isZero();
				assertThat(r.get("siblings").asInt()).isEqualTo(1);
			});
		assertThat(rows.get(rows.size() - 1).get("rank").asInt()).isEqualTo(-1);

		// duas linhas por página: as mesmas, em ordem, sem repetir
		int total = all.get("total").asInt();
		assertThat(total).isEqualTo(rows.size());
		List<Long> paged = new java.util.ArrayList<>();
		for (int offset = 0; offset < total; offset += 2) {
			paged.addAll(list(api().get("/api/accounts/tree?klass=EXPENSE&offset={o}&limit=2", offset).ok()
				.get("rows")).stream().map(r -> r.get("account").get("id").asLong()).toList());
		}
		assertThat(paged).isEqualTo(ids);
	}

	@Test
	void theListIsAlwaysAPageAndFilteredByTypeAndTracked() {
		long santander = checking("Banco Lista");
		category("Cat Lista");

		assertThat(list(api().get("/api/accounts?type=CHECKING&limit=200").ok())).extracting(a -> a.get("id").asLong())
			.contains(santander);
		assertThat(list(api().get("/api/accounts?tracked=true").ok())).extracting(a -> a.get("id").asLong())
			.contains(santander)
			.allSatisfy(id -> assertThat(id).isNotNull());
		assertThat(list(api().get("/api/accounts?klass=EXPENSE&limit=1").ok())).hasSize(1);
		assertThat(api().get("/api/accounts?limit=1000").status()).isEqualTo(400);
	}
}
