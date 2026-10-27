package dev.financas.classification.domain.suggestion;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Pares de transações que parecem a mesma coisa vista de dois lados (ADR-0014, item 6), para o
 * usuário confirmar a junção:
 *
 * <ul>
 * <li>{@link Kind#TRANSFER}: saída numa conta sua e entrada de mesmo valor em outra, pendentes ou
 * classificadas pelo app (a entrada que o automático pôs em Receitas), a até {@value #TRANSFER_DAYS}
 * dias;</li>
 * <li>{@link Kind#ARRIVED}: a transferência já classificada para uma conta sua (a regra do favorecido para a
 * poupança) e o lado dessa conta que chegou depois;</li>
 * <li>{@link Kind#REVERSAL}: saída e entrada de mesmo valor e mesma contraparte na mesma conta, a
 * entrada até {@value #REVERSAL_DAYS} dias depois, sem a marca de devolução da fonte.</li>
 * </ul>
 *
 * Cada transação entra em uma sugestão só, a de datas mais próximas. "Não é a mesma coisa" fica
 * lembrado pela assinatura (os ids dos lançamentos de fato, que não mudam).
 *
 * <p>
 * Heurística: o par de mesmo valor e datas próximas (docs/heuristicas.md).
 */
public final class JoinSuggestions {

	public static final int TRANSFER_DAYS = 5;

	public static final int REVERSAL_DAYS = 30;

	public enum Kind {
		TRANSFER, ARRIVED, REVERSAL
	}

	/**
	 * Uma sugestão de juntar duas transações.
	 *
	 * @param first  a que fica ao juntar ({@code first.join(second)}): a saída, ou a já classificada
	 * @param second a que é absorvida
	 */
	public record JoinSuggestion(Transaction first, Transaction second, Kind kind, String signature) {
	}

	private JoinSuggestions() {
	}

	public static List<JoinSuggestion> find(Collection<Transaction> all, Classifier classifier, Set<String> dismissed) {
		Map<BigDecimal, List<Transaction>> byValue = new LinkedHashMap<>();
		for (Transaction tx : all) {
			Classifier.theFact(tx)
				.ifPresent(fact -> byValue.computeIfAbsent(fact.amount().abs(), k -> new ArrayList<>()).add(tx));
		}
		record Candidate(JoinSuggestion suggestion, long distance) {
		}
		List<Candidate> candidates = new ArrayList<>();
		for (List<Transaction> group : byValue.values()) {
			for (int i = 0; i < group.size(); i++) {
				for (int j = i + 1; j < group.size(); j++) {
					pair(group.get(i), group.get(j), classifier).filter(s -> !dismissed.contains(s.signature()))
						.ifPresent(s -> candidates.add(new Candidate(s, distance(s.first(), s.second()))));
				}
			}
		}
		candidates.sort(Comparator.comparingLong(Candidate::distance));
		Set<Long> used = new HashSet<>();
		List<JoinSuggestion> result = new ArrayList<>();
		for (Candidate candidate : candidates) {
			JoinSuggestion s = candidate.suggestion();
			if (!used.contains(s.first().id()) && !used.contains(s.second().id())) {
				used.add(s.first().id());
				used.add(s.second().id());
				result.add(s);
			}
		}
		return result;
	}

	/** A assinatura do par, na mesma ordem qualquer que seja o lado: os ids dos lançamentos de fato. */
	public static String signature(Transaction a, Transaction b) {
		long x = a.facts().getFirst().id();
		long y = b.facts().getFirst().id();
		return "JOIN:" + Math.min(x, y) + ":" + Math.max(x, y);
	}

	private static Optional<JoinSuggestion> pair(Transaction a, Transaction b, Classifier classifier) {
		if (a.facts().getFirst().amount().add(b.facts().getFirst().amount()).signum() != 0) {
			return Optional.empty();
		}
		for (List<Transaction> sides : List.of(List.of(a, b), List.of(b, a))) {
			Transaction classified = sides.getFirst();
			Transaction arrived = sides.getLast();
			if (isTheOtherSide(classified, arrived) && classifier.follows(arrived)
					&& distance(classified, arrived) <= TRANSFER_DAYS) {
				return Optional.of(suggestion(classified, arrived, Kind.ARRIVED));
			}
		}
		if (!classifier.follows(a) || !classifier.follows(b)) {
			return Optional.empty();
		}
		Entry fa = a.facts().getFirst();
		boolean aGoesOut = fa.amount().signum() < 0;
		Transaction out = aGoesOut ? a : b;
		Transaction in = aGoesOut ? b : a;
		long days = ChronoUnit.DAYS.between(out.facts().getFirst().postedOn(), in.facts().getFirst().postedOn());
		if (fa.account().id() != b.facts().getFirst().account().id()) {
			return Math.abs(days) <= TRANSFER_DAYS ? Optional.of(suggestion(out, in, Kind.TRANSFER)) : Optional.empty();
		}
		String identity = classifier.identityOf(a);
		return days >= 0 && days <= REVERSAL_DAYS && identity != null && identity.equals(classifier.identityOf(b))
				? Optional.of(suggestion(out, in, Kind.REVERSAL)) : Optional.empty();
	}

	/** A contrapartida única de {@code classified} está na conta do fato de {@code arrived}, com o mesmo valor. */
	private static boolean isTheOtherSide(Transaction classified, Transaction arrived) {
		if (classified.isPending() || classified.counters().size() != 1) {
			return false;
		}
		Entry counter = classified.counters().getFirst();
		Entry fact = arrived.facts().getFirst();
		return counter.account().id() == fact.account().id() && counter.amount().compareTo(fact.amount()) == 0;
	}

	private static JoinSuggestion suggestion(Transaction first, Transaction second, Kind kind) {
		return new JoinSuggestion(first, second, kind, signature(first, second));
	}

	private static long distance(Transaction a, Transaction b) {
		return Math.abs(ChronoUnit.DAYS.between(a.facts().getFirst().postedOn(), b.facts().getFirst().postedOn()));
	}
}
