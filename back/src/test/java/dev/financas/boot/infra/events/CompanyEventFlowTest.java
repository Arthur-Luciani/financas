package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.FlowTest;
import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.application.company.CompanyRegistry;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.ChangeCause;
import dev.financas.classification.infra.company.PendingCompaniesRepository;

/**
 * A consulta de CNPJ por evento (ADR-0045, #421 etapa 2): o favorecido que ganha um CNPJ publica
 * {@code PayeeDocumentAdded}, e o CNPJ é consultado depois do commit. Registro falso; nunca a BrasilAPI de verdade.
 */
@Import(CompanyEventFlowTest.FakeConfig.class)
@TestPropertySource(properties = "cofre.cnpj.enabled=true")
class CompanyEventFlowTest extends FlowTest {

	static final class FakeRegistry implements CompanyRegistry {

		final List<String> asked = new CopyOnWriteArrayList<>();

		volatile boolean down;

		@Override
		public Lookup lookup(String cnpj) {
			asked.add(cnpj);
			if (down) {
				return new Lookup.Unavailable("503");
			}
			return new Lookup.Found(new Company(cnpj, "FANTASIA " + cnpj, "RAZAO " + cnpj, "5611203", "Lanchonetes"));
		}
	}

	@TestConfiguration
	static class FakeConfig {

		@Bean
		@Primary
		FakeRegistry fakeRegistry() {
			return new FakeRegistry();
		}
	}

	@Autowired
	FakeRegistry registry;

	@Autowired
	CompanyEntryRepository entries;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	EditPayeesUseCase editPayees;

	@Autowired
	ChangeRecorder recorder;

	@Autowired
	PayeeRepository payees;

	@Autowired
	EventRetry retry;

	@Autowired
	PendingCompaniesRepository pending;

	private static long checking;

	private long account() {
		if (checking == 0) {
			checking = api().post(Map.of("name", "Conta Evento", "type", "CHECKING"), "/api/accounts").ok().get("account")
				.get("id").asLong();
		}
		return checking;
	}

	private JsonNode pix(String name, String cnpj) {
		Map<String, Object> counterparty = new HashMap<>(Map.of("name", name, "personType", "COMPANY"));
		if (cnpj != null) {
			counterparty.put("document", cnpj);
		}
		Map<String, Object> body = new HashMap<>();
		body.put("accountId", account());
		body.put("amount", "-10.00");
		body.put("postedOn", "2026-08-01");
		body.put("channel", "PIX");
		body.put("description", "PIX ENVIADO");
		body.put("counterparty", counterparty);
		return api().post(body, "/api/transactions").ok().get("transaction");
	}

	private JsonNode payeeFor(JsonNode transaction) {
		return api().post(Map.of("transactionId", transaction.get("id").asLong()), "/api/payees").ok();
	}

	private int events(String cnpj) {
		return jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE serialized_event LIKE :like AND event_type LIKE '%PayeeDocumentAdded'")
			.param("like", "%" + cnpj + "%")
			.query(Integer.class)
			.single();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) {
			Thread.sleep(50);
		}
		assertThat(condition.getAsBoolean()).as("condição não chegou a valer").isTrue();
	}

	@Test
	void aPayeeCreatedWithACnpjPublishesOneEventAndIsConsulted() throws InterruptedException {
		String cnpj = "11222333000181";

		payeeFor(pix("Empresa Evento", cnpj));

		await(() -> entries.consulted().contains(cnpj));
		assertThat(registry.asked).containsOnlyOnce(cnpj);
		assertThat(events(cnpj)).isEqualTo(1);
	}

	@Test
	void theAnswerThatArrivesRedoesTheStoredResolutionOfTheTransactions() throws InterruptedException {
		String cnpj = "55444333000177";
		JsonNode transaction = pix("Loja Resolução", cnpj);

		payeeFor(transaction);

		long id = transaction.get("id").asLong();
		// a resolução é refeita depois de guardar a resposta: espera a coluna mudar
		await(() -> "COMPANY".equals(jdbc.sql("SELECT payee_name_source FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", id)
			.query(String.class)
			.optional()
			.orElse(null)));
		assertThat(jdbc.sql("SELECT payee_name FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", id)
			.query(String.class)
			.single()).startsWith("Fantasia");
	}

	@Test
	void addingACnpjToAnExistingPayeeConsultsItWithASingleEvent() throws InterruptedException {
		String cnpj = "77888999000155";
		long id = payeeFor(pix("Empresa Sem Documento", null)).get("payee").get("id").asLong();

		tx.executeWithoutResult(status -> recorder.recorded(ChangeCause.PAYEES, () -> {
			recorder.describe("Documento do favorecido");
			return editPayees.save(payees.findExisting(id).withIdentifier(PayeeIdentifier.document(cnpj)));
		}));

		await(() -> entries.consulted().contains(cnpj));
		assertThat(events(cnpj)).isEqualTo(1);
		assertThat(registry.asked).containsOnlyOnce(cnpj);
	}

	@Test
	void mergingInAPayeeWithAConsultedCnpjDoesNotConsultAgain() throws InterruptedException {
		String cnpj = "22333444000155";
		long withCnpj = payeeFor(pix("Matriz Juntar", cnpj)).get("payee").get("id").asLong();
		await(() -> entries.consulted().contains(cnpj));
		long nameOnly = payeeFor(pix("Filial Juntar", null)).get("payee").get("id").asLong();

		api().post(Map.of("otherId", withCnpj), "/api/payees/{id}/merge", nameOnly).ok();

		await(() -> events(cnpj) == 2);
		await(() -> jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE completion_date IS NULL").query(Integer.class)
			.single() == 0);
		assertThat(registry.asked).containsOnlyOnce(cnpj);
	}

	@Test
	void aRegistryThatIsDownKeepsThePublicationWaitingAndTheRetryRecordsTheCompany() throws InterruptedException {
		String cnpj = "33444555000122";
		registry.down = true;

		payeeFor(pix("Empresa Instável", cnpj));

		await(() -> events(cnpj) == 1 && jdbc.sql("SELECT source_failures FROM event_publication WHERE serialized_event LIKE :l AND event_type LIKE '%PayeeDocumentAdded'")
			.param("l", "%" + cnpj + "%").query(Integer.class).single() == 1);
		assertThat(entries.consulted()).doesNotContain(cnpj);
		assertThat(jdbc.sql("SELECT item_failures FROM event_publication WHERE serialized_event LIKE :l AND event_type LIKE '%PayeeDocumentAdded'")
			.param("l", "%" + cnpj + "%").query(Integer.class).single()).isZero();

		registry.down = false;
		jdbc.sql("UPDATE event_publication SET next_retry_at = :past WHERE serialized_event LIKE :l AND event_type LIKE '%PayeeDocumentAdded'")
			.param("past", Instant.now().minusSeconds(5).toString())
			.param("l", "%" + cnpj + "%")
			.update();
		retry.fire();

		await(() -> entries.consulted().contains(cnpj));
	}

	@Test
	void aRolledBackChangeSetPublishesNothingAndUndoingThePayeeConsultsNothing() throws InterruptedException {
		String rolled = "44555666000199";
		JsonNode transaction = pix("Empresa Desfeita", rolled);
		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			editPayees.createFor(transaction.get("id").asLong());
			throw new IllegalStateException("desfaz a alteração");
		})).isInstanceOf(IllegalStateException.class);
		Thread.sleep(300);
		// o evento do favorecido não saiu; o da contraparte já tinha saído com a transação, que é outro commit
		assertThat(events(rolled)).isZero();

		String undone = "55666777000133";
		registry.down = true;
		long changeSet = payeeFor(pix("Empresa Desfazer", undone)).get("changeSetId").asLong();
		await(() -> registry.asked.contains(undone));
		registry.down = false;
		api().post(null, "/api/history/{id}/undo", changeSet).ok();
		Thread.sleep(300);

		// desfazer o favorecido não publica nada novo; a consulta da contraparte (outro evento, da chegada) segue a vida dela
		assertThat(events(undone)).isEqualTo(1);
	}

	@Test
	void theOneTimeTaskPublishesThePendingCnpjAndDoesNotRunAgain() throws InterruptedException {
		String cnpj = "66777888000144";
		long payee = jdbc.sql("INSERT INTO payee (nickname) VALUES ('Antiga')").update();
		long id = jdbc.sql("SELECT MAX(id) FROM payee").query(Long.class).single();
		jdbc.sql("INSERT INTO payee_identifier (kind, value, payee_id) VALUES ('DOCUMENT', :v, :id)")
			.param("v", cnpj).param("id", id).update();
		jdbc.sql("DELETE FROM one_time_task WHERE name = 'cnpj-pendentes'").update();
		assertThat(payee).isEqualTo(1);

		assertThat(pending.publishOnce()).isGreaterThanOrEqualTo(1);

		await(() -> entries.consulted().contains(cnpj));
		assertThat(pending.publishOnce()).isZero();
		assertThat(events(cnpj)).isEqualTo(1);
	}

	private int reportedEvents(String cnpj) {
		return jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE serialized_event LIKE :like AND event_type LIKE '%CounterpartyDocumentReported'")
			.param("like", "%" + cnpj + "%")
			.query(Integer.class)
			.single();
	}

	@Test
	void aTransactionArrivingWithACnpjAndNoPayeeIsConsultedAndTheResolutionShowsTheCompany() throws InterruptedException {
		String cnpj = "88999000000144";

		JsonNode transaction = pix("LOJA SEM CADASTRO", cnpj);

		await(() -> entries.consulted().contains(cnpj));
		assertThat(registry.asked).containsOnlyOnce(cnpj);
		assertThat(reportedEvents(cnpj)).isEqualTo(1);
		long id = transaction.get("id").asLong();
		await(() -> "COMPANY".equals(jdbc.sql("SELECT payee_name_source FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", id)
			.query(String.class)
			.optional()
			.orElse(null)));
		assertThat(jdbc.sql("SELECT payee_name FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", id)
			.query(String.class)
			.single()).startsWith("Fantasia");
	}

	@Test
	void aSecondTransactionWithTheSameCnpjIsNotConsultedAgain() throws InterruptedException {
		String cnpj = "99000111000133";
		pix("Loja Repetida", cnpj);
		await(() -> entries.consulted().contains(cnpj));

		pix("Loja Repetida", cnpj);
		await(() -> reportedEvents(cnpj) == 2);
		await(() -> jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE completion_date IS NULL").query(Integer.class)
			.single() == 0);

		assertThat(registry.asked).containsOnlyOnce(cnpj);
	}

	@Test
	void theCounterpartyTaskPublishesTheCnpjsAlreadyInTheLedgerOnceAndOnlyTheUnconsulted() throws InterruptedException {
		String cnpj = "10111213000144";
		String consulted = "20212223000155";
		pix("Antiga Contraparte", cnpj);
		pix("Antiga Consultada", consulted);
		await(() -> entries.consulted().contains(cnpj) && entries.consulted().contains(consulted));
		jdbc.sql("DELETE FROM company WHERE cnpj = :c").param("c", cnpj).update();
		jdbc.sql("DELETE FROM one_time_task WHERE name = 'cnpj-contrapartes'").update();
		int asked = registry.asked.size();

		assertThat(pending.publishCounterpartiesOnce()).isGreaterThanOrEqualTo(1);

		await(() -> entries.consulted().contains(cnpj));
		assertThat(registry.asked.subList(asked, registry.asked.size())).containsOnlyOnce(cnpj).doesNotContain(consulted);
		assertThat(pending.publishCounterpartiesOnce()).isZero();
	}

	@Test
	void theActivityTaskConsultsAgainOnceTheAnswersStoredWithoutTheActivity() throws InterruptedException {
		String cnpj = "30313233000166";
		entries.save(dev.financas.classification.domain.company.CompanyEntry.found(
				new Company(cnpj, "Antiga Sem Ramo", "ANTIGA LTDA", "5611203"), Instant.parse("2026-01-01T00:00:00Z")));
		assertThat(entries.lacksActivity(cnpj)).isTrue();
		jdbc.sql("DELETE FROM one_time_task WHERE name = 'cnpj-ramo'").update();

		assertThat(pending.publishActivityOnce()).isGreaterThanOrEqualTo(1);

		await(() -> !entries.lacksActivity(cnpj));
		assertThat(jdbc.sql("SELECT cnae_description FROM company WHERE cnpj = :c").param("c", cnpj).query(String.class).single())
			.isEqualTo("Lanchonetes");
		assertThat(registry.asked).containsOnlyOnce(cnpj);
		assertThat(pending.publishActivityOnce()).isZero();
	}

	@Test
	void aNewTransactionWithAStoredCnpjWithoutTheActivityDoesNotConsultAgain() throws InterruptedException {
		String cnpj = "40414243000177";
		entries.save(dev.financas.classification.domain.company.CompanyEntry.found(
				new Company(cnpj, "Sem Ramo", "SEM RAMO LTDA", "5611203"), Instant.parse("2026-01-01T00:00:00Z")));

		pix("Loja Sem Ramo", cnpj);
		await(() -> reportedEvents(cnpj) == 1);
		await(() -> jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE completion_date IS NULL").query(Integer.class)
			.single() == 0);

		assertThat(registry.asked).doesNotContain(cnpj);
		assertThat(entries.lacksActivity(cnpj)).isTrue();
	}
}
