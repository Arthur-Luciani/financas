package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import tools.jackson.databind.JsonNode;

import dev.financas.classification.application.order.ApplyOrderNamesUseCase;
import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.application.order.SearchOrdersUseCase;
import dev.financas.classification.infra.order.FakeMailbox;

/** O nome que o pedido do email dá à transação (ADR-0042, etapa 2): num lote que se desfaz, sem trocar o nome da pessoa. */
@Import(OrderNamesFlowTest.FakeConfig.class)
class OrderNamesFlowTest extends ClassificationFlowTest {

	@TestConfiguration
	static class FakeConfig {

		@Bean
		@Primary
		FakeMailbox fakeMailbox() {
			return new FakeMailbox();
		}

		@Bean
		@Primary
		OrderSettings fakeSettings() {
			return () -> Optional.of(new OrderSettings.Search(LocalDate.parse("2000-01-01"), List.of("banco.example")));
		}
	}

	@Autowired
	SearchOrdersUseCase search;

	@Autowired
	ApplyOrderNamesUseCase names;

	private long expense(long checking, long category, String amount, String date, String payee) {
		long id = pix(checking, amount, date, payee).get("id").asLong();
		review(id, Map.of("scope", "ONLY_THIS", "accountId", category)).ok();
		return id;
	}

	private String name(long id) {
		return resolution(id).get("name").asString();
	}

	private JsonNode lastBatch() {
		return api().get("/api/history?limit=1").ok().get("batches").get(0);
	}

	@Test
	void theOrderGivesTheNameInOneBatchThatUndoesAndIsNotAppliedAgain() {
		long checking = checking("Conta Nomes 1");
		long shopping = category("Compras Nomes 1");
		long id = expense(checking, shopping, "-42.90", "2026-09-30", "Mercadolivre Loja");
		String before = name(id);
		long category = counterAccount(transaction(id));

		search.round();
		assertThat(names.execute()).isEqualTo(1);

		assertThat(name(id)).isEqualTo("Fone de ouvido com fio");
		assertThat(counterAccount(transaction(id))).isEqualTo(category);
		assertThat(transaction(id).path("note").isNull()).isTrue();
		JsonNode batch = lastBatch();
		assertThat(batch.get("cause").asString()).isEqualTo("ORDERS");

		assertThat(names.execute()).isZero();

		api().post(Map.of(), "/api/history/{id}/undo", batch.get("id").asLong()).ok();
		assertThat(name(id)).isEqualTo(before);
		assertThat(names.execute()).isZero();
		assertThat(name(id)).isEqualTo(before);
	}

	@Test
	void anExpenseStillToClassifyIsSearchedAndNamedAndStaysToClassify() {
		long checking = checking("Conta Nomes Pendente");
		long id = pix(checking, "-58.20", "2026-09-21", "Sympla Evento").get("id").asLong();
		assertThat(pending(transaction(id))).isTrue();

		search.round();
		assertThat(names.execute()).isEqualTo(1);

		assertThat(name(id)).isEqualTo("Festival Exemplo 2026 e mais 1");
		assertThat(pending(transaction(id))).isTrue();
		assertThat(queue("2026-09")).anyMatch(item -> item.get("transaction").get("id").asLong() == id);
	}

	@Test
	void theNameTheUserGaveIsNeverReplacedAndNothingChangesNothing() {
		long checking = checking("Conta Nomes 2");
		long shopping = category("Compras Nomes 2");
		long given = expense(checking, shopping, "-99.90", "2026-10-13", "Loja Parcelada");
		api().patch(Map.of("title", "Minha cadeira"), "/api/transactions/{id}", given).ok();
		long nothing = expense(checking, shopping, "-17.00", "2026-10-13", "Padaria");
		String nothingBefore = name(nothing);

		search.round();
		names.execute();

		assertThat(name(given)).isEqualTo("Minha cadeira");
		assertThat(name(nothing)).isEqualTo(nothingBefore);
		assertThat(names.execute()).isZero();
	}

	@Test
	void anAmbiguousOrderChangesNoName() {
		long checking = checking("Conta Nomes 3");
		long shopping = category("Compras Nomes 3");
		long first = expense(checking, shopping, "-99.90", "2026-10-12", "Loja A Nomes");
		long second = expense(checking, shopping, "-99.90", "2026-10-12", "Loja B Nomes");
		String firstBefore = name(first);
		String secondBefore = name(second);

		search.round();
		names.execute();

		assertThat(name(first)).isEqualTo(firstBefore);
		assertThat(name(second)).isEqualTo(secondBefore);
	}
}
