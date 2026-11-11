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

import dev.financas.classification.application.order.ApplyOrderNameUseCase;
import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.application.order.SearchOrderUseCase;
import dev.financas.classification.infra.order.FakeMailbox;
import dev.financas.classification.infra.order.FakeOllama;

/** O nome que o pedido do email dá à transação (ADR-0042, etapa 2): numa alteração que se desfaz, sem trocar o nome da pessoa. */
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
		FakeOllama fakeOllama() {
			return new FakeOllama();
		}

		@Bean
		@Primary
		OrderSettings fakeSettings() {
			return () -> Optional.of(new OrderSettings.Search(LocalDate.parse("2000-01-01"), List.of("banco.example")));
		}
	}

	@Autowired
	SearchOrderUseCase search;

	@Autowired
	FakeMailbox mailbox;

	@Autowired
	FakeOllama ollama;

	private void order(String date, String messageId, String text, String... items) {
		mailbox.add("Loja <pedidos@loja.example>", "Seu pedido", date, messageId, text);
		ollama.when(text.lines().findFirst().orElseThrow(), true, items);
	}

	@Autowired
	ApplyOrderNameUseCase names;

	private long expense(long checking, long category, String amount, String date, String payee) {
		long id = pix(checking, amount, date, payee).get("id").asLong();
		review(id, Map.of("scope", "ONLY_THIS", "accountId", category)).ok();
		return id;
	}

	private String name(long id) {
		return resolution(id).get("name").asString();
	}

	private JsonNode lastChangeSet() {
		return api().get("/api/history?limit=1").ok().get("changeSets").get(0);
	}

	@Test
	void theOrderGivesTheNameInOneChangeSetThatUndoesAndIsNotAppliedAgain() {
		long checking = checking("Conta Nomes 1");
		long shopping = category("Compras Nomes 1");
		long id = expense(checking, shopping, "-42.90", "2026-09-30", "Mercadolivre Loja");
		order("2026-09-30", "<n1@loja.example>", "Você comprou: Fone de ouvido com fio\nTotal R$ 42,90",
				"Fone de ouvido com fio");
		String before = name(id);
		long category = counterAccount(transaction(id));

		search.execute(id, false);
		assertThat(names.execute(id)).isTrue();

		assertThat(name(id)).isEqualTo("Fone de ouvido com fio");
		assertThat(counterAccount(transaction(id))).isEqualTo(category);
		assertThat(transaction(id).path("note").isNull()).isTrue();
		JsonNode changeSet = lastChangeSet();
		assertThat(changeSet.get("cause").asString()).isEqualTo("ORDERS");

		assertThat(names.execute(id)).isFalse();

		api().post(Map.of(), "/api/history/{id}/undo", changeSet.get("id").asLong()).ok();
		assertThat(name(id)).isEqualTo(before);
		assertThat(names.execute(id)).isFalse();
		assertThat(name(id)).isEqualTo(before);
	}

	@Test
	void anExpenseStillToClassifyIsSearchedAndNamedAndStaysToClassify() {
		long checking = checking("Conta Nomes Pendente");
		long id = pix(checking, "-58.20", "2026-09-21", "Sympla Evento").get("id").asLong();
		order("2026-09-21", "<n2@loja.example>", "Ingressos: Festival Exemplo 2026\nTotal R$ 58,20",
				"Festival Exemplo 2026", "Inteira - Alteração 2");
		assertThat(pending(transaction(id))).isTrue();

		search.execute(id, false);
		assertThat(names.execute(id)).isTrue();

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
		order("2026-10-13", "<n3@loja.example>", "Seu pedido: Cadeira de escritório\nTotal R$ 99,90",
				"Cadeira de escritório");
		long nothing = expense(checking, shopping, "-17.00", "2026-10-13", "Padaria");
		String nothingBefore = name(nothing);

		search.execute(given, false);
		search.execute(nothing, false);
		assertThat(names.execute(given)).isFalse();
		assertThat(names.execute(nothing)).isFalse();

		assertThat(name(given)).isEqualTo("Minha cadeira");
		assertThat(name(nothing)).isEqualTo(nothingBefore);
	}

	@Test
	void anAmbiguousOrderChangesNoName() {
		long checking = checking("Conta Nomes 3");
		long shopping = category("Compras Nomes 3");
		long first = expense(checking, shopping, "-99.90", "2026-10-12", "Loja A Nomes");
		long second = expense(checking, shopping, "-99.90", "2026-10-12", "Loja B Nomes");
		order("2026-10-12", "<n4@loja.example>", "Pedido de mesa: Mesa Exemplo\nTotal R$ 99,90", "Mesa Exemplo");
		String firstBefore = name(first);
		String secondBefore = name(second);

		search.execute(first, false);
		search.execute(second, false);
		names.execute(first);
		names.execute(second);

		assertThat(name(first)).isEqualTo(firstBefore);
		assertThat(name(second)).isEqualTo(secondBefore);
	}
}
