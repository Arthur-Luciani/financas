package dev.financas.boot.domain.migration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.financas.classification.domain.payee.CounterpartyNames;

/**
 * Casa as transações do app antigo com os lançamentos de fato da mesma conta no Livro, só para
 * aprender o nome que a fonte usa para cada favorecido. As duas datam a mesma operação com até dois
 * dias de diferença, então a data é aproximada:
 *
 * <ul>
 * <li>o valor é exatamente o mesmo, com o mesmo sinal;</li>
 * <li>a data fica a até {@value #MAX_DAYS} dias, e a mais próxima ganha: os pares do mesmo dia são
 * feitos antes dos de um dia, e assim por diante;</li>
 * <li>empate na distância é desempatado pela contraparte (um nome contém o outro);</li>
 * <li>empate que a contraparte não resolve fica sem par;</li>
 * <li>cada lançamento casa com uma transação só.</li>
 * </ul>
 */
public final class NameMatcher {

	public static final int MAX_DAYS = 3;

	/** Um lançamento de fato: a transação do Livro, a data na conta, o valor e o nome informado. */
	public record Candidate(long transactionId, LocalDate postedOn, BigDecimal amount, String counterpartyName) {
	}

	public enum Reason {
		/** Nenhum lançamento com o mesmo valor perto da data. */
		NO_CANDIDATE,
		/** Mais de um lançamento possível, e a contraparte não desempata. */
		AMBIGUOUS
	}

	public record Unmatched(V0Transaction transaction, Reason reason) {
	}

	/**
	 * O resultado do casamento das transações do app antigo com as do Cofre.
	 *
	 * @param matches   o lançamento de cada transação antiga que casou, pelo id dela
	 * @param unmatched as que ficaram sem par, na ordem das transações antigas
	 */
	public record Result(Map<Long, Candidate> matches, List<Unmatched> unmatched) {
	}

	private NameMatcher() {
	}

	public static Result match(List<V0Transaction> transactions, List<Candidate> candidates) {
		List<V0Transaction> ordered = transactions.stream()
			.sorted(Comparator.comparing(V0Transaction::postedOn).thenComparingLong(V0Transaction::id))
			.toList();
		Map<Long, Candidate> matches = new LinkedHashMap<>();
		Set<Candidate> used = new HashSet<>();
		Set<Long> ambiguous = new HashSet<>();
		for (int distance = 0; distance <= MAX_DAYS; distance++) {
			for (V0Transaction tx : ordered) {
				if (matches.containsKey(tx.id()) || ambiguous.contains(tx.id())) {
					continue;
				}
				List<Candidate> atDistance = available(tx, candidates, used, distance);
				if (atDistance.isEmpty()) {
					continue;
				}
				List<Candidate> chosen = atDistance.size() == 1 ? atDistance : sameCounterparty(tx, atDistance);
				if (chosen.size() == 1) {
					matches.put(tx.id(), chosen.getFirst());
					used.add(chosen.getFirst());
				}
				else {
					ambiguous.add(tx.id());
				}
			}
		}
		List<Unmatched> unmatched = new ArrayList<>();
		for (V0Transaction tx : transactions) {
			if (!matches.containsKey(tx.id())) {
				unmatched.add(new Unmatched(tx, ambiguous.contains(tx.id()) ? Reason.AMBIGUOUS : Reason.NO_CANDIDATE));
			}
		}
		return new Result(matches, List.copyOf(unmatched));
	}

	private static List<Candidate> available(V0Transaction tx, List<Candidate> candidates, Set<Candidate> used,
			int distance) {
		return candidates.stream()
			.filter(candidate -> !used.contains(candidate))
			.filter(candidate -> candidate.amount().compareTo(tx.amount()) == 0)
			.filter(candidate -> Math.abs(ChronoUnit.DAYS.between(tx.postedOn(), candidate.postedOn())) == distance)
			.toList();
	}

	private static List<Candidate> sameCounterparty(V0Transaction tx, List<Candidate> candidates) {
		String old = CounterpartyNames.key(tx.counterparty());
		if (old == null) {
			return candidates;
		}
		return candidates.stream().filter(candidate -> {
			String name = CounterpartyNames.key(candidate.counterpartyName());
			return name != null && (name.contains(old) || old.contains(name));
		}).toList();
	}
}
