package dev.financas.ledger.domain.transaction;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.DIA;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;

class TransactionTest {

	private final Account corrente = umaCorrente();

	private final Account mercado = umaCategoria("Mercado");

	@Test
	void newTransactionHasTheFactAgainstSuspense() {
		Transaction tx = umaPendente(corrente, "-87.40");

		assertThat(tx.isPending()).isTrue();
		assertThat(tx.source()).isNull();
		assertThat(tx.entries()).hasSize(2);
		Entry counter = tx.counters().getFirst();
		assertThat(counter.account().isSystem(SystemAccount.SUSPENSE)).isTrue();
		assertThat(counter.amount()).isEqualTo(valor("87.40"));
		assertThat(counter.role()).isEqualTo(EntryRole.COUNTER);
		assertThat(counter.postedOn()).isEqualTo(tx.date());
		assertThat(tx.facts()).extracting(Entry::amount).containsExactly(valor("-87.40"));
	}

	@Test
	void entriesMustSumToZero() {
		Entry fact = umFato(corrente, "-87.40", DIA);
		Entry counter = Entry.counter(mercado.ref(), valor("87.00"), DIA, EntryStatus.POSTED);

		assertThatThrownBy(() -> new Transaction(1L, DIA, List.of(fact, counter), null, null, false,
				ClassificationSource.MANUAL))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A transação não fecha: os lançamentos somam -0.40");
	}

	@Test
	void transactionHasAtLeastTwoEntries() {
		Entry fact = umFato(corrente, "-87.40", DIA);
		assertThatThrownBy(() -> new Transaction(1L, DIA, List.of(fact), null, null, false, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void transactionHasAtLeastOneFact() {
		Entry a = Entry.counter(mercado.ref(), valor("10.00"), DIA, EntryStatus.POSTED);
		Entry b = Entry.counter(A_CLASSIFICAR.ref(), valor("-10.00"), DIA, EntryStatus.POSTED);
		assertThatThrownBy(() -> new Transaction(1L, DIA, List.of(a, b), null, null, false, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void factOnlyInATrackedAccount() {
		assertThatThrownBy(() -> Entry.fact(mercado, valor("-10.00"), DIA, EntryStatus.POSTED, Channel.PIX, "X", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(
				() -> Entry.fact(A_CLASSIFICAR, valor("-10.00"), DIA, EntryStatus.POSTED, Channel.PIX, "X", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void entryAmountIsNeverZero() {
		assertThatThrownBy(() -> umFato(corrente, "0.00", DIA)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void amountHasTwoDecimalPlaces() {
		assertThat(umFato(corrente, "-10", DIA).amount()).isEqualTo(valor("-10.00"));
		assertThatThrownBy(() -> umFato(corrente, "-10.001", DIA)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void closedAccountRefusesAFactAfterClosing() {
		Account closed = corrente.close(LocalDate.of(2026, 7, 31));
		assertThatThrownBy(() -> umFato(closed, "-10.00", DIA))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A conta \"Santander\" foi encerrada em 31/07/2026");
	}

	@Test
	void counterCarriesNoFactDetails() {
		assertThatThrownBy(() -> new Entry(null, mercado.ref(), valor("10.00"), DIA, EntryStatus.POSTED,
				EntryRole.COUNTER, Channel.PIX, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void counterFollowsTheStatusOfTheFacts() {
		Transaction pending = umaPendente(umFato(corrente, "-10.00", DIA, EntryStatus.PENDING));
		assertThat(pending.counters().getFirst().status()).isEqualTo(EntryStatus.PENDING);

		Transaction removed = umaPendente(umFato(corrente, "-10.00", DIA, EntryStatus.REMOVED));
		assertThat(removed.counters().getFirst().status()).isEqualTo(EntryStatus.REMOVED);
	}

	@Test
	void provisionalWhenSomeFactIsStillPendingAtTheSource() {
		assertThat(umaPendente(umFato(corrente, "-10.00", DIA, EntryStatus.PENDING)).isProvisional()).isTrue();
		assertThat(umaPendente(umFato(corrente, "-10.00", DIA, EntryStatus.POSTED)).isProvisional()).isFalse();
		assertThat(umaPendente(umFato(corrente, "-10.00", DIA, EntryStatus.REMOVED)).isProvisional()).isFalse();
	}

	@Test
	void counterWithAnotherStatusIsRefused() {
		Entry fact = umFato(corrente, "-10.00", DIA, EntryStatus.PENDING);
		Entry counter = Entry.counter(mercado.ref(), valor("10.00"), DIA, EntryStatus.POSTED);
		assertThatThrownBy(() -> new Transaction(1L, DIA, List.of(fact, counter), null, null, false,
				ClassificationSource.MANUAL))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void statusOfTheCountersComesFromTheFacts() {
		assertThat(EntryStatus.ofCounters(List.of(EntryStatus.POSTED, EntryStatus.PENDING)))
			.isEqualTo(EntryStatus.PENDING);
		assertThat(EntryStatus.ofCounters(List.of(EntryStatus.POSTED, EntryStatus.REMOVED)))
			.isEqualTo(EntryStatus.POSTED);
		assertThat(EntryStatus.ofCounters(List.of(EntryStatus.REMOVED, EntryStatus.REMOVED)))
			.isEqualTo(EntryStatus.REMOVED);
	}

	@Test
	void pendingNeedsTheSuspenseAccount() {
		Entry fact = umFato(corrente, "-10.00", DIA);
		assertThatThrownBy(() -> Transaction.pending(DIA, fact, mercado)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void titleIsTrimmedAndHasAtMostSixtyCharacters() {
		Transaction tx = umaPendente(corrente, "-55.00");

		assertThat(tx.withTitle("  Futebol ").title()).isEqualTo("Futebol");
		assertThat(tx.withTitle("   ").title()).isNull();
		assertThat(tx.withTitle("a".repeat(60)).title()).hasSize(60);
		assertThatThrownBy(() -> tx.withTitle("a".repeat(61)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Nome com no máximo 60 caracteres");
	}

	@Test
	void noteAndExtraordinaryAreDecisions() {
		Transaction tx = umaPendente(corrente, "-3200.00");

		Transaction decided = tx.withNote(" bateria nova ").withExtraordinary(true);

		assertThat(decided.note()).isEqualTo("bateria nova");
		assertThat(decided.extraordinary()).isTrue();
		assertThat(decided.withNote("").note()).isNull();
		assertThat(decided.entries()).isEqualTo(tx.entries());
		assertThat(decided.id()).isEqualTo(tx.id());
	}

	@Test
	void decisionsKeepTheEntries() {
		Transaction tx = umaPendente(corrente, "-10.00");
		assertThat(tx.withTitle("X").entries()).isEqualTo(tx.entries());
		assertThat(tx.withTitle("X").isPending()).isTrue();
	}

	@Test
	void sumOfFactsIsWhatTheCountersBalance() {
		Transaction tx = umaPendente(corrente, "-87.40");
		assertThat(tx.factsTotal()).isEqualTo(new BigDecimal("-87.40"));
	}
}
