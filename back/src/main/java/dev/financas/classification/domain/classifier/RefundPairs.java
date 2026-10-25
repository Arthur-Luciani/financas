package dev.financas.classification.domain.classifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O estorno pareado, juntado sozinho (ADR-0014, item 6; ADR-0017): a devolução que a fonte marcou
 * ({@link Channel#REVERSAL}) junta com a saída que ela anula — mesma conta, mesmo valor, mesma
 * contraparte, a mais recente até a data da devolução e ainda sem par. A saída não pode ter sido
 * classificada à mão (aí o usuário decide, pela sugestão de junção).
 *
 * <p>
 * Heurística: o estorno pareado sozinho (docs/heuristicas.md).
 */
public final class RefundPairs {

	private static final Comparator<Transaction> MOST_RECENT = Comparator
		.comparing((Transaction tx) -> tx.facts().getFirst().postedOn())
		.thenComparing(Transaction::id, Comparator.nullsFirst(Comparator.naturalOrder()));

	private RefundPairs() {
	}

	/**
	 * Procura as devoluções entre as transações que chegaram.
	 *
	 * @param arrived as transações em que procurar devoluções (as que acabaram de chegar)
	 * @param all     todas, para achar a saída de cada uma
	 */
	public static List<RefundPair> find(Collection<Transaction> arrived, Collection<Transaction> all,
			Classifier classifier) {
		List<RefundPair> pairs = new ArrayList<>();
		Set<Long> taken = new HashSet<>();
		for (Transaction refund : arrived) {
			Optional<Entry> back = Classifier.theFact(refund);
			if (back.isEmpty() || back.get().channel() != Channel.REVERSAL || back.get().amount().signum() <= 0
					|| !refund.isPending()) {
				continue;
			}
			String identity = classifier.identityOf(refund);
			if (identity == null) {
				continue;
			}
			all.stream()
				.filter(candidate -> !same(candidate, refund) && !taken.contains(candidate.id())
						&& isOriginal(candidate, back.get(), identity, classifier))
				.max(MOST_RECENT)
				.ifPresent(original -> {
					taken.add(original.id());
					taken.add(refund.id());
					pairs.add(new RefundPair(original, refund));
				});
		}
		return pairs;
	}

	private static boolean isOriginal(Transaction candidate, Entry back, String identity, Classifier classifier) {
		if (!classifier.follows(candidate)) {
			return false;
		}
		Entry out = candidate.facts().getFirst();
		return out.channel() != Channel.REVERSAL && out.amount().negate().compareTo(back.amount()) == 0
				&& out.account().id() == back.account().id() && !out.postedOn().isAfter(back.postedOn())
				&& identity.equals(classifier.identityOf(candidate));
	}

	/** O estorno não é candidato a original dele mesmo: a mesma instância, tenha ou não id. */
	@SuppressWarnings("ReferenceEquality")
	private static boolean same(Transaction a, Transaction b) {
		return a == b;
	}

}
