package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import tools.jackson.databind.JsonNode;

import dev.financas.classification.application.order.OrderSearchRepository;
import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.application.order.OrderSourceUnavailable;
import dev.financas.classification.application.order.SearchOrderUseCase;
import dev.financas.classification.domain.order.OrderSearch;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.classification.infra.order.FakeMailbox;
import dev.financas.classification.infra.order.FakeOllama;

/** A busca do pedido de uma transação (ADR-0042, ADR-0045) com a caixa falsa; os listeners ficam desligados, o caso de uso é chamado à mão. */
@Import(OrderSearchFlowTest.FakeConfig.class)
class OrderSearchFlowTest extends ClassificationFlowTest {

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
			return () -> java.util.Optional
				.of(new OrderSettings.Search(LocalDate.parse("2000-01-01"), ignored));
		}
	}

	/** Os remetentes ignorados da configuração falsa; o teste do "ignorar" a troca e devolve. */
	static volatile List<String> ignored = List.of("banco.example");

	private static long id(tools.jackson.databind.JsonNode transaction) {
		return transaction.get("id").asLong();
	}

	@Autowired
	SearchOrderUseCase search;

	@Autowired
	OrderSearchRepository results;

	@Autowired
	FakeMailbox mailbox;

	@Autowired
	FakeOllama ollama;

	private SearchOutcome outcome(long id) {
		return results.findByTransactionId(id).map(OrderSearch::outcome).orElse(null);
	}

	private boolean searched(long id) {
		return results.findByTransactionId(id).isPresent();
	}

	/** Um gasto já classificado como despesa (a classificação age antes da busca). */
	private long expense(long checking, long category, String amount, String date, String payee) {
		long id = id(pix(checking, amount, date, payee));
		review(id, Map.of("scope", "ONLY_THIS", "accountId", category)).ok();
		return id;
	}

	private static final String SENDER = "Loja <pedidos@loja.example>";

	@Test
	void theSearchFindsTheOrderByTheValueInTheTextRecordsItAndDoesNotSearchAgain() {
		long checking = checking("Conta Pedidos 1");
		long shopping = category("Compras 1");
		long id = expense(checking, shopping, "-42.90", "2026-09-30", "Mercadolivre Loja");
		long income = id(pix(checking, "42.90", "2026-09-30", "Pagador Um"));
		long pending = id(pix(checking, "-42.90", "2026-08-01", "Sem Classificar"));
		long none = expense(checking, shopping, "-17.00", "2026-09-30", "Padaria");
		mailbox.add(SENDER, "Você comprou", "2026-09-30", "<p1@loja.example>", "Você comprou: Fone de ouvido com fio\nTotal R$ 42,90");
		ollama.when("Fone de ouvido com fio", true, "Fone de ouvido com fio");

		assertThat(search.execute(id, false)).isEqualTo(SearchOrderUseCase.Result.FOUND);
		search.execute(none, false);
		search.execute(pending, false);
		assertThat(search.execute(income, false)).isEqualTo(SearchOrderUseCase.Result.SKIPPED);

		assertThat(searched(id)).isTrue();
		assertThat(searched(none)).isTrue();
		assertThat(searched(pending)).isTrue();
		assertThat(searched(income)).isFalse();
		var found = (SearchOutcome.Found) outcome(id);
		assertThat(found.read().order().items()).containsExactly("Fone de ouvido com fio");
		assertThat(found.read().messageId()).isEqualTo("<p1@loja.example>");
		assertThat(found.read().reader()).isEqualTo("fake-ollama");
		assertThat(outcome(none)).isInstanceOf(SearchOutcome.Nothing.class);

		int calls = mailbox.searches.get();
		assertThat(search.execute(id, false)).isEqualTo(SearchOrderUseCase.Result.SKIPPED);
		assertThat(mailbox.searches.get()).isEqualTo(calls);
	}

	@Test
	void searchingAgainReplacesTheStoredResult() {
		long checking = checking("Conta Pedidos Outra Vez");
		long shopping = category("Compras Outra Vez");
		long id = expense(checking, shopping, "-23.40", "2026-09-12", "Loja Outra Vez");
		assertThat(search.execute(id, false)).isEqualTo(SearchOrderUseCase.Result.NOTHING);
		mailbox.add(SENDER, "Você comprou", "2026-09-12", "<ov1@loja.example>", "Você comprou: Caderno Exemplo\nTotal R$ 23,40");
		ollama.when("Caderno Exemplo", true, "Caderno Exemplo");

		assertThat(search.execute(id, false)).isEqualTo(SearchOrderUseCase.Result.SKIPPED);
		assertThat(search.execute(id, true)).isEqualTo(SearchOrderUseCase.Result.FOUND);

		assertThat(outcome(id)).isInstanceOf(SearchOutcome.Found.class);
	}

	@Test
	void aPixNoticeThatTheModelRejectsGivesNoName() {
		long checking = checking("Conta Pedidos Pix");
		long shopping = category("Compras Pix");
		long id = expense(checking, shopping, "-58.20", "2026-09-21", "Pix Enviado");
		mailbox.add("Banco <avisos@pix.example>", "Pix enviado", "2026-09-21", "<pix1@pix.example>", "Você enviou um Pix de R$ 58,20 para Fulano");
		ollama.when("Você enviou um Pix", false);

		search.execute(id, false);

		assertThat(outcome(id)).isInstanceOf(SearchOutcome.Nothing.class);
		assertThat(ollama.calls.get()).isPositive();
	}

	@Test
	void anEmailThatDoesNotCiteTheValueNeverReachesTheModel() {
		long checking = checking("Conta Pedidos Sem Valor");
		long shopping = category("Compras Sem Valor");
		long id = expense(checking, shopping, "-31.00", "2026-08-10", "Loja Sem Valor");
		// o Gmail acha pelos dígitos, mas o texto não cita 31,00 com a grafia do valor
		mailbox.add(SENDER, "Pedido 3100", "2026-08-10", "<sv1@loja.example>", "Pedido 3100 confirmado: Camiseta");
		ollama.when("Camiseta", true, "Camiseta");
		int before = ollama.calls.get();

		search.execute(id, false);

		assertThat(ollama.calls.get()).isEqualTo(before);
		assertThat(outcome(id)).isInstanceOf(SearchOutcome.Nothing.class);
	}

	@Test
	void severalEmailsOfTheSameOrderWithTheSameNameStayWithTheOldest() {
		long checking = checking("Conta Pedidos Varios");
		long shopping = category("Compras Varios");
		long id = expense(checking, shopping, "-210.50", "2026-10-02", "Mercadolivre Varios");
		mailbox.add(SENDER, "Nota fiscal", "2026-10-02", "<v3@loja.example>", "NF-e: Mochila Exemplo\nTotal R$ 210,50");
		mailbox.add(SENDER, "Você comprou", "2026-09-30", "<v1@loja.example>", "Você comprou: Mochila Exemplo\nTotal R$ 210,50");
		mailbox.add(SENDER, "A caminho", "2026-10-01", "<v2@loja.example>", "A caminho: Mochila Exemplo\nTotal R$ 210,50");
		ollama.when("Mochila Exemplo", true, "Mochila Exemplo");

		search.execute(id, false);

		assertThat(((SearchOutcome.Found) outcome(id)).read().messageId()).isEqualTo("<v1@loja.example>");
	}

	@Test
	void emailsOfTheSameValueWithDifferentNamesAreAmbiguous() {
		long checking = checking("Conta Pedidos Nomes Diferentes");
		long shopping = category("Compras Nomes Diferentes");
		long id = expense(checking, shopping, "-88.80", "2026-10-03", "Loja Nomes Diferentes");
		mailbox.add(SENDER, "Pedido A", "2026-10-03", "<d1@loja.example>", "Pedido A: Cadeira\nTotal R$ 88,80");
		mailbox.add(SENDER, "Pedido B", "2026-10-03", "<d2@loja.example>", "Pedido B: Mesa\nTotal R$ 88,80");
		ollama.when("Pedido A", true, "Cadeira").when("Pedido B", true, "Mesa");

		assertThat(search.execute(id, false)).isEqualTo(SearchOrderUseCase.Result.AMBIGUOUS);

		assertThat(outcome(id)).isInstanceOf(SearchOutcome.Ambiguous.class);
	}

	@Test
	void twoExpensesOfTheSameValueAndDayFightForTheOrderAndBothAreAmbiguous() {
		long checking = checking("Conta Pedidos 2");
		long shopping = category("Compras 2");
		long first = expense(checking, shopping, "-99.90", "2026-10-12", "Loja A");
		long second = expense(checking, shopping, "-99.90", "2026-10-12", "Loja B");
		mailbox.add(SENDER, "Seu pedido", "2026-10-12", "<c1@loja.example>", "Cadeira de escritório\nTotal R$ 99,90");
		ollama.when("Cadeira de escritório", true, "Cadeira de escritório");

		search.execute(first, false);
		assertThat(outcome(first)).isInstanceOf(SearchOutcome.Found.class);
		search.execute(second, false);

		assertThat(outcome(first)).isInstanceOf(SearchOutcome.Ambiguous.class);
		assertThat(outcome(second)).isInstanceOf(SearchOutcome.Ambiguous.class);
	}

	@Test
	void aMailboxThatFailsRecordsNothingAndTheNextSearchWorks() {
		long checking = checking("Conta Pedidos 4");
		long shopping = category("Compras 4");
		long id = expense(checking, shopping, "-31.00", "2026-08-10", "Loja Falha");
		mailbox.failing = true;
		try {
			assertThatThrownBy(() -> search.execute(id, false)).isInstanceOf(OrderSourceUnavailable.class)
				.hasMessageContaining("não respondeu");
			assertThat(searched(id)).isFalse();
		}
		finally {
			mailbox.failing = false;
		}

		search.execute(id, false);

		assertThat(searched(id)).isTrue();
	}

	@Test
	void aTransferIsNotSearched() {
		long checking = checking("Conta Pedidos 5");
		long savings = savings("Reserva Pedidos 5");
		long id = id(pix(checking, "-42.90", "2026-09-30", "Para a Reserva"));
		review(id, Map.of("scope", "ONLY_THIS", "accountId", savings)).ok();

		assertThat(search.execute(id, false)).isEqualTo(SearchOrderUseCase.Result.SKIPPED);

		assertThat(searched(id)).isFalse();
	}

	@Test
	void aTransactionThatIsGoneIsSkipped() {
		assertThat(search.execute(987_654_321L, false)).isEqualTo(SearchOrderUseCase.Result.SKIPPED);
	}

	@Test
	void aSenderInTheIgnoreListNeverMakesAnOrder() {
		long checking = checking("Conta Pedidos 6");
		long shopping = category("Compras 6");
		long id = expense(checking, shopping, "-45.60", "2026-09-29", "Loja Ignorada");
		mailbox.add("Ignorada <pedidos@ignorada.example>", "Seu pedido", "2026-09-29", "<ig1@ignorada.example>", "Capa de celular\nTotal R$ 45,60");
		ollama.when("Capa de celular", true, "Capa de celular");
		int before = ollama.calls.get();
		ignored = List.of("ignorada.example", "banco.example");
		try {
			search.execute(id, false);
		}
		finally {
			ignored = List.of("banco.example");
		}

		assertThat(outcome(id)).isInstanceOf(SearchOutcome.Nothing.class);
		assertThat(ollama.calls.get()).isEqualTo(before);
	}

	@Test
	void anOllamaThatIsDownRecordsNothingAndTheNextSearchFinds() {
		long checking = checking("Conta Pedidos Ollama");
		long shopping = category("Compras Ollama");
		long id = expense(checking, shopping, "-64.30", "2026-10-05", "Loja Ollama");
		mailbox.add(SENDER, "Seu pedido", "2026-10-05", "<o1@loja.example>", "Livro Exemplo\nTotal R$ 64,30");
		ollama.when("Livro Exemplo", true, "Livro Exemplo");
		ollama.down = true;
		try {
			assertThatThrownBy(() -> search.execute(id, false)).isInstanceOf(OrderSourceUnavailable.class)
				.hasMessageContaining("Ollama");
			assertThat(searched(id)).isFalse();
		}
		finally {
			ollama.down = false;
		}

		search.execute(id, false);

		assertThat(outcome(id)).isInstanceOf(SearchOutcome.Found.class);
	}

	@Test
	void theCoverageEndpointIsGone() {
		// "coverage" agora cai no /api/orders/{transactionId} (ADR-0045), que recusa o que não é número
		assertThat(api().get("/api/orders/coverage").status()).isEqualTo(400);
	}
}
