package dev.financas.insights.domain.cycle;

import static dev.financas.ledger.domain.Contas.saldoInicial;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.insights.domain.cycle.Cycle.State;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O ciclo da última sincronização com novidade (ADR-0027, item 1): chegaram = classifiquei sozinho +
 * ficaram para você, e "faltam" são as que ficaram e ainda estão pendentes agora. Conta os lançamentos que
 * o banco mandou (os fatos novos do lote), como o resumo do lote no Histórico: o Pix devolvido que se junta
 * com a saída continua sendo dois que chegaram.
 */
class CycleTest {

	private static final Instant NEWS = Instant.parse("2026-10-10T12:04:00Z");

	private final Account corrente = umaCorrente();

	private final Account mercado = umaCategoria("Mercado");

	/** O estado de agora de cada transação; ausente = apagada (juntada em outra). */
	private final Map<Long, Transaction> now = new HashMap<>();

	private final List<AggregateChange> changes = new ArrayList<>();

	private Transaction arrivedPending() {
		Transaction tx = umaPendente(corrente, "-20.00");
		changes.add(new AggregateChange(key(tx), null, tx));
		now.put(tx.id(), tx);
		return tx;
	}

	private Transaction arrivedClassified() {
		Transaction tx = umaPendente(corrente, "-30.00").classify(mercado, ClassificationSource.AUTO);
		changes.add(new AggregateChange(key(tx), null, tx));
		now.put(tx.id(), tx);
		return tx;
	}

	private static AggregateKey key(Transaction tx) {
		return new AggregateKey("transaction", tx.id());
	}

	private ChangeBatch batch() {
		return new ChangeBatch(7, NEWS, ChangeCause.SYNC, "Sincronização", null, null, changes);
	}

	private Cycle cycle(Instant lastSync) {
		return Cycle.of(batch(), id -> Optional.ofNullable(now.get(id)), lastSync);
	}

	@Test
	void withoutNewsThereIsNoCycle() {
		Cycle cycle = Cycle.none(null);

		assertThat(cycle.state()).isEqualTo(State.NONE);
		assertThat(cycle.arrived()).isZero();
		assertThat(cycle.missing()).isZero();
		assertThat(cycle.lastNewsAt()).isNull();
	}

	@Test
	void theCountsCloseAndWhatIsLeftIsMissing() {
		arrivedClassified();
		arrivedClassified();
		arrivedClassified();
		arrivedPending();
		arrivedPending();

		Cycle cycle = cycle(NEWS.minusSeconds(1));

		assertThat(cycle.arrived()).isEqualTo(5);
		assertThat(cycle.classified()).isEqualTo(3);
		assertThat(cycle.leftForYou()).isEqualTo(2);
		assertThat(cycle.missing()).isEqualTo(2);
		assertThat(cycle.state()).isEqualTo(State.PENDING);
		assertThat(cycle.lastNewsAt()).isEqualTo(NEWS);
		assertThat(cycle.batchId()).isEqualTo(7);
	}

	@Test
	void reviewingOneLowersOnlyWhatIsMissing() {
		arrivedClassified();
		Transaction first = arrivedPending();
		arrivedPending();
		now.put(first.id(), first.classify(mercado, ClassificationSource.MANUAL));

		Cycle cycle = cycle(null);

		assertThat(cycle.arrived()).isEqualTo(3);
		assertThat(cycle.classified()).isEqualTo(1);
		assertThat(cycle.leftForYou()).isEqualTo(2);
		assertThat(cycle.missing()).isEqualTo(1);
		assertThat(cycle.state()).isEqualTo(State.PENDING);
	}

	@Test
	void reviewingAllIsUpToDate() {
		arrivedClassified();
		Transaction pending = arrivedPending();
		now.put(pending.id(), pending.classify(mercado, ClassificationSource.MANUAL));

		Cycle cycle = cycle(NEWS.minusSeconds(5));

		assertThat(cycle.missing()).isZero();
		assertThat(cycle.state()).isEqualTo(State.UP_TO_DATE);
	}

	@Test
	void aPendingJoinedIntoAnotherCountsAsDone() {
		Transaction pending = arrivedPending();
		now.remove(pending.id());

		assertThat(cycle(null).missing()).isZero();
	}

	@Test
	void theOpeningBalanceIsNotAnArrival() {
		arrivedPending();
		Transaction opening = umaPendente(corrente, "1000.00").classify(saldoInicial(), ClassificationSource.AUTO);
		changes.add(new AggregateChange(key(opening), null, opening));

		assertThat(cycle(null).arrived()).isEqualTo(1);
	}

	@Test
	void aTransactionOnlyChangedByTheBatchIsNotAnArrival() {
		arrivedPending();
		Transaction old = umaPendente(corrente, "-5.00");
		changes.add(new AggregateChange(key(old), old, old.classify(mercado, ClassificationSource.AUTO)));

		Cycle cycle = cycle(null);

		assertThat(cycle.arrived()).isEqualTo(1);
		assertThat(cycle.classified()).isZero();
	}

	@Test
	void aBatchWithoutArrivalsIsNoNews() {
		Transaction old = umaPendente(corrente, "-5.00");
		changes.add(new AggregateChange(key(old), old, old.classify(mercado, ClassificationSource.AUTO)));

		assertThat(Cycle.hasNews(batch())).isFalse();
		arrivedPending();
		assertThat(Cycle.hasNews(batch())).isTrue();
	}

	@Test
	void twoArrivalsJoinedInTheBatchCountTwiceAndAreClassified() {
		arrivedPending();
		Transaction saida = umaPendente(corrente, "-22.57");
		Transaction devolucao = umaPendente(corrente, "22.57");
		Transaction juntas = saida.join(devolucao, ClassificationSource.AUTO);
		changes.add(new AggregateChange(key(juntas), null, juntas));
		now.put(juntas.id(), juntas);

		Cycle cycle = cycle(null);

		assertThat(cycle.arrived()).isEqualTo(3);
		assertThat(cycle.classified()).isEqualTo(2);
		assertThat(cycle.leftForYou()).isEqualTo(1);
	}

	@Test
	void anArrivalJoinedIntoAnOldTransactionCounts() {
		Transaction saida = umaPendente(corrente, "-22.57").classify(mercado, ClassificationSource.AUTO);
		Transaction devolucao = umaPendente(corrente, "22.57");
		Transaction juntas = saida.join(devolucao, ClassificationSource.AUTO);
		changes.add(new AggregateChange(key(saida), saida, juntas));

		Cycle cycle = cycle(null);

		assertThat(cycle.arrived()).isEqualTo(1);
		assertThat(cycle.classified()).isEqualTo(1);
	}

	@Test
	void aLaterSyncWithNothingNewIsNothingNew() {
		arrivedClassified();
		Instant later = NEWS.plusSeconds(3_600);

		Cycle cycle = cycle(later);

		assertThat(cycle.state()).isEqualTo(State.NOTHING_NEW);
		assertThat(cycle.lastNewsAt()).isEqualTo(NEWS);
		assertThat(cycle.lastSyncAt()).isEqualTo(later);
	}

	@Test
	void whatIsMissingWinsOverNothingNew() {
		arrivedPending();

		assertThat(cycle(NEWS.plusSeconds(3_600)).state()).isEqualTo(State.PENDING);
	}

	@Test
	void theSyncThatBroughtTheNewsIsNotALaterOne() {
		arrivedClassified();

		assertThat(cycle(NEWS).state()).isEqualTo(State.UP_TO_DATE);
		assertThat(cycle(null).state()).isEqualTo(State.UP_TO_DATE);
	}
}
