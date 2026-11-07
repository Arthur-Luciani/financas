package dev.financas.ledger.domain.transaction;

import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.DIA;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;

/** {@code CounterpartyDocumentReported} (ADR-0045, #408 etapa 2): o fato novo com CNPJ completo na contraparte. */
class TransactionDocumentEventsTest {

	private final Account corrente = umaCorrente();

	private static Entry fact(Account account, String amount, EntryStatus status, String name, String document) {
		ReportedCounterparty counterparty = name == null ? null
				: new ReportedCounterparty(name, document, PersonType.COMPANY, null);
		return Entry.fact(account, valor(amount), DIA, status, Channel.PIX, "PIX", counterparty).withId(1L);
	}

	private static List<CounterpartyDocumentReported> reported(Transaction tx) {
		return tx.events()
			.stream()
			.filter(CounterpartyDocumentReported.class::isInstance)
			.map(CounterpartyDocumentReported.class::cast)
			.toList();
	}

	private Transaction pending(Entry fact) {
		return Transaction.pending(DIA, fact, A_CLASSIFICAR);
	}

	@Test
	void aNewFactWithACompleteCnpjRaisesOnceWithTheDigits() {
		Transaction tx = pending(fact(corrente, "-10.00", EntryStatus.POSTED, "Loja", "11.222.333/0001-81"));

		assertThat(reported(tx)).containsExactly(new CounterpartyDocumentReported(null, "11222333000181"));
	}

	@Test
	void anIncomingFactWithACnpjRaisesToo() {
		assertThat(reported(pending(fact(corrente, "10.00", EntryStatus.POSTED, "Cliente", "11222333000181")))).hasSize(1);
	}

	@Test
	void cpfMaskedAndMissingDocumentsRaiseNothing() {
		assertThat(reported(pending(fact(corrente, "-10.00", EntryStatus.POSTED, "Pessoa", "12345678909")))).isEmpty();
		assertThat(reported(pending(fact(corrente, "-10.00", EntryStatus.POSTED, "Mascarado", "***222333****")))).isEmpty();
		assertThat(reported(pending(fact(corrente, "-10.00", EntryStatus.POSTED, "Sem", null)))).isEmpty();
		assertThat(reported(pending(fact(corrente, "-10.00", EntryStatus.POSTED, null, null)))).isEmpty();
	}

	@Test
	void theSameFactRewrittenDoesNotRaiseAgain() {
		Entry fact = fact(corrente, "-10.00", EntryStatus.PENDING, "Loja", "11222333000181");
		Transaction loaded = new Transaction(7L, DIA, pending(fact).entries(), null, null, false, null);

		Transaction same = loaded.reviseFact(fact.id(), fact, A_CLASSIFICAR);
		Transaction confirmed = loaded.reviseFact(fact.id(),
				fact(corrente, "-10.00", EntryStatus.POSTED, "Loja", "11222333000181"), A_CLASSIFICAR);

		assertThat(reported(same)).isEmpty();
		assertThat(reported(confirmed)).isEmpty();
	}

	@Test
	void aRevisedFactThatGainsACnpjRaises() {
		Entry fact = fact(corrente, "-10.00", EntryStatus.PENDING, "Loja", null);
		Transaction loaded = new Transaction(7L, DIA, pending(fact).entries(), null, null, false, null);

		Transaction revised = loaded.reviseFact(fact.id(),
				fact(corrente, "-10.00", EntryStatus.POSTED, "Loja", "11222333000181"), A_CLASSIFICAR);

		assertThat(reported(revised)).hasSize(1);
	}

	@Test
	void aRemovedFactAndARepeatedCnpjInTheSameTransactionRaiseNothingExtra() {
		Transaction removed = pending(fact(corrente, "-10.00", EntryStatus.REMOVED, "Loja", "11222333000181"));
		Transaction twice = pending(fact(corrente, "-10.00", EntryStatus.POSTED, "Loja", "11222333000181"))
			.join(pending(fact(corrente, "10.00", EntryStatus.POSTED, "Loja", "11.222.333/0001-81").withId(2L)),
					ClassificationSource.MANUAL);

		assertThat(reported(removed)).isEmpty();
		assertThat(reported(twice)).hasSize(1);
	}
}
