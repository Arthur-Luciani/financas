package dev.financas.classification.domain.guess;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNames;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O palpite da revisão (#262): até {@value #MAX} categorias para uma pendente, cada uma com o motivo, só com
 * o que o Cofre já tem. Contam as já classificadas com um fato só e uma contrapartida, na mesma direção
 * (saída ou entrada):
 *
 * <ul>
 * <li><b>O favorecido</b> ({@link Basis#PAYEE}): para onde foram as dele, a conta mais usada primeiro (no
 * empate, a da mais recente).</li>
 * <li><b>Nome parecido</b> ({@link Basis#SIMILAR}): os outros favorecidos cujo nome começa igual, com pelo
 * menos {@value #MIN_SIMILAR} letras em comum, cada um votando na conta mais usada dele. Pessoa não tem nome
 * parecido, e o favorecido com regra para uma conta sua (transferência) não vota.</li>
 * <li><b>O mesmo ramo</b> ({@link Basis#ACTIVITY}, ADR-0041): os outros favorecidos cujo CNAE principal tem a
 * mesma classe (5 primeiros dígitos) que o do favorecido da pendente, votando como no nome parecido. Sem
 * CNPJ, ou sem a consulta guardada, não há ramo, nem para votar nem para receber o palpite.</li>
 * </ul>
 *
 * Primeiro as do favorecido, depois as de ramo, depois as de nome parecido, sem repetir conta e só com contas que ainda servem
 * de contrapartida; nenhuma sem base. Monta-se uma vez para a fila inteira ({@link #of}), com os grupos já contados
 * ({@link Tally}): o banco agrega o histórico, e só os grupos chegam aqui.
 *
 * <p>
 * Heurística: o palpite de categoria da revisão (docs/heuristicas.md).
 */
public final class CategoryGuesses {

	/** Quantos palpites, no máximo: o destaque e duas alternativas. */
	public static final int MAX = 3;

	/** O começo comum precisa ter pelo menos isto para "nome parecido" (o mesmo das sugestões de regra). */
	public static final int MIN_SIMILAR = 5;

	/** Quantos nomes de exemplo o "nome parecido" leva. */
	public static final int MAX_EXAMPLES = 2;

	public enum Basis {
		PAYEE, ACTIVITY, SIMILAR
	}

	/**
	 * Um palpite.
	 *
	 * @param count    {@link Basis#PAYEE}: quantas do favorecido foram para a conta; {@link Basis#SIMILAR} e
	 *                 {@link Basis#ACTIVITY}: quantos favorecidos de nome parecido (ou do mesmo ramo) estão nela
	 * @param total    {@link Basis#PAYEE}: quantas do favorecido já foram classificadas; {@link Basis#SIMILAR} e
	 *                 {@link Basis#ACTIVITY}: quantos favorecidos votaram
	 * @param examples {@link Basis#SIMILAR} e {@link Basis#ACTIVITY}: os nomes de até {@value #MAX_EXAMPLES} dos votantes que estão na
	 *                 conta, em ordem alfabética; vazio em {@link Basis#PAYEE}
	 */
	public record Guess(long accountId, Basis basis, int count, int total, List<String> examples) {

		public Guess {
			examples = List.copyOf(examples);
		}
	}

	/** Quem está do outro lado numa direção: as contas para onde foram as dele. */
	private static final class Group {

		final Set<String> keys = new LinkedHashSet<>();

		String name;

		boolean person;

		boolean ownAccount;

		/** A classe do CNAE principal do favorecido; nula sem CNPJ consultado. */
		String activity;

		final Map<Long, Integer> counts = new HashMap<>();

		final Map<Long, LocalDate> latest = new HashMap<>();

		int size;

		private List<Long> ranked;

		void add(long accountId, int count, LocalDate date, boolean personHere) {
			counts.merge(accountId, count, Integer::sum);
			latest.merge(accountId, date, (a, b) -> a.isAfter(b) ? a : b);
			// basta uma dizer que é pessoa: não depende da ordem das transações
			person |= personHere;
			size += count;
		}

		/** As contas, a mais usada primeiro; no empate, a da mais recente, depois a de menor id. */
		List<Long> ranked() {
			if (ranked == null) {
				ranked = rank();
			}
			return ranked;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Group that && size == that.size && person == that.person
					&& ownAccount == that.ownAccount && Objects.equals(name, that.name)
					&& Objects.equals(activity, that.activity) && keys.equals(that.keys) && counts.equals(that.counts)
					&& latest.equals(that.latest);
		}

		@Override
		public int hashCode() {
			return Objects.hash(keys, name, person, ownAccount, activity, counts, latest, size);
		}

		private List<Long> rank() {
			return counts.keySet()
				.stream()
				.sorted(Comparator.<Long>comparingInt(counts::get)
					.reversed()
					.thenComparing(latest::get, Comparator.reverseOrder())
					.thenComparing(Comparator.naturalOrder()))
				.toList();
		}
	}

	private record Identity(String who, Direction direction) {
	}

	private final Classifier classifier;

	private final Map<Identity, Group> groups;

	private final Map<String, String> classByCnpj;

	private CategoryGuesses(Classifier classifier, Map<Identity, Group> groups, Map<String, String> classByCnpj) {
		this.classifier = classifier;
		this.groups = groups;
		this.classByCnpj = classByCnpj;
	}

	/**
	 * Um grupo já contado (#558, etapa 3): as classificadas com um fato só e uma contrapartida, da mesma contraparte
	 * informada, na mesma direção e na mesma conta. É o que o banco agrega; a identidade (o favorecido) o
	 * classificador tira da contraparte, que é a mesma em todas as do grupo.
	 *
	 * @param counterparty a contraparte informada no fato; nula se ele não informa
	 * @param accountId    a conta da contrapartida
	 * @param count        quantas
	 * @param latest       a data da mais recente
	 */
	public record Tally(ReportedCounterparty counterparty, Direction direction, long accountId, int count,
			LocalDate latest) {

		public Tally {
			Objects.requireNonNull(direction, "direction must not be null");
			Objects.requireNonNull(latest, "latest must not be null");
			if (count < 1) {
				throw new IllegalArgumentException("O grupo tem pelo menos uma transação");
			}
		}

		Tally plus(Tally other) {
			return new Tally(counterparty, direction, accountId, count + other.count,
					latest.isAfter(other.latest) ? latest : other.latest);
		}
	}

	/**
	 * Os grupos das transações, contados em Java: a referência do que o banco agrega. Na ordem da primeira transação
	 * de cada grupo (pela data e pelo id), que é a ordem em que {@link #of} os quer.
	 */
	public static List<Tally> tallies(Collection<Transaction> transactions) {
		record Key(ReportedCounterparty counterparty, Direction direction, long accountId) {
		}
		Map<Key, Tally> found = new LinkedHashMap<>();
		transactions.stream()
			.sorted(Comparator.comparing(Transaction::date).thenComparing(Transaction::id))
			.forEach(tx -> {
				Optional<Entry> fact = Classifier.theFact(tx);
				if (tx.isPending() || tx.counters().size() != 1 || fact.isEmpty()) {
					return;
				}
				Tally one = new Tally(fact.get().counterparty(), Direction.of(fact.get()),
						tx.counters().getFirst().account().id(), 1, tx.date());
				found.merge(new Key(one.counterparty(), one.direction(), one.accountId()), one, Tally::plus);
			});
		return List.copyOf(found.values());
	}

	/** O índice dos grupos já contados, na ordem da primeira transação de cada um ({@link #tallies}). */
	public static CategoryGuesses of(Classifier classifier, List<Tally> tallies) {
		return of(classifier, tallies, Map.of());
	}

	/**
	 * O índice dos grupos já contados, com o ramo dos CNPJs consultados.
	 *
	 * @param tallies     na ordem da primeira transação de cada um ({@link #tallies}): a primeira de cada favorecido
	 *                    dá o nome dele
	 * @param classByCnpj a classe do CNAE principal (5 dígitos) por CNPJ completo; só os consultados
	 */
	public static CategoryGuesses of(Classifier classifier, List<Tally> tallies, Map<String, String> classByCnpj) {
		Map<Identity, Group> groups = new LinkedHashMap<>();
		for (Tally tally : tallies) {
			String who = classifier.identityOf(tally.counterparty());
			if (who == null) {
				continue;
			}
			Group group = groups.computeIfAbsent(new Identity(who, tally.direction()),
					identity -> describe(new Group(), classifier, tally.counterparty(), classByCnpj));
			group.add(tally.accountId(), tally.count(), tally.latest(),
					CounterpartyNames.isPerson(tally.counterparty().personType()));
		}
		return new CategoryGuesses(classifier, groups, classByCnpj);
	}

	private static Group describe(Group group, Classifier classifier, ReportedCounterparty reported,
			Map<String, String> classByCnpj) {
		Optional<Payee> payee = classifier.payeeOf(reported);
		if (payee.isPresent()) {
			payee.get()
				.identifiers()
				.stream()
				.filter(identifier -> identifier.kind() == PayeeIdentifier.Kind.NAME)
				.forEach(identifier -> group.keys.add(identifier.value()));
			group.name = DisplayNames.of(classifier.payeeNameOf(reported).map(PayeeNames.Shown::name).orElseGet(() -> payee.get().label()));
			group.ownAccount = classifier.hasRuleToOwnAccount(payee.get().id());
			group.activity = activityOf(payee.get(), classByCnpj);
		}
		else {
			group.keys.add(CounterpartyNames.key(reported.name()));
			group.name = DisplayNames.of(reported.name().strip());
		}
		return group;
	}

	/** A classe do primeiro CNPJ do favorecido que foi consultado; nula sem ela. */
	private static String activityOf(Payee payee, Map<String, String> classByCnpj) {
		return payee.identifiers()
			.stream()
			.sorted()
			.filter(identifier -> identifier.companyBase().isPresent())
			.map(identifier -> classByCnpj.get(identifier.value()))
			.filter(cls -> cls != null && !cls.isEmpty())
			.findFirst()
			.orElse(null);
	}

	/** Os palpites para a transação; nenhum sem base (ou se ela não tem um fato só). */
	public List<Guess> forTransaction(Transaction tx) {
		Optional<Entry> fact = Classifier.theFact(tx);
		String who = fact.isEmpty() ? null : classifier.identityOf(tx);
		if (who == null) {
			return List.of();
		}
		Direction direction = Direction.of(fact.get());
		List<Guess> found = new ArrayList<>();
		Group own = groups.get(new Identity(who, direction));
		if (own != null) {
			own.ranked()
				.forEach(account -> found.add(new Guess(account, Basis.PAYEE, own.counts.get(account), own.size, List.of())));
		}
		found.addAll(sameActivity(tx, who, direction));
		found.addAll(similar(tx, fact.get(), who, direction));
		Set<Long> seen = new LinkedHashSet<>();
		return found.stream()
			.filter(guess -> classifier.canCounter(guess.accountId(), tx) && seen.add(guess.accountId()))
			.limit(MAX)
			.toList();
	}

	private List<Guess> similar(Transaction tx, Entry fact, String who, Direction direction) {
		ReportedCounterparty reported = fact.counterparty();
		String key = reported == null ? null : CounterpartyNames.key(reported.name());
		if (key == null || key.length() < MIN_SIMILAR || CounterpartyNames.isPerson(reported.personType())) {
			return List.of();
		}
		record Vote(long accountId, Group group) {
		}
		List<Vote> votes = groups.entrySet()
			.stream()
			.filter(entry -> entry.getKey().direction() == direction && !entry.getKey().who().equals(who))
			.map(Map.Entry::getValue)
			.filter(group -> !group.ownAccount && !group.person && group.keys.stream()
				.anyMatch(other -> CounterpartyNames.commonStart(key, other).length() >= MIN_SIMILAR))
			.map(group -> new Vote(group.ranked().stream()
				.filter(account -> classifier.canCounter(account, tx))
				.findFirst()
				.orElse(-1L), group))
			.filter(vote -> vote.accountId() >= 0)
			.toList();
		return tally(votes.stream().map(Vote::group).toList(), votes.stream().map(Vote::accountId).toList(), Basis.SIMILAR);
	}

	private List<Guess> sameActivity(Transaction tx, String who, Direction direction) {
		Optional<Payee> payee = classifier.payeeOf(tx);
		String activity = payee.map(found -> activityOf(found, classByCnpj)).orElse(null);
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		if (activity == null || reported == null || CounterpartyNames.isPerson(reported.personType())) {
			return List.of();
		}
		List<Group> voters = new ArrayList<>();
		List<Long> accounts = new ArrayList<>();
		for (Map.Entry<Identity, Group> entry : groups.entrySet()) {
			Group group = entry.getValue();
			if (entry.getKey().direction() != direction || entry.getKey().who().equals(who) || group.ownAccount
					|| group.person || !activity.equals(group.activity)) {
				continue;
			}
			group.ranked().stream().filter(account -> classifier.canCounter(account, tx)).findFirst().ifPresent(account -> {
				voters.add(group);
				accounts.add(account);
			});
		}
		return tally(voters, accounts, Basis.ACTIVITY);
	}

	/** Conta os votos por conta: mais favorecidos primeiro, depois mais transações, depois o menor id. */
	private static List<Guess> tally(List<Group> voters, List<Long> accounts, Basis basis) {
		Map<Long, List<Group>> byAccount = new LinkedHashMap<>();
		for (int i = 0; i < voters.size(); i++) {
			byAccount.computeIfAbsent(accounts.get(i), account -> new ArrayList<>()).add(voters.get(i));
		}
		int total = voters.size();
		return byAccount.entrySet()
			.stream()
			.sorted(Comparator.<Map.Entry<Long, List<Group>>>comparingInt(entry -> entry.getValue().size())
				.reversed()
				.thenComparing(entry -> entry.getValue().stream().mapToInt(group -> group.counts.get(entry.getKey())).sum(),
						Comparator.reverseOrder())
				.thenComparing(Map.Entry::getKey))
			.map(entry -> new Guess(entry.getKey(), basis, entry.getValue().size(), total,
					entry.getValue().stream().map(group -> group.name).sorted(String.CASE_INSENSITIVE_ORDER).limit(MAX_EXAMPLES).toList()))
			.toList();
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof CategoryGuesses that && classifier.equals(that.classifier) && groups.equals(that.groups)
				&& classByCnpj.equals(that.classByCnpj);
	}

	@Override
	public int hashCode() {
		return Objects.hash(classifier, groups, classByCnpj);
	}
}
