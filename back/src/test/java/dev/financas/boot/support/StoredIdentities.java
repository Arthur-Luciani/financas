package dev.financas.boot.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A identidade gravada na resolução de cada transação (#574, etapa 1): o favorecido ({@code payee_id}) ou, sem
 * cadastro, a chave do nome informado ({@code counterparty_key}) é a que o classificador dá com o cadastro de agora
 * ({@link Classifier#identityOf}). Lê o livro e o cadastro inteiros: só para os fluxos.
 */
public final class StoredIdentities {

	private StoredIdentities() {
	}

	/** Toda transação com fato tem a resolução gravada, e a identidade dela é a do classificador. */
	public static void matchTheClassifier(JdbcClient jdbc, TransactionRepository transactions, PayeeRepository payees) {
		Classifier classifier = Classifier.of(new Payees(payees.findAll()), List.of(), List.of());
		Map<Long, String> stored = new HashMap<>();
		jdbc.sql("SELECT transaction_id, payee_id, counterparty_key FROM transaction_resolution")
			.query((rs, i) -> {
				long payee = rs.getLong("payee_id");
				String identity = rs.wasNull() ? key(rs.getString("counterparty_key")) : "payee:" + payee;
				return stored.put(rs.getLong("transaction_id"), identity == null ? "" : identity);
			})
			.list();
		Map<Long, String> expected = new HashMap<>();
		for (Transaction tx : transactions.findAll()) {
			if (!tx.facts().isEmpty()) {
				String identity = classifier.identityOf(tx);
				expected.put(tx.id(), identity == null ? "" : identity);
			}
		}
		assertThat(expected).isNotEmpty();
		assertThat(stored).containsAllEntriesOf(expected);
	}

	private static String key(String key) {
		return key == null ? null : "key:" + key;
	}
}
