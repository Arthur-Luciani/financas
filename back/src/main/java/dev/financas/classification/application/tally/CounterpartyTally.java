package dev.financas.classification.application.tally;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;


/**
 * Um grupo do histórico pela contraparte (#558, etapa 3): as transações cujo primeiro fato informa a mesma contraparte
 * e, nas de um fato só, estão na mesma conta. É o que a lista de Favorecidos, a padronização dos nomes e a validação do
 * destino de um favorecido contam; o favorecido de cada grupo sai da contraparte, que é a mesma em todas as dele.
 *
 * @param counterparty  a contraparte informada no primeiro fato; nula se ele não informa
 * @param factAccountId a conta do fato, nas de um fato só; nula nas de mais de um
 * @param count         quantas
 * @param total         a soma dos fatos delas
 * @param first         a primeira (pela data e pelo id)
 * @param latest        a mais recente
 * @param latestPending a pendente mais recente; nula se nenhuma está pendente
 */
public record CounterpartyTally(@Nullable ReportedCounterparty counterparty, @Nullable Long factAccountId, int count,
		BigDecimal total, At first, At latest, @Nullable At latestPending) {

	/**
	 * As contas dos fatos dos grupos de um fato só, sem repetir e em ordem: as que não servem de destino do favorecido
	 * deles (a lista de Favorecidos e a validação do destino contam igual).
	 */
	public static List<Long> factAccountIds(Collection<CounterpartyTally> tallies) {
		return tallies.stream().map(CounterpartyTally::factAccountId).filter(Objects::nonNull).distinct().sorted().toList();
	}

	/** Uma transação na ordem do Livro: a data, depois o id. */
	public record At(LocalDate date, long id) implements Comparable<At> {

		private static final Comparator<At> ORDER = Comparator.comparing(At::date).thenComparingLong(At::id);

		public At {
			Objects.requireNonNull(date, "date must not be null");
		}

		static At of(Transaction tx) {
			return new At(tx.date(), tx.id());
		}

		@Override
		public int compareTo(At other) {
			return ORDER.compare(this, other);
		}
	}

	public CounterpartyTally {
		Objects.requireNonNull(total, "total must not be null");
		Objects.requireNonNull(first, "first must not be null");
		Objects.requireNonNull(latest, "latest must not be null");
		total = Money.of(total);
	}

	/**
	 * Os grupos das transações (as que têm fato), contados em Java: a referência do que o banco agrega. Na ordem da
	 * primeira transação de cada grupo.
	 */
	public static List<CounterpartyTally> of(Collection<Transaction> transactions) {
		record Key(ReportedCounterparty counterparty, Long factAccountId) {
		}
		Map<Key, CounterpartyTally> found = new LinkedHashMap<>();
		transactions.stream().filter(tx -> !tx.facts().isEmpty()).sorted(Comparator.comparing(At::of)).forEach(tx -> {
			List<Entry> facts = tx.facts();
			At at = At.of(tx);
			CounterpartyTally one = new CounterpartyTally(facts.getFirst().counterparty(),
					facts.size() == 1 ? facts.getFirst().account().id() : null, 1, tx.factsTotal(), at, at,
					tx.isPending() ? at : null);
			found.merge(new Key(one.counterparty(), one.factAccountId()), one, CounterpartyTally::plus);
		});
		return List.copyOf(found.values());
	}

	private CounterpartyTally plus(CounterpartyTally other) {
		return new CounterpartyTally(counterparty, factAccountId, count + other.count, total.add(other.total),
				min(first, other.first), max(latest, other.latest), max(latestPending, other.latestPending));
	}

	private static At min(At a, At b) {
		return a.compareTo(b) <= 0 ? a : b;
	}

	private static @Nullable At max(@Nullable At a, @Nullable At b) {
		if (a == null || b == null) {
			return a == null ? b : a;
		}
		return a.compareTo(b) >= 0 ? a : b;
	}
}
