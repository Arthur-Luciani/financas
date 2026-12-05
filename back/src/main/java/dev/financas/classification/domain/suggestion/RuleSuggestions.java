package dev.financas.classification.domain.suggestion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Sugestões de regra para uma transação (ADR-0012, item 7; ADR-0040), determinísticas e calculadas na leitura.
 * Só se propõe uma regra que as escolhas à mão anteriores já provam: pelo menos {@value #MIN_BASE} delas, sem
 * contar a própria transação, casadas pela regra e todas na mesma conta.
 *
 * <ul>
 * <li><b>Correção repetida</b> ({@link Kind#REPEATED}): {@value #MIN_BASE} ou mais transações da mesma contraparte
 * classificadas à mão na mesma conta, e nenhuma em outra. Para estabelecimento, vira a conta padrão do favorecido;
 * para pessoa, só conta o mesmo valor, e vira regra de valor (o futebol, sem pegar o churrasco).</li>
 * <li><b>Pede regra</b> ({@link Kind#NEEDS_RULE}): o favorecido tem escolhas à mão que divergem ({@link RuleHints},
 * ADR-0039), e o valor desta transação cai na faixa de um grupo só de escolhas à mão ({@link #proposalFor}); vem
 * depois da correção repetida.</li>
 * </ul>
 *
 * A sugestão em forma de regra não sai para uma transação que segue uma regra: aceitar editaria essa regra em vez de
 * criar outra. "Sou eu" não gera sugestão; as dispensadas somem e deixam a próxima aparecer.
 *
 * <p>
 * Heurística: a base de 3 escolhas à mão unânimes, a correção repetida e a faixa do pede regra (docs/heuristicas.md).
 */
public final class RuleSuggestions {

	/** Escolhas à mão anteriores, todas na mesma conta, a partir das quais vale propor uma regra. */
	public static final int MIN_BASE = 3;

	public enum Kind {
		REPEATED, NEEDS_RULE
	}

	/**
	 * A regra sugerida, no formato da correção: a condição é sempre o favorecido desta transação; sem valor, é o
	 * padrão dele (conta padrão); com valor, uma regra.
	 */
	public record Proposal(BigDecimal amountMin, BigDecimal amountMax, String title, Long accountId) {

		/** É só a conta padrão do favorecido (nenhuma condição além dele)? */
		public boolean isPayeeDefault() {
			return amountMin == null && amountMax == null;
		}
	}

	/**
	 * Uma sugestão.
	 *
	 * @param signature identifica a sugestão para "não sugerir de novo"
	 * @param adopt     transações manuais que passam a seguir a regra, se aceita
	 * @param sameCount quantas escolhas à mão anteriores a sustentam (correção repetida)
	 * @param payeeId   o favorecido; nulo se ele ainda não existe
	 * @param name      o nome da contraparte desta transação
	 * @param hint      o motivo, em "pede regra"; nulo na correção repetida
	 */
	public record Suggestion(String signature, Kind kind, Proposal proposal, List<Long> adopt, int sameCount,
			Long payeeId, String name, RuleHints.Hint hint) {
	}

	private RuleSuggestions() {
	}

	/** A correção repetida, sem olhar o "pede regra". */
	public static List<Suggestion> forTransaction(Transaction tx, Collection<Transaction> all, Classifier classifier,
			Set<String> dismissed) {
		return forTransaction(tx, all, classifier, dismissed, null);
	}

	/** Também o "pede regra" (ADR-0039), com a janela contada de {@code today}; sem {@code today}, não. */
	public static List<Suggestion> forTransaction(Transaction tx, Collection<Transaction> all, Classifier classifier,
			Set<String> dismissed, LocalDate today) {
		return forTransaction(tx, all, all, classifier, dismissed, today);
	}

	/**
	 * Como {@link #forTransaction(Transaction, Collection, Classifier, Set, LocalDate)}, com o que cada sugestão olha
	 * entregue à parte (#558, etapa 4): a correção repetida, as escolhas à mão da mesma contraparte de qualquer época
	 * ({@code sameCounterparty}); o "pede regra", as transações da janela ({@code window}, ao menos as da mesma
	 * identidade). Um superconjunto de cada uma dá o mesmo: as duas filtram o que recebem.
	 */
	public static List<Suggestion> forTransaction(Transaction tx, Collection<Transaction> sameCounterparty,
			Collection<Transaction> window, Classifier classifier, Set<String> dismissed, LocalDate today) {
		Optional<String> keyOf = keyOf(tx);
		if (keyOf.isEmpty()) {
			return List.of();
		}
		Optional<Entry> fact = Classifier.theFact(tx);
		String key = keyOf.get();
		Optional<Payee> payee = classifier.payeeOf(tx);
		if (payee.filter(p -> p.id() != null).map(p -> classifier.hasRuleToOwnAccount(p.id())).orElse(false)) {
			return List.of();
		}
		Optional<Suggestion> found = repeated(tx, fact.get(), key, sameCounterparty, classifier, payee)
			.filter(s -> !dismissed.contains(s.signature()));
		if (found.isEmpty() && today != null) {
			found = needsRule(tx, fact.get(), window, classifier, payee, today, dismissed);
		}
		return found.map(List::of).orElse(List.of());
	}

	/**
	 * A chave do nome da contraparte de uma transação que pode ter sugestão: de um fato só, pendente ou classificada à
	 * mão, com nome informado. Vazio se ela não pode ter nenhuma (quem lê o histórico para ela não precisa ler).
	 */
	public static Optional<String> keyOf(Transaction tx) {
		Optional<Entry> fact = Classifier.theFact(tx);
		if (fact.isEmpty() || (tx.source() != null && tx.source() != ClassificationSource.MANUAL)) {
			return Optional.empty();
		}
		ReportedCounterparty reported = fact.get().counterparty();
		return Optional.ofNullable(reported == null ? null : CounterpartyNames.key(reported.name()));
	}

	/** O favorecido pede regra (ADR-0039) e há base para a regra proposta ({@link #proposalFor}). */
	private static Optional<Suggestion> needsRule(Transaction tx, Entry fact, Collection<Transaction> all,
			Classifier classifier, Optional<Payee> payee, LocalDate today, Set<String> dismissed) {
		String identity = classifier.identityOf(tx);
		if (identity == null || classifier.followedRule(tx).isPresent()) {
			return Optional.empty();
		}
		return RuleHints.forIdentity(identity, all, classifier, today, dismissed)
			.flatMap(hint -> proposalFor(identity, tx, all, classifier, today)
				.map(proposal -> new Suggestion(hint.signature(), Kind.NEEDS_RULE, proposal, List.of(), hint.count(),
						payee.map(Payee::id).orElse(null), fact.counterparty().name().strip(), hint)));
	}

	/**
	 * A regra proposta para o favorecido {@code identity} a partir de uma transação dele (ADR-0039, item 3; ADR-0040):
	 * as escolhas à mão dele na janela, sem {@code tx}, agrupadas por conta. O valor de {@code tx} cai na faixa de um
	 * grupo só, o grupo tem {@value #MIN_BASE} ou mais e nenhuma escolha de outra conta cai na faixa: favorecido +
	 * faixa → a conta do grupo, com o nome mais usado nele. Senão, nada.
	 */
	public static Optional<Proposal> proposalFor(String identity, Transaction tx, Collection<Transaction> all,
			Classifier classifier, LocalDate today) {
		BigDecimal value = RuleHints.value(tx);
		List<Transaction> base = RuleHints.inWindow(all, today)
			.filter(other -> !same(other, tx) && other.source() == ClassificationSource.MANUAL
					&& accountOf(other) != null && identity.equals(classifier.identityOf(other)))
			.toList();
		List<List<Transaction>> holding = base.stream()
			.collect(Collectors.groupingBy(RuleSuggestions::accountOf))
			.values()
			.stream()
			.filter(group -> value.compareTo(min(group)) >= 0 && value.compareTo(max(group)) <= 0)
			.toList();
		if (holding.size() != 1 || holding.getFirst().size() < MIN_BASE) {
			return Optional.empty();
		}
		List<Transaction> group = holding.getFirst();
		Long account = accountOf(group.getFirst());
		BigDecimal min = min(group);
		BigDecimal max = max(group);
		boolean disagreeing = base.stream()
			.anyMatch(other -> !account.equals(accountOf(other)) && RuleHints.value(other).compareTo(min) >= 0
					&& RuleHints.value(other).compareTo(max) <= 0);
		if (disagreeing) {
			return Optional.empty();
		}
		return Optional.of(new Proposal(Money.of(min), Money.of(max), mostFrequentTitle(group), account));
	}

	private static Optional<Suggestion> repeated(Transaction tx, Entry fact, String key, Collection<Transaction> all,
			Classifier classifier, Optional<Payee> payee) {
		boolean person = CounterpartyNames.isPerson(fact.counterparty().personType());
		List<Transaction> manual = all.stream()
			.filter(other -> !same(other, tx) && other.source() == ClassificationSource.MANUAL
					&& accountOf(other) != null)
			.filter(other -> Classifier.theFact(other).isPresent() && sameCounterparty(other, key, payee, classifier))
			.filter(other -> !person || other.facts().getFirst().amount().compareTo(fact.amount()) == 0)
			.toList();
		Set<Long> accounts = manual.stream()
			.map(RuleSuggestions::accountOf)
			.collect(Collectors.toCollection(HashSet::new));
		if (tx.source() == ClassificationSource.MANUAL) {
			accounts.add(accountOf(tx));
		}
		// uma escolha à mão em outra conta já basta para não propor
		if (manual.size() < MIN_BASE || accounts.size() != 1) {
			return Optional.empty();
		}
		Long account = accounts.iterator().next();
		boolean alreadyGiven = classifier.matching(tx).stream()
					.filter(rule -> rule.then().counterAccountId() != null)
					.findFirst()
					.map(rule -> account.equals(rule.then().counterAccountId()))
					.orElse(false);
		// para pessoa a sugestão é uma regra: aceitar editaria a que a transação segue
		if (alreadyGiven || (person && classifier.followedRule(tx).isPresent())) {
			return Optional.empty();
		}
		Long payeeId = payee.map(Payee::id).orElse(null);
		String name = fact.counterparty().name().strip();
		if (!person) {
			return Optional.of(new Suggestion("REPEATED:" + key + ":" + account, Kind.REPEATED,
					new Proposal(null, null, null, account), List.of(), manual.size(), payeeId, name, null));
		}
		BigDecimal value = fact.amount().abs();
		List<Long> adopt = manual.stream().map(Transaction::id).toList();
		return Optional.of(new Suggestion("REPEATED:" + key + ":" + account + ":" + value.toPlainString(),
				Kind.REPEATED, new Proposal(value, value, mostFrequentTitle(manual), account), adopt, manual.size(),
				payeeId, name, null));
	}

	/** A mesma transação: o mesmo id ou, ainda sem id, igual. */
	private static boolean same(Transaction other, Transaction tx) {
		return tx.id() != null ? tx.id().equals(other.id()) : tx.equals(other);
	}

	private static BigDecimal min(List<Transaction> group) {
		return Collections.min(group.stream().map(RuleHints::value).toList());
	}

	private static BigDecimal max(List<Transaction> group) {
		return Collections.max(group.stream().map(RuleHints::value).toList());
	}

	/**
	 * A categoria que as regras do favorecido dão a uma transação no sentido {@code direction}: a da primeira
	 * delas, em ordem efetiva, que vale nesse sentido e leva a uma categoria.
	 */
	static Optional<Long> categoryOf(Classifier classifier, long payeeId, Direction direction) {
		return PayeeRules.of(classifier.rules(), payeeId)
			.stream()
			.filter(rule -> rule.when().direction() == null || rule.when().direction() == direction)
			.map(rule -> rule.then().counterAccountId())
			.filter(id -> id != null && classifier.account(id).map(Account::isCategory).orElse(false))
			.findFirst();
	}

	private static boolean sameCounterparty(Transaction other, String key, Optional<Payee> payee,
			Classifier classifier) {
		if (payee.isPresent()) {
			return classifier.payeeOf(other).map(p -> Objects.equals(p.id(), payee.get().id())).orElse(false);
		}
		ReportedCounterparty reported = other.facts().getFirst().counterparty();
		return reported != null && key.equals(CounterpartyNames.key(reported.name()));
	}

	/** A conta de contrapartida; nula se pendente ou dividida. */
	static Long accountOf(Transaction tx) {
		return tx.isPending() || tx.counters().size() != 1 ? null : tx.counters().getFirst().account().id();
	}

	private static String mostFrequentTitle(List<Transaction> manual) {
		return manual.stream()
			.map(Transaction::title)
			.filter(Objects::nonNull)
			.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()))
			.entrySet()
			.stream()
			.max(Map.Entry.<String, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
			.map(Map.Entry::getKey)
			.orElse(null);
	}
}
