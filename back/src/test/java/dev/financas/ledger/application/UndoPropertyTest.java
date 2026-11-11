package dev.financas.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;

import dev.financas.boot.support.PropertyContext;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.review.ReviewMarkRepository;
import dev.financas.classification.application.review.ReviewUseCase;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.Recorded;
import dev.financas.history.application.UndoChangeSetUseCase;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.transaction.ClassifyTransactionUseCase;
import dev.financas.ledger.application.transaction.EditTransactionUseCase;
import dev.financas.ledger.application.transaction.JoinTransactionsUseCase;
import dev.financas.ledger.application.transaction.RecordTransactionUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Desfazer volta ao estado anterior (ADR-0015, item 3), pela aplicação: para sequências aleatórias
 * de lançar, classificar, dividir, juntar, separar, editar e mexer no cadastro (criar, editar e excluir
 * regra, categoria padrão pela correção), depois de cada alteração, desfazê-la deixa
 * as transações exatamente como antes (inclusive os ids dos lançamentos) e desfazer o desfazer as
 * deixa como depois. Toda transação lida do banco passa pelo construtor, que recusa o que não soma
 * zero. O desfazer só restaura a fotografia, sem reaplicar o cadastro (ADR-0033, item 3): por isso volta
 * exatamente ao antes também quando a alteração mexeu no cadastro.
 *
 * Um contexto e um banco para a classe toda (cada tentativa acrescenta ao que as anteriores
 * gravaram); os comandos chamam os casos de uso direto, sem HTTP, para caber muitas tentativas.
 */
class UndoPropertyTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 1);

	private static PropertyContext context;

	private static List<Long> tracked;

	private static List<Long> categories;

	@BeforeContainer
	static void start() throws Exception {
		context = PropertyContext.start();
		seed();
	}

	/** As contas acompanhadas e as categorias do contexto atual. */
	private static void seed() {
		CreateAccountUseCase create = context.bean(CreateAccountUseCase.class);
		tracked = List.of(account(create, "Corrente", AccountType.CHECKING, null),
				account(create, "Poupança", AccountType.SAVINGS, null));
		categories = List.of(account(create, "Mercado", AccountType.CATEGORY, AccountClass.EXPENSE),
				account(create, "Lazer", AccountType.CATEGORY, AccountClass.EXPENSE),
				account(create, "Salário", AccountType.CATEGORY, AccountClass.INCOME));
	}

	@AfterContainer
	static void stop() throws Exception {
		context.close();
	}

	@Property(tries = 60)
	void undoingAChangeSetGoesBackToTheStateBeforeAndRedoingToTheStateAfter(
			@ForAll("commands") List<Command> commands) {
		for (Command command : commands) {
			Statistics.label("comandos aceitos").collect(command.kind(), undoAndRedo(command));
		}
	}

	/**
	 * Todo tipo de comando é aceito e desfeito, num roteiro de um comando de cada tipo sobre um contexto
	 * limpo. Os comandos aleatórios da propriedade só são aceitos quando o estado ajuda (uma pendente para
	 * decidir, um par que se anula para juntar), então exigir que a semente sorteie cada tipo aceito
	 * reprovava de vez em quando (#311); aqui a cobertura não depende da semente.
	 */
	@Example
	void everyKindOfCommandIsAcceptedAndUndone() throws Exception {
		PropertyContext outer = context;
		List<Long> outerTracked = tracked;
		List<Long> outerCategories = categories;
		context = PropertyContext.start();
		try {
			seed();
			List<Command> script = List.of(new Command(Kind.RECORD, 0, 0, -10_000),
					new Command(Kind.MIRROR, 0, 0, 1), new Command(Kind.JOIN, 0, 0, 1),
					new Command(Kind.SEPARATE, 0, 0, 1), new Command(Kind.REVIEW, 0, 1, 1),
					new Command(Kind.REVIEW_EDIT, 0, 0, -1), new Command(Kind.CLASSIFY, 1, 1, 1),
					new Command(Kind.SPLIT, 0, 1, 1), new Command(Kind.EDIT, 0, 2, 1),
					new Command(Kind.RULE, 0, 0, -5_000), new Command(Kind.RULE_EDIT, 0, 1, -5_000),
					new Command(Kind.RULE_DELETE, 0, 0, 1), new Command(Kind.RECORD, 0, 1, -20_000),
					new Command(Kind.PAYEE, 0, 0, 1));
			assertThat(script).extracting(Command::kind).containsAll(List.of(Kind.values()));
			for (Command command : script) {
				assertThat(undoAndRedo(command)).as("comando aceito: %s", command).isTrue();
			}
		}
		finally {
			PropertyContext scripted = context;
			context = outer;
			tracked = outerTracked;
			categories = outerCategories;
			scripted.close();
		}
	}

	/**
	 * Roda o comando e confere o desfazer e o refazer da alteração dela; devolve se o comando foi aceito (um
	 * recusado ou sem efeito deixa transações e marcas como estavam).
	 */
	private static boolean undoAndRedo(Command command) {
		List<Transaction> before = all();
		List<ReviewMark> marksBefore = marks();
		List<Rule> rulesBefore = rules();
		Optional<Long> changeSet = run(command, before);
		if (changeSet.isEmpty()) {
			assertThat(all()).isEqualTo(before);
			assertThat(marks()).isEqualTo(marksBefore);
			return false;
		}
		List<Transaction> after = all();
		List<ReviewMark> marksAfter = marks();
		List<Rule> rulesAfter = rules();
		UndoChangeSetUseCase undo = context.bean(UndoChangeSetUseCase.class);

		long undoChangeSet = undo.execute(changeSet.get());
		assertThat(all()).as("desfazer %s", command).isEqualTo(before);
		assertThat(rules()).as("desfazer %s (regras)", command).isEqualTo(rulesBefore);
		assertThat(marks()).as("desfazer %s (marcas de revisão)", command).isEqualTo(marksBefore);

		undo.execute(undoChangeSet);
		assertThat(all()).as("refazer %s", command).isEqualTo(after);
		assertThat(rules()).as("refazer %s (regras)", command).isEqualTo(rulesAfter);
		assertThat(marks()).as("refazer %s (marcas de revisão)", command).isEqualTo(marksAfter);
		return true;
	}

	/** Repetir o mesmo "Sempre para" não muda nada: nem as transações, nem as regras (ADR-0036). */
	@Property(tries = 40)
	void repeatingTheSameAlwaysForChangesNothing(@ForAll("commands") List<Command> commands) {
		for (Command command : commands) {
			run(command, all());
			if (command.kind() != Kind.PAYEE) {
				continue;
			}
			List<Transaction> transactions = all();
			List<String> shape = decisions(transactions);
			List<Rule> rules = rules();
			List<ReviewMark> marks = marks();

			run(command, transactions);

			// os ids dos lançamentos de contrapartida mudam quando a transação é regravada: conta o que ficou decidido
			assertThat(decisions(all())).as("repetir %s", command).isEqualTo(shape);
			assertThat(rules()).as("repetir %s (regras)", command).isEqualTo(rules);
			assertThat(marks()).as("repetir %s (marcas)", command).isEqualTo(marks);
		}
	}

	/**
	 * Fato e decisão não se misturam (ADR-0014): se a fonte revisa um fato (o pendente efetivado, o
	 * valor corrigido) depois da alteração, desfazê-la leva de volta só as decisões. Desfazer e revisar
	 * comutam: o resultado é o estado de antes com a mesma revisão, e refazer, o de depois com ela.
	 */
	@Property(tries = 40)
	void undoingAfterTheSourceRevisedTheFactsTakesBackOnlyTheDecisions(@ForAll("commands") List<Command> commands,
			@ForAll("revisions") List<Revision> revisions) {
		UndoChangeSetUseCase undo = context.bean(UndoChangeSetUseCase.class);
		int next = 0;
		for (Command command : commands) {
			List<Transaction> before = all();
			Optional<Long> changeSet = run(command, before);
			if (changeSet.isEmpty()) {
				continue;
			}
			List<Transaction> after = all();
			Set<Long> older = before.stream()
				.flatMap(tx -> tx.facts().stream())
				.map(Entry::id)
				.collect(Collectors.toSet());
			List<Entry> candidates = after.stream()
				.flatMap(tx -> tx.facts().stream())
				.filter(fact -> older.contains(fact.id()))
				.toList();
			boolean revisedAny = false;
			for (int i = 0; i < 2 && next < revisions.size() && !candidates.isEmpty(); i++) {
				revise(revisions.get(next++), candidates);
				revisedAny = true;
			}
			Statistics.label("desfeito depois da revisão").collect(revisedAny);
			Map<Long, Entry> facts = all().stream()
				.flatMap(tx -> tx.facts().stream())
				.collect(Collectors.toMap(Entry::id, fact -> fact));

			long undoChangeSet = undo.execute(changeSet.get());
			assertThat(withoutCounterIds(all())).as("desfazer %s", command)
				.isEqualTo(withoutCounterIds(revisedBy(before, facts)));

			undo.execute(undoChangeSet);
			assertThat(withoutCounterIds(all())).as("refazer %s", command)
				.isEqualTo(withoutCounterIds(revisedBy(after, facts)));
		}
		Statistics.label("desfeito depois da revisão").coverage(coverage -> coverage.check(true).count(c -> c > 0));
	}

	/**
	 * A revisão da fonte que cancela a contrapartida de suspense (o fato volta ao valor que as partes
	 * somam) apaga essa contrapartida; ao comparar com o que a alteração deixou, ela volta sem o id. Isso não
	 * é uma decisão mudada: desfazer a edição depois não pode dar conflito (achado com a semente
	 * 8684679227194258630 do jqwik, #125).
	 */
	@Example
	void undoingAfterTheSourceCancelsTheSuspenseCounterDoesNotConflict() {
		Long account = tracked.get(0);
		context.bean(RecordTransactionUseCase.class)
			.execute(new RecordTransactionUseCase.Command(account, new BigDecimal("-500.00"), DAY, null, null, null,
					"PIX", null, null));
		Transaction recorded = all().stream()
			.filter(tx -> tx.facts().size() == 1 && tx.counters().size() == 1
					&& tx.facts().getFirst().amount().compareTo(new BigDecimal("-500.00")) == 0)
			.reduce((first, last) -> last)
			.orElseThrow();
		context.bean(ClassifyTransactionUseCase.class)
			.split(recorded.id(), List.of(new ClassifyTransactionUseCase.Part(categories.get(0), new BigDecimal("20.00")),
					new ClassifyTransactionUseCase.Part(categories.get(1), new BigDecimal("480.00"))));
		Entry fact = all().stream().filter(tx -> tx.id().equals(recorded.id())).findFirst().orElseThrow().facts().getFirst();
		SourceFactsUseCase source = context.bean(SourceFactsUseCase.class);
		source.revise(fact.id(), new SourceFactsUseCase.Fact(new BigDecimal("-391.30"), fact.postedOn(), fact.status(),
				fact.channel(), fact.description(), fact.counterparty()));
		Recorded<?> edit = context.bean(EditTransactionUseCase.class).execute(recorded.id(), "Nome novo", null, false);
		source.revise(fact.id(), new SourceFactsUseCase.Fact(new BigDecimal("-500.00"), fact.postedOn(), fact.status(),
				fact.channel(), fact.description(), fact.counterparty()));

		UndoChangeSetUseCase undo = context.bean(UndoChangeSetUseCase.class);
		long undoChangeSet = undo.execute(edit.changeSetId());

		Transaction undone = all().stream().filter(tx -> tx.id().equals(recorded.id())).findFirst().orElseThrow();
		assertThat(undone.title()).isNull();
		assertThat(undone.facts().getFirst().amount()).isEqualByComparingTo("-500.00");
		// a revisão cancelou a contrapartida de suspense: sobram as duas partes, que fecham com o fato
		assertThat(undone.counters()).extracting(e -> e.amount().toPlainString()).containsExactlyInAnyOrder("20.00", "480.00");

		undo.execute(undoChangeSet);

		Transaction redone = all().stream().filter(tx -> tx.id().equals(recorded.id())).findFirst().orElseThrow();
		assertThat(redone.title()).isEqualTo("Nome novo");
		assertThat(redone.counters()).extracting(e -> e.amount().toPlainString()).containsExactlyInAnyOrder("20.00", "480.00");
	}

	@Provide
	Arbitrary<List<Revision>> revisions() {
		return Combinators
			.combine(Arbitraries.integers().between(0, 1_000), Arbitraries.integers().between(1, 50_000),
					Arbitraries.integers().between(0, 3), Arbitraries.of(EntryStatus.PENDING, EntryStatus.POSTED))
			.as(Revision::new)
			.list()
			.ofMaxSize(24);
	}

	/**
	 * A fonte revisa um fato: valor (do mesmo sinal, para o cadastro não mudar de ideia sobre a
	 * transação), data, status e descrição.
	 */
	private static void revise(Revision r, List<Entry> candidates) {
		Entry old = pick(candidates, r.pick());
		BigDecimal amount = BigDecimal.valueOf(r.cents(), 2);
		context.bean(SourceFactsUseCase.class)
			.revise(old.id(), new SourceFactsUseCase.Fact(old.amount().signum() < 0 ? amount.negate() : amount,
					old.postedOn().plusDays(r.days()), r.status(), old.channel(), "REVISADO " + r.cents(),
					old.counterparty()));
	}

	/** As transações com cada fato revisado como a sincronização revisa ({@link Transaction#reviseFact}). */
	private static List<Transaction> revisedBy(List<Transaction> transactions, Map<Long, Entry> facts) {
		Account suspense = context.bean(AccountRepository.class).findSystem(SystemAccount.SUSPENSE);
		List<Transaction> result = new ArrayList<>();
		for (Transaction tx : transactions) {
			Transaction revised = tx;
			for (Entry fact : tx.facts()) {
				Entry now = facts.get(fact.id());
				if (now != null && !now.equals(fact)) {
					revised = revised.reviseFact(fact.id(), now, suspense);
				}
			}
			result.add(revised);
		}
		return result;
	}

	/** A contrapartida que a revisão cria só ganha id ao ser gravada. */
	private static List<Transaction> withoutCounterIds(List<Transaction> transactions) {
		return transactions.stream()
			.map(tx -> new Transaction(tx.id(), tx.date(),
					tx.entries().stream().map(e -> e.isCounter() ? e.withId(null) : e).toList(), tx.title(), tx.note(),
					tx.extraordinary(), tx.source()))
			.toList();
	}

	@Provide
	Arbitrary<List<Command>> commands() {
		Arbitrary<Command> command = Combinators
			.combine(Arbitraries.of(Kind.values()), Arbitraries.integers().between(0, 1_000),
					Arbitraries.integers().between(0, 1_000), Arbitraries.integers().between(-50_000, 50_000)
						.filter(cents -> cents != 0))
			.as(Command::new);
		return command.list().ofMinSize(1).ofMaxSize(12);
	}

	/** Roda o comando sobre o estado atual; devolve a alteração, ou vazio se não mudou nada ou foi recusado. */
	private static Optional<Long> run(Command c, List<Transaction> state) {
		try {
			Recorded<?> recorded = switch (c.kind()) {
				case RECORD -> context.bean(RecordTransactionUseCase.class)
					.execute(new RecordTransactionUseCase.Command(pick(tracked, c.a()), c.amount(),
							DAY.plusDays(c.b() % 20), null, null, null, "PIX", counterparty(c.b()), null));
				case RULE -> context.bean(EditRulesUseCase.class).create(rule(c));
				case RULE_EDIT -> rules().isEmpty() ? null
						: context.bean(EditRulesUseCase.class)
							.update(pick(rules(), c.a()).id(), rule(c));
				case RULE_DELETE -> rules().isEmpty() ? null
						: context.bean(EditRulesUseCase.class).delete(pick(rules(), c.a()).id());
				case PAYEE -> payeeDefault(c, state);
				case REVIEW -> review(c, state);
				case REVIEW_EDIT -> reviewEdit(c, state);
				case MIRROR -> mirror(c, state);
				case CLASSIFY -> state.isEmpty() ? null
						: context.bean(ClassifyTransactionUseCase.class)
							.classify(pick(state, c.a()).id(), pick(categories, c.b()));
				case SPLIT -> state.isEmpty() ? null : split(c, pick(state, c.a()));
				case JOIN -> join(c, state);
				case SEPARATE -> separate(c, state);
				case EDIT -> state.isEmpty() ? null
						: context.bean(EditTransactionUseCase.class)
							.execute(pick(state, c.a()).id(), c.b() % 2 == 0 ? "Nome " + c.b() : "", null,
									c.b() % 3 == 0);
			};
			return recorded == null ? Optional.empty() : Optional.ofNullable(recorded.changeSetId());
		}
		catch (IllegalArgumentException | IllegalStateException refused) {
			return Optional.empty();
		}
	}

	private static final List<String> NAMES = List.of("ANA PAULA", "BEATRIZ LIMA", "CAIO PRADO");

	/** A contraparte do lançamento: um de três nomes, ou nenhuma. */
	private static ReportedCounterparty counterparty(int b) {
		return b % 4 == 0 ? null : new ReportedCounterparty(NAMES.get(b % NAMES.size()), null, null, null);
	}

	/** Uma regra pela conta e pelo valor, na direção do valor, que dá uma das categorias. */
	private static Rule rule(Command c) {
		BigDecimal limit = c.amount().abs();
		return Rule.of(Rule.Conditions.builder()
			.account(pick(tracked, c.a()))
			.direction(c.cents() < 0 ? Direction.OUT : Direction.IN)
			.amount(BigDecimal.ZERO, limit)
			.build(), new Rule.Actions(null, pick(categories, c.b()), false));
	}

	private static List<Rule> rules() {
		return context.bean(RuleRepository.class).findAll();
	}

	/** "Sempre para" o favorecido de uma transação com contraparte: a categoria padrão. */
	private static Recorded<?> payeeDefault(Command c, List<Transaction> state) {
		List<Transaction> named = state.stream()
			.filter(tx -> tx.facts().size() == 1 && tx.facts().getFirst().counterparty() != null)
			.toList();
		return named.isEmpty() ? null
				: context.bean(CorrectTransactionUseCase.class)
					.correct(new CorrectTransactionUseCase.Command(pick(named, c.a()).id(),
							CorrectTransactionUseCase.Scope.PAYEE, pick(categories, c.b()), null, null, null, null,
							null, null));
	}

	/**
	 * Decide uma pendente na revisão, só esta ou sempre para o favorecido: marca a escolhida e as que saem
	 * junto (ADR-0033, item 4).
	 */
	private static Recorded<?> review(Command c, List<Transaction> state) {
		List<Transaction> pending = state.stream().filter(Transaction::isPending).toList();
		return pending.isEmpty() ? null
				: context.bean(ReviewUseCase.class)
					.decide(new CorrectTransactionUseCase.Command(pick(pending, c.a()).id(),
							c.b() % 2 == 0 ? CorrectTransactionUseCase.Scope.PAYEE
									: CorrectTransactionUseCase.Scope.ONLY_THIS,
							pick(categories, c.b()), null, null, null, null, null, null));
	}

	/** Muda uma revisada na própria revisão, só esta (ADR-0033, item 5). */
	private static Recorded<?> reviewEdit(Command c, List<Transaction> state) {
		Set<Long> marked = marks().stream().map(ReviewMark::transactionId).collect(Collectors.toSet());
		List<Transaction> reviewed = state.stream().filter(tx -> marked.contains(tx.id()) && !tx.isPending()).toList();
		return reviewed.isEmpty() ? null
				: context.bean(ReviewUseCase.class)
					.edit(new ReviewUseCase.EditCommand(pick(reviewed, c.a()).id(), pick(categories, c.b())));
	}

	private static List<ReviewMark> marks() {
		return context.bean(ReviewMarkRepository.class).findAll();
	}

	/** Separa uma das transações juntadas (escolher qualquer uma quase nunca acertaria uma juntada). */
	private static Recorded<?> separate(Command c, List<Transaction> state) {
		List<Transaction> joined = state.stream().filter(tx -> tx.facts().size() > 1).toList();
		return joined.isEmpty() ? null
				: context.bean(JoinTransactionsUseCase.class).separate(pick(joined, c.a()).id());
	}

	/** Lança na outra conta o oposto de um fato, para o juntar ter par. */
	private static Recorded<?> mirror(Command c, List<Transaction> state) {
		if (state.isEmpty()) {
			return null;
		}
		Transaction tx = pick(state, c.a());
		long account = tx.facts().getFirst().account().id() == tracked.get(0) ? tracked.get(1) : tracked.get(0);
		return context.bean(RecordTransactionUseCase.class)
			.execute(new RecordTransactionUseCase.Command(account, tx.factsTotal().negate(),
					DAY.plusDays(c.b() % 20), null, null, null, "PIX", null, null));
	}

	private static Recorded<?> split(Command c, Transaction tx) {
		BigDecimal total = tx.factsTotal().negate();
		BigDecimal first = total.multiply(BigDecimal.valueOf(1 + c.b() % 99))
			.divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
		return context.bean(ClassifyTransactionUseCase.class)
			.split(tx.id(), List.of(new ClassifyTransactionUseCase.Part(pick(categories, c.b()), first),
					new ClassifyTransactionUseCase.Part(pick(categories, c.b() + 1), total.subtract(first))));
	}

	/** Junta a transação escolhida com uma que a anula, se houver. */
	private static Recorded<?> join(Command c, List<Transaction> state) {
		if (state.isEmpty()) {
			return null;
		}
		Transaction tx = pick(state, c.a());
		return state.stream()
			.filter(other -> !other.id().equals(tx.id()))
			.filter(other -> other.factsTotal().add(tx.factsTotal()).signum() == 0)
			.findFirst()
			.map(other -> context.bean(JoinTransactionsUseCase.class).join(tx.id(), other.id()))
			.orElse(null);
	}

	/** O que está decidido em cada transação: contrapartidas, origem, nome, anotação e extraordinário. */
	private static List<String> decisions(List<Transaction> transactions) {
		return transactions.stream()
			.map(tx -> tx.id() + " " + tx.source() + " " + tx.title() + " " + tx.note() + " " + tx.extraordinary() + " "
					+ tx.counters().stream().map(e -> e.account().id() + ":" + e.amount()).toList())
			.toList();
	}

	private static List<Transaction> all() {
		return context.bean(TransactionRepository.class)
			.findByPeriod(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1), null);
	}

	private static <T> T pick(List<T> items, int index) {
		return items.get(index % items.size());
	}

	private static long account(CreateAccountUseCase create, String name, AccountType type, AccountClass klass) {
		return create.execute(new CreateAccountUseCase.Command(name, type, klass, null, null, null, null))
			.value()
			.id();
	}

	enum Kind {
		RECORD, MIRROR, CLASSIFY, SPLIT, JOIN, SEPARATE, EDIT, RULE, RULE_EDIT, RULE_DELETE, PAYEE, REVIEW, REVIEW_EDIT
	}

	/** Uma revisão da fonte: qual fato, o novo valor em centavos, quantos dias depois e o status. */
	record Revision(int pick, int cents, int days, EntryStatus status) {
	}

	/** Um comando e os números de que ele precisa (índices e valor em centavos). */
	record Command(Kind kind, int a, int b, int cents) {

		BigDecimal amount() {
			return BigDecimal.valueOf(cents, 2);
		}
	}
}
