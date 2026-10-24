package dev.financas.classification.domain.preview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.RuleOrder;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A prévia de uma mudança no cadastro (ADR-0012, item 5): compara o que o cadastro dá a cada
 * transação agora e depois da mudança, sem gravar nada. A mudança alcança as pendentes e a origem; as
 * já classificadas ficam, salvo a pedido (ADR-0033, item 3).
 *
 * <ul>
 * <li><b>muda:</b> as transações cujo nome, conta ou extraordinário mudam: as pendentes, a origem e, só
 * no nome (que é derivado), as já classificadas;</li>
 * <li><b>já classificadas:</b> as {@code RULE} e {@code AUTO} cuja conta ou extraordinário mudariam se a
 * mudança fosse aplicada também a elas;</li>
 * <li><b>tirada de:</b> quantas transações deixam de seguir cada regra existente;</li>
 * <li><b>escondida por:</b> regras acima da simulada que continuam com o campo que ela daria
 * (conta, senão nome) nas transações que ela casa;</li>
 * <li><b>manuais:</b> as {@code MANUAL} que a regra casa — não mudam, mas podem passar a segui-la.</li>
 * </ul>
 */
public final class RulePreview {

	/** O id de mentira da regra nova enquanto ela não existe. */
	public static final long DRAFT_ID = -1;

	private RulePreview() {
	}

	/**
	 * Uma transação que muda.
	 *
	 * @param accountBefore a conta de contrapartida (nula se pendente ou dividida)
	 * @param pendingAfter  fica sem conta (volta para a revisão)
	 */
	public record Change(Transaction transaction, String nameBefore, String nameAfter, Long accountBefore,
			Long accountAfter, boolean extraordinaryBefore, boolean extraordinaryAfter, boolean pendingAfter) {
	}

	/** Uma regra existente e quantas transações ela perde (ou continua pegando). */
	public record RuleCount(long ruleId, int count) {
	}

	/**
	 * O resultado da prévia de uma regra: o que muda, de onde as transações saem e quais regras elas escondem.
	 *
	 * @param draftId    a regra simulada ({@link #DRAFT_ID} se nova); nulo ao excluir ou mexer só no
	 *                   favorecido
	 * @param shadowedBy em ordem de prioridade
	 * @param classified as já classificadas que mudariam com "aplicar também", da mais recente
	 * @param takenFrom  em ordem de prioridade; conta também as já classificadas que mudariam
	 * @param manual     as manuais que a regra casa, da mais recente
	 * @param matchCount quantas transações a regra casa (mudem ou não); 0 sem regra
	 */
	public record Result(Long draftId, List<Change> changes, List<Change> classified, List<RuleCount> takenFrom,
			List<RuleCount> shadowedBy, List<Transaction> manual, int matchCount) {
	}

	/**
	 * Simula a mudança de uma regra e compara o cadastro de agora com o de depois.
	 *
	 * @param now    o cadastro de agora
	 * @param after  o cadastro depois da mudança (com a regra simulada, se há)
	 * @param draft  a regra criada ou editada, já com id ({@link #DRAFT_ID} se nova) e prioridade; nula
	 *               ao excluir ou mexer só no favorecido
	 * @param origin a transação de onde a mudança parte (a correção), ou nulo
	 * @param forced o que acontece com a origem antes de reaplicar (ela passa a seguir o cadastro mesmo
	 *               sendo manual)
	 */
	public static Result of(Collection<Transaction> all, Classifier now, Classifier after, Rule draft, Long origin,
			UnaryOperator<Transaction> forced) {
		Long draftId = draft == null ? null : draft.id();
		List<Change> changes = new ArrayList<>();
		List<Change> classified = new ArrayList<>();
		Map<Long, Integer> taken = new LinkedHashMap<>();
		Map<Long, Integer> shadowed = new LinkedHashMap<>();
		List<Transaction> manual = new ArrayList<>();
		int matchCount = 0;
		for (Transaction tx : all) {
			boolean isOrigin = origin != null && origin.equals(tx.id());
			// tudo aplicado, inclusive às já classificadas (o que "aplicar também" faria)
			Transaction simulated = after.apply(isOrigin ? forced.apply(tx) : tx);
			boolean reached = isOrigin || tx.isPending();

			String nameBefore = now.resolve(tx).name();
			Change full = changeOf(tx, nameBefore, after, simulated);
			Change change = reached ? full : changeOf(tx, nameBefore, after, tx);
			if (change != null) {
				changes.add(change);
			}
			// a já classificada entra se a mudança a mexeria: não basta o cadastro de agora já dar outra coisa
			boolean asked = !reached && full != null && (!Objects.equals(full.accountBefore(), full.accountAfter())
					|| full.extraordinaryBefore() != full.extraordinaryAfter() || full.pendingAfter())
					&& !sameClassification(now.apply(tx), simulated);
			if (asked) {
				classified.add(full);
			}
			if (reached ? full != null : asked) {
				Optional<Rule> lost = now.followedRule(tx);
				Optional<Long> won = after.followedRule(simulated).map(Rule::id);
				if (now.follows(tx) && lost.isPresent() && !lost.get().id().equals(draftId)
						&& !won.equals(Optional.of(lost.get().id()))) {
					taken.merge(lost.get().id(), 1, Integer::sum);
				}
			}

			Optional<Entry> fact = Classifier.theFact(tx);
			if (draft == null || fact.isEmpty()
					|| !draft.matches(fact.get(), after.payeeOf(tx).map(Payee::id).orElse(null))) {
				continue;
			}
			matchCount++;
			if (tx.source() == ClassificationSource.MANUAL && !isOrigin) {
				manual.add(tx);
			}
			shadowing(after, simulated, draft).ifPresent(rule -> shadowed.merge(rule.id(), 1, Integer::sum));
		}
		Comparator<Transaction> recentFirst = Comparator.comparing(Transaction::date)
			.thenComparing(Transaction::id, Comparator.nullsLast(Comparator.naturalOrder()))
			.reversed();
		changes.sort(Comparator.comparing(Change::transaction, recentFirst));
		classified.sort(Comparator.comparing(Change::transaction, recentFirst));
		manual.sort(recentFirst);
		return new Result(draftId, changes, classified, counts(now, taken), counts(after, shadowed), manual,
				matchCount);
	}

	/** A mudança de {@code tx} para {@code next} (o nome pelo cadastro de depois); nula se nada muda. */
	private static Change changeOf(Transaction tx, String nameBefore, Classifier after, Transaction next) {
		String nameAfter = after.resolve(next).name();
		if (Objects.equals(nameBefore, nameAfter) && Objects.equals(accountOf(tx), accountOf(next))
				&& tx.extraordinary() == next.extraordinary()) {
			return null;
		}
		return new Change(tx, nameBefore, nameAfter, accountOf(tx), accountOf(next), tx.extraordinary(),
				next.extraordinary(), next.isPending());
	}

	private static boolean sameClassification(Transaction a, Transaction b) {
		return Objects.equals(accountOf(a), accountOf(b)) && a.extraordinary() == b.extraordinary()
				&& a.isPending() == b.isPending();
	}

	/** A conta de contrapartida da transação; nula se pendente ou com várias. */
	private static Long accountOf(Transaction tx) {
		return tx.isPending() || tx.counters().size() != 1 ? null : tx.counters().getFirst().account().id();
	}

	/** A regra acima da simulada que fica com o campo que ela também dá (a conta, senão o nome). */
	private static Optional<Rule> shadowing(Classifier after, Transaction tx, Rule draft) {
		List<Rule> matching = after.matching(tx);
		Optional<Rule> winner = Optional.empty();
		if (draft.then().counterAccountId() != null) {
			winner = matching.stream().filter(rule -> rule.then().counterAccountId() != null).findFirst();
		}
		if ((winner.isEmpty() || winner.get().id().equals(draft.id())) && draft.then().title() != null) {
			winner = matching.stream().filter(rule -> rule.then().title() != null).findFirst();
		}
		return winner.filter(rule -> !rule.id().equals(draft.id()) && (rule.priority() < draft.priority()
				|| (rule.priority() == draft.priority() && rule.id() < draft.id())));
	}

	private static List<RuleCount> counts(Classifier classifier, Map<Long, Integer> byRule) {
		return RuleOrder.sorted(classifier.rules())
			.stream()
			.filter(rule -> byRule.containsKey(rule.id()))
			.map(rule -> new RuleCount(rule.id(), byRule.get(rule.id())))
			.toList();
	}
}
