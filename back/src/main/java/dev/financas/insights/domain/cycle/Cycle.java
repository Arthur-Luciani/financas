package dev.financas.insights.domain.cycle;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.ledger.domain.balance.OpeningBalance;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O ciclo da última sincronização com novidade (ADR-0027, itens 1 e 3): o que chegou do banco, o que o
 * Cofre classificou sozinho e o que ficou para a pessoa. Lido do lote {@code SYNC}, que grava o que
 * chegou e a classificação que o fim do lote faz (ADR-0017); os números fecham:
 * {@code arrived = classified + leftForYou}. "Faltam" são as que ficaram e ainda estão pendentes agora.
 * Conta os lançamentos que o banco mandou (os fatos novos do lote), como o resumo do lote: o Pix devolvido
 * que se junta com a saída são dois que chegaram, e o Cofre resolveu os dois.
 *
 * @param batchId    o lote da novidade; nulo sem novidade
 * @param lastNewsAt quando chegou a novidade; nulo sem novidade
 * @param lastSyncAt a última vez que a fonte foi lida; nulo se nunca
 */
public record Cycle(State state, Long batchId, Instant lastNewsAt, Instant lastSyncAt, int arrived, int classified,
		int leftForYou, int missing) {

	/** Como o ciclo está. */
	public enum State {
		/** Nada chegou do banco ainda. */
		NONE,
		/** Faltam transações para a pessoa conferir. */
		PENDING,
		/** Tudo o que chegou está classificado. */
		UP_TO_DATE,
		/** Tudo classificado, e a última sincronização, depois da novidade, não trouxe nada. */
		NOTHING_NEW
	}

	public Cycle {
		if (arrived != classified + leftForYou || missing < 0 || missing > leftForYou) {
			throw new IllegalArgumentException("Os números do ciclo não fecham");
		}
	}

	/** Sem novidade nenhuma até agora. */
	public static Cycle none(Instant lastSyncAt) {
		return new Cycle(State.NONE, null, null, lastSyncAt, 0, 0, 0, 0);
	}

	/** O lote trouxe algum lançamento novo do banco? */
	public static boolean hasNews(ChangeBatch batch) {
		return !arrivals(batch).isEmpty();
	}

	/**
	 * O ciclo do lote com novidade.
	 *
	 * @param current    o estado de agora de uma transação; vazio se ela não existe mais (juntada)
	 * @param lastSyncAt a última leitura da fonte; nula se nunca
	 */
	public static Cycle of(ChangeBatch news, Function<Long, Optional<Transaction>> current, Instant lastSyncAt) {
		List<Transaction> arrived = arrivals(news);
		Set<Long> factsBefore = factsBefore(news);
		int total = 0;
		int left = 0;
		int missing = 0;
		for (Transaction tx : arrived) {
			int facts = newFacts(tx, factsBefore);
			total += facts;
			if (tx.isPending()) {
				left += facts;
				if (current.apply(tx.id()).map(Transaction::isPending).orElse(false)) {
					missing += facts;
				}
			}
		}
		State state;
		if (missing > 0) {
			state = State.PENDING;
		}
		else if (lastSyncAt != null && lastSyncAt.isAfter(news.at())) {
			state = State.NOTHING_NEW;
		}
		else {
			state = State.UP_TO_DATE;
		}
		return new Cycle(state, news.id(), news.at(), lastSyncAt, total, total - left, left, missing);
	}

	/**
	 * As transações com lançamento de fato novo (um id que não estava em nenhum "antes" do lote), como o lote
	 * as deixou, sem o saldo de abertura: as que chegaram e as antigas que ganharam um fato ao juntar.
	 */
	private static List<Transaction> arrivals(ChangeBatch batch) {
		Set<Long> factsBefore = factsBefore(batch);
		return batch.changes()
			.stream()
			.map(AggregateChange::after)
			.filter(Transaction.class::isInstance)
			.map(Transaction.class::cast)
			.filter(tx -> !OpeningBalance.isOpening(tx) && newFacts(tx, factsBefore) > 0)
			.toList();
	}

	private static Set<Long> factsBefore(ChangeBatch batch) {
		Set<Long> ids = new HashSet<>();
		for (AggregateChange change : batch.changes()) {
			if (change.before() instanceof Transaction before) {
				before.facts().stream().map(Entry::id).forEach(ids::add);
			}
		}
		return ids;
	}

	private static int newFacts(Transaction tx, Set<Long> factsBefore) {
		return (int) tx.facts().stream().filter(fact -> !factsBefore.contains(fact.id())).count();
	}
}
