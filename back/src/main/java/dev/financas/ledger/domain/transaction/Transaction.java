package dev.financas.ledger.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;

/**
 * Uma transação em partida dobrada (ADR-0014): dois ou mais lançamentos que **somam zero**, ao
 * menos um de fato, e as decisões (nome, anotação, extraordinário, quem classificou). O construtor
 * recusa o que não fecha; as operações devolvem uma nova instância, sempre equilibrada.
 *
 * Pendente é ter lançamento em "A classificar" (ADR-0014, item 4). As contrapartidas acompanham o
 * status dos fatos ({@link EntryStatus#ofCounters}).
 *
 * Dispara {@link ExpenseRecorded} quando passa a ser gasto confirmado (ADR-0045); a lista de eventos não conta no
 * {@code equals}.
 *
 * @param id     nulo enquanto não persistida
 * @param date   a data da operação (a da compra); cada lançamento tem a sua data na conta
 * @param source quem classificou; nulo enquanto nunca foi classificada
 * @param events os eventos disparados desde que nasceu ou foi lida; vazia por padrão
 */
public record Transaction(Long id, LocalDate date, List<Entry> entries, String title, String note,
		boolean extraordinary, ClassificationSource source, List<DomainEvent> events) implements Raises {

	public static final int MAX_TITLE_LENGTH = 60;

	public Transaction {
		events = events == null ? List.of() : List.copyOf(events);
		Objects.requireNonNull(date, "date must not be null");
		entries = List.copyOf(entries);
		if (entries.size() < 2) {
			throw new IllegalArgumentException("Uma transação tem pelo menos dois lançamentos");
		}
		if (entries.stream().noneMatch(Entry::isFact)) {
			throw new IllegalArgumentException("Uma transação tem pelo menos um lançamento de fato");
		}
		BigDecimal sum = sum(entries);
		if (sum.signum() != 0) {
			throw new IllegalArgumentException("A transação não fecha: os lançamentos somam " + sum.toPlainString());
		}
		EntryStatus counterStatus = counterStatusOf(entries);
		if (entries.stream().anyMatch(entry -> entry.isCounter() && entry.status() != counterStatus)) {
			throw new IllegalArgumentException("A contrapartida tem de acompanhar o status dos lançamentos de fato");
		}
		Set<Long> ids = new HashSet<>();
		for (Entry entry : entries) {
			if (entry.id() != null && !ids.add(entry.id())) {
				throw new IllegalArgumentException("Lançamento " + entry.id() + " repetido na transação");
			}
		}
		title = clean(title);
		if (title != null && title.length() > MAX_TITLE_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + MAX_TITLE_LENGTH + " caracteres");
		}
		note = clean(note);
	}

	/** Sem eventos. */
	public Transaction(Long id, LocalDate date, List<Entry> entries, String title, String note,
			boolean extraordinary, ClassificationSource source) {
		this(id, date, entries, title, note, extraordinary, source, List.of());
	}

	/** O que a transação é, sem os eventos: eles são o que aconteceu com ela, não o que ela é. */
	@Override
	public boolean equals(Object other) {
		return other instanceof Transaction that && Objects.equals(id, that.id) && date.equals(that.date)
				&& entries.equals(that.entries) && Objects.equals(title, that.title) && Objects.equals(note, that.note)
				&& extraordinary == that.extraordinary && source == that.source;
	}

	@Override
	public int hashCode() {
		return Objects.hash(id, date, entries, title, note, extraordinary, source);
	}

	/** Transação nova: o lançamento de fato contra "A classificar", sem decisões. */
	public static Transaction pending(LocalDate date, Entry fact, Account suspense) {
		requireSuspense(suspense);
		if (!fact.isFact()) {
			throw new IllegalArgumentException("Uma transação nova começa por um lançamento de fato");
		}
		Entry counter = Entry.counter(suspense.ref(), fact.amount().negate(), date,
				EntryStatus.ofCounters(List.of(fact.status())));
		Transaction created = new Transaction(null, date, List.of(fact, counter), null, null, false, null);
		Transaction raised = created.isConfirmedExpense() ? created.withEvent(created.expenseRecorded()) : created;
		return raised.withDocumentEvents(Set.of());
	}

	public List<Entry> facts() {
		return entries.stream().filter(Entry::isFact).toList();
	}

	public List<Entry> counters() {
		return entries.stream().filter(Entry::isCounter).toList();
	}

	/** A soma dos lançamentos de fato: o que as contrapartidas equilibram. */
	public BigDecimal factsTotal() {
		return sum(facts());
	}

	/** Pendente de classificação: tem lançamento em "A classificar". */
	public boolean isPending() {
		return entries.stream().anyMatch(Transaction::isSuspense);
	}

	/** Ainda não efetivada no banco: algum fato está pendente na fonte (ADR-0014, item 10). */
	public boolean isProvisional() {
		return facts().stream().anyMatch(fact -> fact.status() == EntryStatus.PENDING);
	}

	/**
	 * As partes da transação e a natureza de cada uma (gasto, receita, transferência…), derivadas
	 * das classes das contas (ADR-0014, item 5). Lançamento removido não entra em análise.
	 */
	public List<NaturePart> natures() {
		List<Entry> counted = entries.stream().filter(entry -> entry.status() != EntryStatus.REMOVED).toList();
		return NatureRules.partsOf(counted.stream().filter(Entry::isFact).toList(),
				counted.stream().filter(Entry::isCounter).toList());
	}

	public Transaction withId(Long newId) {
		return new Transaction(newId, date, entries, title, note, extraordinary, source, events);
	}

	public Transaction withTitle(String newTitle) {
		return new Transaction(id, date, entries, newTitle, note, extraordinary, source, events);
	}

	public Transaction withNote(String newNote) {
		return new Transaction(id, date, entries, title, newNote, extraordinary, source, events);
	}

	public Transaction withExtraordinary(boolean newExtraordinary) {
		return new Transaction(id, date, entries, title, note, newExtraordinary, source, events);
	}

	/**
	 * Classifica: troca todas as contrapartidas (a de "A classificar" ou as atuais) por uma só, na
	 * conta {@code contra}. Classificação {@code MANUAL} só é trocada por outra {@code MANUAL}.
	 *
	 * A categoria arquivada não recebe classificação nova, mas a transação que já está toda nela
	 * continua lá (arquivar não muda o passado): reclassificar nela só troca quem classificou.
	 */
	public Transaction classify(Account contra, ClassificationSource newSource) {
		requireClassifiable(newSource);
		if (!(contra.archived() && isEntirelyIn(contra))) {
			requireCounterAccount(contra);
		}
		Entry counter = Entry.counter(contra.ref(), factsTotal().negate(), date, counterStatusOf(entries));
		return withCounters(List.of(counter), newSource);
	}

	/** Divide: várias contrapartidas, que juntas equilibram os fatos. */
	public Transaction split(List<Allocation> allocations, ClassificationSource newSource) {
		requireClassifiable(newSource);
		if (allocations.isEmpty()) {
			throw new IllegalArgumentException("A divisão precisa de pelo menos uma parte");
		}
		Set<Long> accounts = new HashSet<>();
		List<Entry> counters = new ArrayList<>();
		for (Allocation allocation : allocations) {
			requireCounterAccount(allocation.account());
			if (!accounts.add(allocation.account().id())) {
				throw new IllegalArgumentException("\"" + allocation.account().name() + "\" aparece duas vezes na divisão");
			}
			counters.add(Entry.counter(allocation.account().ref(), allocation.amount(), date, counterStatusOf(entries)));
		}
		BigDecimal expected = factsTotal().negate();
		BigDecimal total = sum(counters);
		if (total.compareTo(expected) != 0) {
			throw new IllegalArgumentException(
					"A divisão soma " + total.toPlainString() + " e deveria somar " + expected.toPlainString());
		}
		return withCounters(counters, newSource);
	}

	/**
	 * Volta a pendente (ADR-0012): a classificação do app ({@code RULE} ou {@code AUTO}) que perdeu
	 * o motivo. As contrapartidas viram uma só, em "A classificar", e o extraordinário (que vinha da
	 * regra) sai; nome e anotação ficam.
	 *
	 * @throws IllegalStateException se a classificação é manual, se já está pendente ou se os fatos
	 *                               se anulam
	 */
	public Transaction unclassify(Account suspense) {
		requireSuspense(suspense);
		if (source == ClassificationSource.MANUAL) {
			throw new IllegalStateException("Classificação manual não volta a pendente sozinha");
		}
		if (isPending()) {
			throw new IllegalStateException("A transação já está pendente");
		}
		return backToSuspense(suspense);
	}

	/**
	 * O usuário devolve a classificação ao app (passar a seguir uma regra, ADR-0012, item 5): volta a
	 * pendente, inclusive se era manual, para o cadastro decidir. A pendente fica como está.
	 *
	 * @throws IllegalStateException se os fatos se anulam
	 */
	public Transaction release(Account suspense) {
		requireSuspense(suspense);
		return isPending() ? this : backToSuspense(suspense);
	}

	private Transaction backToSuspense(Account suspense) {
		if (factsTotal().signum() == 0) {
			throw new IllegalStateException("Os lançamentos de fato se anulam: não há o que classificar");
		}
		Entry counter = Entry.counter(suspense.ref(), factsTotal().negate(), date, counterStatusOf(entries));
		return raising(new Transaction(id, date, concat(facts(), List.of(counter)), title, note, false, null, events));
	}

	/**
	 * Junta com {@code other} numa transação só (transferência, estorno, pagamento de fatura,
	 * ADR-0014, item 6): ficam os fatos das duas e as contrapartidas que não são "A classificar".
	 * A data é a menor; as decisões são as desta, completadas pelas da outra.
	 *
	 * A classificação do app ({@code RULE}, {@code AUTO}) cede à junção, como "A classificar": a
	 * entrada que o automático pôs em Receitas junta com a saída que a transferiu. A manual fica.
	 *
	 * Um fato substitui a contrapartida de mesma conta e mesmo valor, que é o mesmo movimento visto pelo
	 * outro lado: a transferência para a sua poupança, classificada antes de o lado da poupança chegar
	 * pela fonte, junta com ele sem contar o dinheiro duas vezes. Se o resto não fecha (o outro lado
	 * foi classificado à mão como outra coisa), a junção é recusada.
	 *
	 * @throws IllegalArgumentException se o que fica não soma zero
	 */
	public Transaction join(Transaction other, ClassificationSource newSource) {
		Objects.requireNonNull(newSource, "source must not be null");
		// a mesma instância, antes de ter id, também é ela mesma
		@SuppressWarnings("ReferenceEquality")
		boolean itself = other == this;
		if (itself || (id != null && id.equals(other.id))) {
			throw new IllegalArgumentException("Uma transação não se junta com ela mesma");
		}
		List<Entry> kept = new ArrayList<>();
		for (Transaction side : List.of(this, other)) {
			for (Entry entry : side.entries) {
				if (entry.isFact() || (!isSuspense(entry) && !side.classifiedByTheApp())) {
					kept.add(entry);
				}
			}
		}
		kept = withFactsReplacingCounters(kept);
		BigDecimal sum = sum(kept);
		if (sum.signum() != 0) {
			throw new IllegalArgumentException("As transações não se anulam: juntas somam " + sum.toPlainString());
		}
		LocalDate joinedDate = date.isAfter(other.date) ? other.date : date;
		return raising(new Transaction(id, joinedDate, withCounterStatus(kept), title != null ? title : other.title,
				note != null ? note : other.note, extraordinary || other.extraordinary, newSource, events));
	}

	/**
	 * Desfaz a junção: cada lançamento de fato volta a ser uma transação contra "A classificar",
	 * datada pelo próprio lançamento e sem decisões. A primeira mantém o id desta.
	 */
	public List<Transaction> separate(Account suspense) {
		requireSuspense(suspense);
		List<Entry> facts = facts();
		if (facts.size() < 2) {
			throw new IllegalStateException("Só se separa uma transação com dois ou mais lançamentos de fato");
		}
		List<Transaction> parts = new ArrayList<>();
		for (Entry fact : facts) {
			Transaction part = pending(fact.postedOn(), fact, suspense);
			parts.add(parts.isEmpty() ? part.withId(id) : part);
		}
		return parts;
	}

	/**
	 * Revisão de um fato vinda da fonte (valor, data, status, descrição): as decisões ficam. Se o
	 * valor muda e há uma contrapartida só, ela acompanha (e sai, se zerar); sem contrapartida ou
	 * com várias, a diferença vai para "A classificar" e a transação volta a ser pendente.
	 */
	public Transaction reviseFact(long entryId, Entry revised, Account suspense) {
		requireSuspense(suspense);
		Entry old = entries.stream()
			.filter(entry -> Objects.equals(entry.id(), entryId))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Lançamento " + entryId + " não está nesta transação"));
		if (!old.isFact() || !revised.isFact()) {
			throw new IllegalArgumentException("Só um lançamento de fato é revisado, e por outro fato");
		}
		if (revised.account().id() != old.account().id()) {
			throw new IllegalArgumentException("A revisão não muda a conta do lançamento");
		}
		List<Entry> facts = new ArrayList<>();
		for (Entry fact : facts()) {
			facts.add(Objects.equals(fact.id(), entryId) ? revised.withId(entryId) : fact);
		}
		BigDecimal delta = revised.amount().subtract(old.amount());
		List<Entry> counters = new ArrayList<>(counters());
		if (delta.signum() != 0) {
			int target = counters.size() == 1 ? 0 : indexOfSuspense(counters);
			if (target < 0) {
				counters.add(Entry.counter(suspense.ref(), delta.negate(), date, EntryStatus.POSTED));
			}
			else {
				BigDecimal amount = counters.get(target).amount().subtract(delta);
				if (amount.signum() == 0) {
					counters.remove(target);
				}
				else {
					counters.set(target, counters.get(target).withAmount(amount));
				}
			}
		}
		return raising(new Transaction(id, date, withCounterStatus(concat(facts, counters)), title, note, extraordinary, source,
				events));
	}

	/**
	 * A transação com os fatos como {@code current} os dá (pelo id do lançamento), cada diferença
	 * aplicada como {@link #reviseFact}: as decisões ficam. Desfazer uma decisão depois de a fonte
	 * revisar o fato leva de volta só a decisão (ADR-0014: fato e decisão não se misturam). O fato que
	 * {@code current} não dá fica como está; a mesma instância se nenhum muda.
	 */
	public Transaction withFactsAsIn(Function<Long, Optional<Entry>> current, Account suspense) {
		Transaction result = this;
		for (Entry fact : facts()) {
			if (fact.id() == null) {
				continue;
			}
			Optional<Entry> now = current.apply(fact.id());
			if (now.isPresent() && !now.get().equals(fact)) {
				result = result.reviseFact(fact.id(), now.get(), suspense);
			}
		}
		return result;
	}

	/**
	 * Igual a {@code other}, a não ser pelos ids das contrapartidas. A revisão da fonte que cancela a
	 * contrapartida de suspense a apaga, e a revisão que a traz de volta a cria sem id (o Livro lhe dá outro
	 * ao gravar): é o mesmo estado, e não uma decisão mudada.
	 */
	public boolean equalsIgnoringCounterIds(Transaction other) {
		if (other == null || !Objects.equals(id, other.id) || !Objects.equals(date, other.date)
				|| !Objects.equals(title, other.title) || !Objects.equals(note, other.note)
				|| extraordinary != other.extraordinary || source != other.source || !facts().equals(other.facts())) {
			return false;
		}
		// as contrapartidas sem ordem (a recriada vai para o fim da lista) e sem id
		List<Entry> remaining = new ArrayList<>(counters().stream().map(e -> e.withId(null)).toList());
		for (Entry counter : other.counters()) {
			if (!remaining.remove(counter.withId(null))) {
				return false;
			}
		}
		return remaining.isEmpty();
	}

	/** Sem as contrapartidas que um fato da mesma conta e do mesmo valor substitui. */
	private static List<Entry> withFactsReplacingCounters(List<Entry> entries) {
		List<Entry> result = new ArrayList<>(entries);
		for (Entry fact : entries.stream().filter(Entry::isFact).toList()) {
			result.stream()
				.filter(entry -> entry.isCounter() && entry.account().id() == fact.account().id()
						&& entry.amount().compareTo(fact.amount()) == 0)
				.findFirst()
				.ifPresent(result::remove);
		}
		return result;
	}

	/**
	 * É gasto com o fato confirmado (ADR-0045): alguma parte é {@link Nature#EXPENSE}, ou a contrapartida em "A classificar"
	 * cresce no positivo como a despesa (a saída que nenhuma regra classificou), e há um só fato não removido, confirmado.
	 * A entrada pendente (receita, estorno) não conta.
	 */
	public boolean isConfirmedExpense() {
		List<Entry> live = facts().stream().filter(fact -> fact.status() != EntryStatus.REMOVED).toList();
		if (live.size() != 1 || live.getFirst().status() != EntryStatus.POSTED) {
			return false;
		}
		return natures().stream().anyMatch(part -> part.nature() == Nature.EXPENSE) || counters().stream()
			.anyMatch(counter -> counter.status() != EntryStatus.REMOVED && isSuspense(counter)
					&& counter.amount().signum() > 0);
	}

	/** O valor do fato único de {@link #isConfirmedExpense()}, positivo. */
	public BigDecimal expenseAmount() {
		return facts().stream().filter(fact -> fact.status() != EntryStatus.REMOVED).findFirst().orElseThrow()
			.amount().abs();
	}

	private ExpenseRecorded expenseRecorded() {
		return new ExpenseRecorded(id, date, expenseAmount());
	}

	private Transaction withEvent(DomainEvent event) {
		List<DomainEvent> all = new ArrayList<>(events);
		all.add(event);
		return new Transaction(id, date, entries, title, note, extraordinary, source, all);
	}

	/**
	 * {@code next} é o que esta transação virou; se ela passou de "não é gasto" a "é gasto", leva o evento, e cada CNPJ
	 * completo que os fatos dela não tinham também.
	 */
	private Transaction raising(Transaction next) {
		Transaction raised = !isConfirmedExpense() && next.isConfirmedExpense() ? next.withEvent(next.expenseRecorded())
				: next;
		return raised.withDocumentEvents(counterpartyCnpjs());
	}

	/** Os CNPJs completos que as contrapartes dos fatos não removidos informam. */
	private Set<String> counterpartyCnpjs() {
		Set<String> cnpjs = new TreeSet<>();
		for (Entry fact : facts()) {
			ReportedCounterparty counterparty = fact.counterparty();
			String cnpj = fact.status() == EntryStatus.REMOVED || counterparty == null ? null
					: ReportedCounterparty.completeCnpj(counterparty.document());
			if (cnpj != null) {
				cnpjs.add(cnpj);
			}
		}
		return cnpjs;
	}

	/** Com um {@link CounterpartyDocumentReported} para cada CNPJ dos fatos que não está em {@code known}. */
	private Transaction withDocumentEvents(Set<String> known) {
		Transaction result = this;
		Set<String> raised = new HashSet<>(known);
		events.stream().filter(CounterpartyDocumentReported.class::isInstance)
			.forEach(event -> raised.add(((CounterpartyDocumentReported) event).cnpj()));
		for (String cnpj : counterpartyCnpjs()) {
			if (raised.add(cnpj)) {
				result = result.withEvent(new CounterpartyDocumentReported(id, cnpj));
			}
		}
		return result;
	}

	private boolean classifiedByTheApp() {
		return source == ClassificationSource.RULE || source == ClassificationSource.AUTO;
	}

	private Transaction withCounters(List<Entry> counters, ClassificationSource newSource) {
		return raising(new Transaction(id, date, concat(facts(), counters), title, note, extraordinary, newSource, events));
	}

	private void requireClassifiable(ClassificationSource newSource) {
		Objects.requireNonNull(newSource, "source must not be null");
		if (source == ClassificationSource.MANUAL && newSource != ClassificationSource.MANUAL) {
			throw new IllegalStateException("Classificação manual não é sobrescrita por regra nem pelo automático");
		}
		if (factsTotal().signum() == 0) {
			throw new IllegalStateException("Os lançamentos de fato se anulam: não há o que classificar");
		}
	}

	/** Todas as contrapartidas (uma só) já estão na conta. */
	private boolean isEntirelyIn(Account account) {
		List<Entry> counters = counters();
		return counters.size() == 1 && Objects.equals(counters.getFirst().account().id(), account.id());
	}

	private void requireCounterAccount(Account account) {
		if (account.isSystem(SystemAccount.SUSPENSE)) {
			throw new IllegalArgumentException("\"" + account.name() + "\" não é uma classificação");
		}
		if (account.archived()) {
			throw new IllegalStateException("\"" + account.name() + "\" está arquivada");
		}
		Entry.requireAccepts(account, date);
		if (facts().stream().anyMatch(fact -> Objects.equals(fact.account().id(), account.id()))) {
			throw new IllegalArgumentException("A contrapartida não pode ser a conta do próprio lançamento");
		}
	}

	private static void requireSuspense(Account account) {
		account.requireSystem(SystemAccount.SUSPENSE);
	}

	private static boolean isSuspense(Entry entry) {
		return entry.account().isSystem(SystemAccount.SUSPENSE);
	}

	private static int indexOfSuspense(List<Entry> counters) {
		for (int i = 0; i < counters.size(); i++) {
			if (isSuspense(counters.get(i))) {
				return i;
			}
		}
		return -1;
	}

	/** Os lançamentos com as contrapartidas no status que os fatos pedem. */
	private static List<Entry> withCounterStatus(List<Entry> entries) {
		EntryStatus status = counterStatusOf(entries);
		return entries.stream().map(entry -> entry.isCounter() ? entry.withStatus(status) : entry).toList();
	}

	private static EntryStatus counterStatusOf(List<Entry> entries) {
		return EntryStatus.ofCounters(entries.stream().filter(Entry::isFact).map(Entry::status).toList());
	}

	private static BigDecimal sum(Collection<Entry> entries) {
		return entries.stream().map(Entry::amount).reduce(Money.ZERO, BigDecimal::add);
	}

	private static List<Entry> concat(List<Entry> first, List<Entry> second) {
		List<Entry> all = new ArrayList<>(first);
		all.addAll(second);
		return all;
	}

	private static String clean(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}
}
