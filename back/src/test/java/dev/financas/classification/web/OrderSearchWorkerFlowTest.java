package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

import dev.financas.classification.application.order.OrderSearchRepository;
import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.infra.order.FakeMailbox;

/** O trabalhador da busca de pedidos ligado (ADR-0042): a sincronização que traz um gasto novo o acorda; um lote sem fato novo não. */
@Import(OrderSearchWorkerFlowTest.FakeConfig.class)
@TestPropertySource(properties = "cofre.email.enabled=true")
class OrderSearchWorkerFlowTest extends ClassificationFlowTest {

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

	private static long id(tools.jackson.databind.JsonNode transaction) {
		return transaction.get("id").asLong();
	}

	@Autowired
	FakeMailbox mailbox;

	@Autowired
	OrderSearchRepository results;

	private static void await(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
		while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
			Thread.sleep(50);
		}
	}

	@Test
	void aNewExpenseWakesTheSearchAndAnEditDoesNot() throws InterruptedException {
		long checking = checking("Conta Worker Pedidos");
		long shopping = category("Compras Worker");
		// o primeiro Pix cria o favorecido com categoria; os seguintes chegam já classificados no mesmo lote
		long first = id(pix(checking, "-5.00", "2026-09-01", "Loja do Worker"));
		review(first, Map.of("scope", "PAYEE", "accountId", shopping)).ok();
		await(() -> results.searched().contains(first));

		long bought = id(pix(checking, "-42.90", "2026-09-30", "Loja do Worker"));
		await(() -> results.searched().contains(bought));

		assertThat(results.found()).anyMatch(stored -> stored.transactionId() == bought);
		await(() -> "Fone de ouvido com fio".equals(resolution(bought).get("name").asString()));
		assertThat(resolution(bought).get("name").asString()).isEqualTo("Fone de ouvido com fio");

		await(() -> mailbox.searches.get() > 0 && results.searched().contains(bought));
		int calls = mailbox.searches.get();
		api().patch(Map.of("title", "Só um nome"), "/api/transactions/{id}", bought).ok();
		Thread.sleep(500);

		assertThat(mailbox.searches.get()).isEqualTo(calls);
	}
}
