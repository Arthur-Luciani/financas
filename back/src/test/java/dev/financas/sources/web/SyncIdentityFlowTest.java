package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.databind.node.ObjectNode;

import dev.financas.boot.support.StoredIdentities;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * A identidade da contraparte na resolução gravada depois de sincronizar (#574, etapa 1; ADR-0055): a transação que
 * chega e a que a fonte revisa com outro nome gravam a chave do nome informado, a mesma do classificador.
 */
class SyncIdentityFlowTest extends SourcesFlowTest {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TransactionRepository transactions;

	@Autowired
	PayeeRepository payees;

	private String storedKey(long transactionId) {
		return jdbc.sql("SELECT counterparty_key FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", transactionId)
			.query(String.class)
			.optional()
			.orElse(null);
	}

	@Test
	void theArrivingAndTheRevisedTransactionsStoreTheKeyOfTheReportedName() {
		long connectionId = connect();
		sync(connectionId);
		long accountId = checkingAccount(connectionId);
		long transporte = transactionOf(accountId, 6).get("id").asLong();

		StoredIdentities.matchTheClassifier(jdbc, transactions, payees);
		assertThat(storedKey(transporte)).isEqualTo("TRANSPORTE EXEMPLO TECNOLOGIA LTDA");

		ObjectNode renamed = PluggyFixtures.transaction(6);
		((ObjectNode) renamed.get("paymentData").get("receiver")).put("name", "Transporte Exemplo Tecnologia S.A.");
		List<ObjectNode> now = new ArrayList<>(fixturesWithout(6));
		now.add(renamed);
		PLUGGY.transactions(now);
		PLUGGY.updatedAt(Instant.parse("2026-10-10T14:00:00Z"));
		sync(connectionId);

		StoredIdentities.matchTheClassifier(jdbc, transactions, payees);
		assertThat(storedKey(transporte)).isEqualTo("TRANSPORTE EXEMPLO TECNOLOGIA S A");
	}
}
