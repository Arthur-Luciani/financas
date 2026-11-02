package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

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
import dev.financas.classification.application.order.SearchOrdersUseCase;
import dev.financas.classification.infra.order.FakeMailbox;

/** A rodada da busca de pedidos (ADR-0042) com a caixa falsa; o trabalhador fica desligado, a rodada é chamada à mão. */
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
	SearchOrdersUseCase search;

	@Autowired
	OrderSearchRepository results;

	@Autowired
	FakeMailbox mailbox;

	/** Um gasto já classificado como despesa (a classificação age antes da busca). */
	private long expense(long checking, long category, String amount, String date, String payee) {
		long id = id(pix(checking, amount, date, payee));
		review(id, Map.of("scope", "ONLY_THIS", "accountId", category)).ok();
		return id;
	}

	private JsonNode coverage() {
		return api().get("/api/orders/coverage?from=2026-09-30&to=2026-09-30").ok();
	}

	@Test
	void theRoundFindsTheOrderByValueAndDateRecordsItAndDoesNotSearchAgain() {
		long checking = checking("Conta Pedidos 1");
		long shopping = category("Compras 1");
		long id = expense(checking, shopping, "-42.90", "2026-09-30", "Mercadolivre Loja");
		long income = id(pix(checking, "42.90", "2026-09-30", "Pagador Um"));
		long pending = id(pix(checking, "-42.90", "2026-08-01", "Sem Classificar"));
		long none = expense(checking, shopping, "-17.00", "2026-09-30", "Padaria");

		var round = search.round();

		assertThat(round.stoppedBy()).isNull();
		assertThat(results.searched()).contains(id, none, pending).doesNotContain(income);
		var found = results.found().stream().filter(s -> s.transactionId() == id).findFirst().orElseThrow();
		assertThat(found.read().order().store()).isEqualTo("Mercado Livre");
		assertThat(found.read().order().items()).containsExactly("Fone de ouvido com fio");
		assertThat(found.read().messageId()).isEqualTo("<ml-compra-0001@mercadolivre.example>");
		assertThat(found.read().translator()).isEqualTo("mercado-livre");
		assertThat(results.all()).anyMatch(
				row -> row.transactionId() == none && row.kind() == OrderSearchRepository.Kind.NOTHING);

		int calls = mailbox.searches.get();
		search.round();
		assertThat(mailbox.searches.get()).isEqualTo(calls);

		JsonNode coverage = coverage();
		assertThat(coverage.get("found").asInt()).isEqualTo(1);
		assertThat(coverage.get("byTranslator").get("mercado-livre").asInt()).isEqualTo(1);
		assertThat(coverage.get("nothing").asInt()).isEqualTo(1);
		assertThat(coverage.get("withoutEmail")).hasSize(1);
		assertThat(coverage.get("withoutEmail").get(0).get("id").asLong()).isEqualTo(none);
	}

	@Test
	void googlePlaySymplaAndIngressoExpensesAreFoundByTheirOwnTranslators() {
		long checking = checking("Conta Pedidos Lojas");
		long leisure = category("Lazer Lojas");
		long play = expense(checking, leisure, "-24.90", "2026-10-11", "Google Play");
		long event = expense(checking, leisure, "-58.20", "2026-09-21", "Sympla Evento");
		long cinema = expense(checking, leisure, "-36.00", "2026-08-12", "Ingresso Com");

		search.round();

		var found = results.found();
		assertThat(found).anyMatch(s -> s.transactionId() == play && s.read().translator().equals("google-play")
				&& s.read().order().store().equals("Google Play"));
		assertThat(found).anyMatch(s -> s.transactionId() == event && s.read().translator().equals("sympla")
				&& s.read().order().items().equals(List.of("Festival Exemplo 2026", "Inteira - Lote 2")));
		assertThat(found).anyMatch(s -> s.transactionId() == cinema && s.read().translator().equals("ingresso-com")
				&& s.read().order().items().equals(List.of("Filme Exemplo", "Cinema Exemplo Centro")));
	}

	@Test
	void anExpenseOfAShopWithoutTranslatorIsFoundByTheGenericFallbackAndANewsletterIsNot() {
		long checking = checking("Conta Pedidos Generico");
		long shopping = category("Compras Generico");
		long stationery = expense(checking, shopping, "-77.50", "2026-10-15", "Papelaria Exemplo");

		search.round();

		var found = results.found();
		assertThat(found).anyMatch(s -> s.transactionId() == stationery && s.read().translator().equals("generic")
				&& s.read().order().store().equals("Papelaria Exemplo")
				&& s.read().order().items().equals(List.of("Papelaria Exemplo")));
		var coverage = api().get("/api/orders/coverage?from=2026-10-15&to=2026-10-15").ok();
		assertThat(coverage.get("byTranslator").get("generic").asInt()).isEqualTo(1);
	}

	@Test
	void shopifyAndVtexExpensesAreFoundByTheirPlatformTranslators() {
		long checking = checking("Conta Pedidos Plataformas");
		long shopping = category("Compras Plataformas");
		long shirt = expense(checking, shopping, "-189.90", "2026-06-24", "Loja Exemplo Pix");
		long shoes = expense(checking, shopping, "-1099.90", "2026-01-15", "Loja Exemplo Tenis");

		search.round();

		var found = results.found();
		assertThat(found).anyMatch(s -> s.transactionId() == shirt && s.read().translator().equals("shopify")
				&& s.read().order().store().equals("Loja Exemplo")
				&& s.read().order().items().equals(List.of("Camiseta Exemplo")));
		assertThat(found).anyMatch(s -> s.transactionId() == shoes && s.read().translator().equals("vtex")
				&& s.read().order().items().equals(List.of("Tênis Exemplo 42")));
	}

	@Test
	void twoExpensesOfTheSameValueAndDayFightForTheOrderAndBothAreAmbiguous() {
		long checking = checking("Conta Pedidos 2");
		long shopping = category("Compras 2");
		long first = expense(checking, shopping, "-99.90", "2026-10-12", "Loja A");
		long second = expense(checking, shopping, "-99.90", "2026-10-12", "Loja B");

		search.round();

		assertThat(results.all().stream().filter(r -> r.transactionId() == first || r.transactionId() == second))
			.hasSize(2)
			.allMatch(row -> row.kind() == OrderSearchRepository.Kind.AMBIGUOUS);
	}

	@Test
	void theInstalmentOfACardPurchaseMatches() {
		long checking = checking("Conta Pedidos 3");
		long shopping = category("Compras 3");
		long id = expense(checking, shopping, "-99.90", "2026-10-13", "Loja Parcelada");

		search.round();

		var found = results.found().stream().filter(s -> s.transactionId() == id).findFirst().orElseThrow();
		assertThat(found.read().order().items()).containsExactly("Cadeira de escritório");
	}

	@Test
	void aMailboxThatFailsStopsTheRoundWithoutRecordingAndTheNextOneSearches() {
		long checking = checking("Conta Pedidos 4");
		long shopping = category("Compras 4");
		long id = expense(checking, shopping, "-31.00", "2026-08-10", "Loja Falha");
		mailbox.failing = true;
		try {
			var round = search.round();

			assertThat(round.stoppedBy()).contains("não respondeu");
			assertThat(results.searched()).doesNotContain(id);
		}
		finally {
			mailbox.failing = false;
		}

		search.round();

		assertThat(results.searched()).contains(id);
	}

	@Test
	void aTransferIsNotSearched() {
		long checking = checking("Conta Pedidos 5");
		long savings = savings("Reserva Pedidos 5");
		long id = id(pix(checking, "-42.90", "2026-09-30", "Para a Reserva"));
		review(id, Map.of("scope", "ONLY_THIS", "accountId", savings)).ok();

		search.round();

		assertThat(results.searched()).doesNotContain(id);
	}

	@Test
	void aSenderInTheIgnoreListNeverMakesAnOrder() {
		long checking = checking("Conta Pedidos 6");
		long shopping = category("Compras 6");
		long id = expense(checking, shopping, "-42.90", "2026-09-29", "Loja Ignorada");
		ignored = List.of("mercadolivre", "banco.example");
		try {
			search.round();
		}
		finally {
			ignored = List.of("banco.example");
		}

		assertThat(results.all()).anyMatch(
				row -> row.transactionId() == id && row.kind() == OrderSearchRepository.Kind.NOTHING);
		assertThat(results.found()).noneMatch(f -> f.transactionId() == id);
	}
}
