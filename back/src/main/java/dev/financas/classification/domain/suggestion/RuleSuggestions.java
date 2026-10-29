package dev.financas.classification.domain.suggestion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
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
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Sugestões de regra para uma transação (ADR-0012, item 7), determinísticas e calculadas na
 * leitura:
 *
 * <ul>
 * <li><b>Correção repetida</b> ({@link Kind#REPEATED}): 2 ou mais transações da mesma contraparte
 * classificadas à mão na mesma conta. Para estabelecimento, vira a conta padrão do favorecido; para
 * pessoa, só com o mesmo valor, e vira regra de valor (o futebol, sem pegar o churrasco).</li>
 * <li><b>Nome parecido</b> ({@link Kind#SIMILAR}): o nome começa igual ao de um favorecido que já
 * tem conta padrão, com pelo menos {@value #MIN_SIMILAR} letras em comum ({@code AuroraVilanova} e
 * Aurora). Vira "nome começa com": loja começa pela marca e a cidade vem no fim.</li>
 * <li><b>Pede regra</b> ({@link Kind#NEEDS_RULE}): o favorecido tem escolhas à mão que divergem
 * ({@link RuleHints}, ADR-0039); vem depois das outras duas, e a regra proposta nasce dos grupos que
 * ele já tem, ou do valor desta transação.</li>
 * </ul>
 *
 * "Sou eu" não gera sugestão, nem nome de pessoa parecido; as dispensadas somem.
 *
 * <p>
 * Heurística: os critérios de correção repetida, de nome parecido e de pede regra (docs/heuristicas.md).
 */
public final class RuleSuggestions {

	/** O começo comum precisa ter pelo menos isto para "nome parecido". */
	public static final int MIN_SIMILAR = 5;

	/** Escolhas à mão iguais a partir das quais vale sugerir. */
	public static final int MIN_REPEATED = 2;

	public enum Kind {
		REPEATED, SIMILAR, NEEDS_RULE
	}

	/**
	 * A regra sugerida, no formato da correção: só com o favorecido e sem valor, é o padrão dele
	 * (conta padrão); senão, uma regra.
	 *
	 * @param byPayee a condição é "o favorecido desta transação"
	 */
	public record Proposal(boolean byPayee, TextMatch.Op counterpartyOp, String counterpartyText,
			BigDecimal amountMin, BigDecimal amountMax, String title, Long accountId) {

		/** É só a conta padrão do favorecido (nenhuma condição além dele)? */
		public boolean isPayeeDefault() {
			return byPayee && amountMin == null && amountMax == null;
		}
	}

	/**
	 * Uma sugestão.
	 *
	 * @param signature identifica a sugestão para "não sugerir de novo"
	 * @param adopt     transações manuais que passam a seguir a regra, se aceita
	 * @param sameCount quantas escolhas à mão iguais (correção repetida)
	 * @param payeeId   o favorecido de que ela fala (o parecido, em "nome parecido"); nulo se ele ainda
	 *                  não existe
	 * @param name      o nome da contraparte desta transação
	 * @param hint      o motivo, em "pede regra"; nulo nas outras
	 */
	public record Suggestion(String signature, Kind kind, Proposal proposal, List<Long> adopt, int sameCount,
			Long payeeId, String name, RuleHints.Hint hint) {
	}

	private RuleSuggestions() {
	}

	/** As sugestões de correção repetida e de nome parecido, sem olhar o "pede regra". */
	public static List<Suggestion> forTransaction(Transaction tx, Collection<Transaction> all, Classifier classifier,
			Set<String> dismissed) {
		return forTransaction(tx, all, classifier, dismissed, null);
	}

	/** Também o "pede regra" (ADR-0039), com a janela contada de {@code today}; sem {@code today}, não. */
	public static List<Suggestion> forTransaction(Transaction tx, Collection<Transaction> all, Classifier classifier,
			Set<String> dismissed, LocalDate today) {
		Optional<Entry> fact = Classifier.theFact(tx);
		if (fact.isEmpty() || (tx.source() != null && tx.source() != ClassificationSource.MANUAL)) {
			return List.of();
		}
		ReportedCounterparty reported = fact.get().counterparty();
		String key = reported == null ? null : CounterpartyNames.key(reported.name());
		if (key == null) {
			return List.of();
		}
		Optional<Payee> payee = classifier.payeeOf(tx);
		if (payee.filter(p -> p.id() != null).map(p -> classifier.hasRuleToOwnAccount(p.id())).orElse(false)) {
			return List.of();
		}
		Optional<Suggestion> found = repeated(tx, fact.get(), key, all, classifier, payee)
			.filter(s -> !dismissed.contains(s.signature()));
		if (found.isEmpty()) {
			found = similar(tx, fact.get(), key, all, classifier).filter(s -> !dismissed.contains(s.signature()));
		}
		if (found.isEmpty() && today != null) {
			found = needsRule(tx, fact.get(), all, classifier, payee, today, dismissed);
		}
		return found.map(List::of).orElse(List.of());
	}

	/**
	 * O favorecido pede regra (ADR-0039). A regra proposta: o valor desta transação na faixa de um grupo só (as
	 * classificadas dele na janela, por conta) dá favorecido + faixa → a conta do grupo, com o nome mais usado nele;
	 * senão, favorecido + o valor desta, com a conta e o nome vazios.
	 */
	private static Optional<Suggestion> needsRule(Transaction tx, Entry fact, Collection<Transaction> all,
			Classifier classifier, Optional<Payee> payee, LocalDate today, Set<String> dismissed) {
		String identity = classifier.identityOf(tx);
		Optional<RuleHints.Hint> hint = identity == null ? Optional.empty()
				: RuleHints.forIdentity(identity, all, classifier, today, dismissed);
		if (hint.isEmpty()) {
			return Optional.empty();
		}
		Proposal proposal = proposalFor(identity, fact.amount().abs(), all, classifier, today);
		return Optional.of(new Suggestion(hint.get().signature(), Kind.NEEDS_RULE, proposal, List.of(),
				hint.get().count(), payee.map(Payee::id).orElse(null), fact.counterparty().name().strip(),
				hint.get()));
	}

	/**
	 * A regra proposta para o favorecido {@code identity} a partir do valor {@code value} de uma transação dele
	 * (ADR-0039, item 3): o valor na faixa de um grupo só dá faixa → a conta do grupo, com o nome mais usado; senão, o
	 * próprio valor, sem conta nem nome.
	 */
	public static Proposal proposalFor(String identity, BigDecimal value, Collection<Transaction> all,
			Classifier classifier, LocalDate today) {
		Map<Long, List<Transaction>> groups = RuleHints.inWindow(all, today)
			.filter(other -> identity.equals(classifier.identityOf(other)) && accountOf(other) != null)
			.collect(Collectors.groupingBy(RuleSuggestions::accountOf));
		List<Map.Entry<Long, List<Transaction>>> holding = groups.entrySet()
			.stream()
			.filter(group -> {
				List<BigDecimal> values = group.getValue().stream().map(RuleHints::value).toList();
				return value.compareTo(Collections.min(values)) >= 0 && value.compareTo(Collections.max(values)) <= 0;
			})
			.toList();
		if (holding.size() == 1) {
			List<BigDecimal> values = holding.getFirst().getValue().stream().map(RuleHints::value).toList();
			return new Proposal(true, null, null, Money.of(Collections.min(values)), Money.of(Collections.max(values)),
					mostFrequentTitle(holding.getFirst().getValue()), holding.getFirst().getKey());
		}
		return new Proposal(true, null, null, value, value, null, null);
	}

	private static Optional<Suggestion> repeated(Transaction tx, Entry fact, String key, Collection<Transaction> all,
			Classifier classifier, Optional<Payee> payee) {
		boolean person = CounterpartyNames.isPerson(fact.counterparty().personType());
		List<Transaction> manual = all.stream()
			.filter(other -> other.source() == ClassificationSource.MANUAL && accountOf(other) != null)
			.filter(other -> Classifier.theFact(other).isPresent() && sameCounterparty(other, key, payee, classifier))
			.filter(other -> !person || other.facts().getFirst().amount().compareTo(fact.amount()) == 0)
			.toList();
		Long account = tx.source() == ClassificationSource.MANUAL ? accountOf(tx) : mostFrequent(manual);
		if (account == null) {
			return Optional.empty();
		}
		List<Transaction> same = manual.stream().filter(other -> account.equals(accountOf(other))).toList();
		if (same.size() < MIN_REPEATED) {
			return Optional.empty();
		}
		boolean alreadyGiven = classifier.matching(tx).stream()
					.filter(rule -> rule.then().counterAccountId() != null)
					.findFirst()
					.map(rule -> account.equals(rule.then().counterAccountId()))
					.orElse(false);
		if (alreadyGiven) {
			return Optional.empty();
		}
		Long payeeId = payee.map(Payee::id).orElse(null);
		String name = fact.counterparty().name().strip();
		if (!person) {
			return Optional.of(new Suggestion("REPEATED:" + key + ":" + account, Kind.REPEATED,
					new Proposal(true, null, null, null, null, null, account), List.of(), same.size(), payeeId, name, null));
		}
		BigDecimal value = fact.amount().abs();
		List<Long> adopt = same.stream().map(Transaction::id).filter(id -> !Objects.equals(id, tx.id())).toList();
		return Optional.of(new Suggestion("REPEATED:" + key + ":" + account + ":" + value.toPlainString(),
				Kind.REPEATED, new Proposal(true, null, null, value, value, mostFrequentTitle(same), account), adopt,
				same.size(), payeeId, name, null));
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

	private static Optional<Suggestion> similar(Transaction tx, Entry fact, String key, Collection<Transaction> all,
			Classifier classifier) {
		// nome de pessoa começar igual (BELTRANO ...) não diz nada
		if (key.length() < MIN_SIMILAR
				|| CounterpartyNames.isPerson(fact.counterparty().personType())) {
			return Optional.empty();
		}
		record Match(Payee payee, String text) {
		}
		PayeeIdentifier own = PayeeIdentifier.name(key);
		Set<Long> people = peopleAmong(all, classifier);
		Optional<Match> best = classifier.payees()
			.all()
			.stream()
			.filter(p -> categoryOf(classifier, p.id(), Direction.of(fact)).isPresent() && !people.contains(p.id())
					&& !p.identifiers().contains(own))
			.flatMap(p -> p.identifiers()
				.stream()
				.filter(identifier -> identifier.kind() == PayeeIdentifier.Kind.NAME)
				.map(identifier -> new Match(p, CounterpartyNames.commonStart(key, identifier.value()))))
			.filter(match -> match.text().length() >= MIN_SIMILAR)
			.max(Comparator.comparingInt(match -> match.text().length()));
		if (best.isEmpty()) {
			return Optional.empty();
		}
		Payee similar = best.get().payee();
		String text = best.get().text();
		long account = categoryOf(classifier, similar.id(), Direction.of(fact)).orElseThrow();
		if (tx.source() == ClassificationSource.MANUAL && !Objects.equals(accountOf(tx), account)) {
			return Optional.empty();
		}
		Rule rule = Rule.of(Rule.Conditions.builder()
			.counterparty(new TextMatch(TextMatch.Op.STARTS_WITH, text))
			.direction(Direction.of(fact))
			.build(), new Rule.Actions(similar.nickname(), account, false));
		List<Long> adopt = all.stream()
			.filter(other -> other.source() == ClassificationSource.MANUAL && !Objects.equals(other.id(), tx.id())
					&& Objects.equals(accountOf(other), account)
					&& Classifier.theFact(other).map(o -> rule.matches(o, null)).orElse(false))
			.map(Transaction::id)
			.toList();
		return Optional.of(new Suggestion("SIMILAR:" + key + ":" + text + ":" + account, Kind.SIMILAR,
				new Proposal(false, TextMatch.Op.STARTS_WITH, text, null, null, similar.nickname(), account), adopt, 0,
				similar.id(), fact.counterparty().name().strip(), null));
	}

	/** Os favorecidos com alguma transação cuja contraparte é pessoa (a fonte disse, ou não disse nada). */
	private static Set<Long> peopleAmong(Collection<Transaction> all, Classifier classifier) {
		return all.stream()
			.filter(other -> Classifier.theFact(other).map(f -> f.counterparty() != null
					&& CounterpartyNames.isPerson(f.counterparty().personType())).orElse(false))
			.flatMap(other -> classifier.payeeOf(other).stream())
			.map(Payee::id)
			.collect(Collectors.toSet());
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

	private static Long mostFrequent(List<Transaction> manual) {
		return manual.stream()
			.collect(Collectors.groupingBy(RuleSuggestions::accountOf, Collectors.counting()))
			.entrySet()
			.stream()
			.max(Map.Entry.<Long, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
			.map(Map.Entry::getKey)
			.orElse(null);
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
