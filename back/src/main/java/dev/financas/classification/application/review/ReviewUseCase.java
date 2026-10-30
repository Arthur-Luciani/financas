package dev.financas.classification.application.review;

import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.guess.CategoryGuesses;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A revisão (ADR-0002): a fila das transações pendentes de classificação, da mais antiga para a mais
 * nova, mês a mês; as revisadas do mês, pela marca de revisão (ADR-0033, item 4); e a decisão sobre uma
 * delas, só esta, "Sempre para" o favorecido ou uma regra criada ali, num lote de revisão que marca a escolhida e as que saem
 * junto; e a mudança de uma revisada na própria revisão (ADR-0033, item 5).
 */
@Component
public class ReviewUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final CorrectTransactionUseCase correct;

	private final ReviewMarkRepository marks;

	private final ChangeRecorder recorder;

	public ReviewUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			CorrectTransactionUseCase correct, ReviewMarkRepository marks,
			ChangeRecorder recorder) {
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.correct = correct;
		this.marks = marks;
		this.recorder = recorder;
	}

	/**
	 * Uma pendente na fila.
	 *
	 * @param statusPending algum lançamento ainda não efetivado na fonte (ADR-0014, item 10)
	 * @param remember      o "Lembrar a categoria" começa em "Sempre para" (ADR-0033, item 2): dá para
	 *                      lembrar, porque a transação tem um fato só, com contraparte
	 * @param payee         o favorecido do "Sempre para": o cadastrado ou, sem cadastro, o nome informado como
	 *                      o Cofre o mostra; nulo sem contraparte
	 * @param alike         as outras pendentes, de qualquer mês, que o "Sempre para" leva junto, pelo critério da
	 *                      decisão (ADR-0033, item 6); vazio quando não dá para lembrar
	 * @param guesses       o palpite e as alternativas, com o motivo; vazio sem base
	 */
	public record Item(Transaction transaction, Resolution resolution, boolean statusPending, boolean remember,
			String payee, List<Transaction> alike, List<CategoryGuesses.Guess> guesses) {
	}

	/**
	 * Uma revisada: saiu da fila por uma decisão da revisão e não voltou a ela.
	 *
	 * @param remember   dá para lembrar a categoria (um fato só, com contraparte), na mudança dela
	 * @param payee      o favorecido, como no {@link Item}
	 * @param how        como ficou
	 * @param chosen     a escolhida com que ela saiu junto; nula se ela é a escolhida ou se a escolhida não
	 *                   existe mais (foi juntada a outra)
	 * @param chosenName o nome da escolhida; nulo com ela
	 */
	public record Reviewed(Transaction transaction, Resolution resolution, boolean remember, String payee,
			ReviewMark.How how, Transaction chosen, String chosenName) {
	}

	/**
	 * A decisão da revisão.
	 *
	 * @param leftTheQueue as outras pendentes que saíram da fila junto (o cadastro passou a alcançá-las)
	 */
	public record Decision(Transaction transaction, List<Long> leftTheQueue) {
	}

	/**
	 * A mudança de uma revisada (ADR-0033, item 5).
	 *
	 * @param accountId a categoria nova
	 * @param remember  "Sempre para" o favorecido; senão, só esta
	 */
	public record EditCommand(long transactionId, long accountId, boolean remember) {
	}

	/**
	 * O que a mudança de uma revisada faz, sem gravar: os mesmos critérios da mudança.
	 *
	 * @param along         as do mesmo lote de revisão que vão junto (só com "Sempre para")
	 * @param staying       as do mesmo lote de revisão que ficam onde estão
	 * @param pending       as pendentes que saem da fila junto
	 * @param payee         o favorecido; nulo sem contraparte
	 * @param ruleBefore    a conta que a regra do favorecido que decide a transação dá hoje; nula sem regra
	 * @param ruleAfter     a conta que essa regra daria depois; nula se continua sem
	 */
	public record EditPreview(List<Transaction> along, List<Transaction> staying, List<Transaction> pending,
			String payee, Long ruleBefore, Long ruleAfter) {
	}

	/**
	 * A mudança de uma revisada, feita.
	 *
	 * @param along        as do mesmo lote de revisão que foram junto
	 * @param leftTheQueue as pendentes que saíram da fila junto
	 */
	public record Edit(Transaction transaction, List<Long> along, List<Long> leftTheQueue) {
	}

	/** O mês na revisão: a fila e as revisadas, de uma leitura só do Livro. */
	public record Month(List<Item> pending, List<Reviewed> reviewed) {
	}

	/**
	 * O mês na revisão.
	 *
	 * @param month o mês (pela data da operação); nulo = todos
	 */
	public Month month(YearMonth month) {
		List<Transaction> all = transactions.findAll();
		return new Month(queue(month, all), reviewed(month, all));
	}

	/**
	 * Lista a fila de revisão.
	 *
	 * @param month o mês da fila (pela data da operação); nulo = todos
	 */
	public List<Item> queue(YearMonth month) {
		return queue(month, transactions.findAll());
	}

	private List<Item> queue(YearMonth month, List<Transaction> all) {
		List<Transaction> allPending = all.stream().filter(Transaction::isPending).toList();
		List<Transaction> pending = allPending.stream()
			.filter(tx -> month == null || YearMonth.from(tx.date()).equals(month))
			.toList();
		Map<Long, Resolution> resolutions = reclassifier.resolutionsOf(pending);
		Classifier classifier = reclassifier.classifier();
		CategoryGuesses guesses = CategoryGuesses.of(classifier, pending.isEmpty() ? List.of() : all);
		// as iguais de um favorecido são as mesmas para todas as dele: uma varredura por favorecido
		record Reach(Set<PayeeIdentifier> identifiers, Long ruleId) {
		}
		Map<Reach, List<Transaction>> reached = new HashMap<>();
		return pending.stream().map(tx -> {
			Resolution resolution = resolutions.get(tx.id());
			boolean remember = remembersByDefault(tx);
			String payee = payeeName(tx, resolution, remember);
			List<Transaction> alike = !remember ? List.of()
					: classifier.payees()
						.resolveOrDraft(tx.facts().getFirst().counterparty())
						.map(draft -> {
							Optional<Rule> own = decidingFor(classifier, draft, tx);
							return reached.computeIfAbsent(new Reach(draft.identifiers(), own.map(Rule::id).orElse(null)),
									key -> classifier.reachedBy(draft, own.orElse(null), allPending));
						})
						.orElse(List.of())
						.stream()
						.filter(other -> !other.id().equals(tx.id()))
						.toList();
			return new Item(tx, resolution, tx.facts().stream().anyMatch(fact -> fact.status() == EntryStatus.PENDING),
					remember, payee, alike, guesses.forTransaction(tx));
		}).toList();
	}

	/**
	 * As revisadas do mês, da mais antiga para a mais nova: as que têm a marca (a que volta para a fila a
	 * perde, {@link ForgetReviewOnBatchClose}).
	 */
	private List<Reviewed> reviewed(YearMonth month, List<Transaction> ledger) {
		Map<Long, Transaction> all = ledger.stream().collect(Collectors.toMap(Transaction::id, tx -> tx));
		List<Transaction> done = ledger
			.stream()
			.filter(tx -> !tx.isPending() && (month == null || YearMonth.from(tx.date()).equals(month)))
			.toList();
		Map<Long, ReviewMark> marked = marks.findByTransactions(done.stream().map(Transaction::id).toList())
			.stream()
			.collect(Collectors.toMap(ReviewMark::transactionId, mark -> mark));
		List<Transaction> reviewed = done.stream()
			.filter(tx -> marked.containsKey(tx.id()))
			.sorted(Comparator.comparing(Transaction::date).thenComparing(Transaction::id))
			.toList();
		List<Transaction> chosen = reviewed.stream()
			.map(tx -> marked.get(tx.id()))
			.filter(mark -> !mark.isChosen())
			.map(mark -> all.get(mark.decidedWith()))
			.filter(Objects::nonNull)
			.distinct()
			.toList();
		Map<Long, Resolution> resolutions = reclassifier
			.resolutionsOf(Stream.concat(reviewed.stream(), chosen.stream()).distinct().toList());
		return reviewed.stream().map(tx -> {
			ReviewMark mark = marked.get(tx.id());
			Transaction with = mark.isChosen() ? null : all.get(mark.decidedWith());
			Resolution resolution = resolutions.get(tx.id());
			boolean remember = remembersByDefault(tx);
			return new Reviewed(tx, resolution, remember, payeeName(tx, resolution, remember), mark.how(), with,
					with == null ? null : resolutions.get(with.id()).name());
		}).toList();
	}

	/**
	 * Decide uma pendente e marca a escolhida e as que saíram junto (ADR-0033, item 4), no mesmo lote: com
	 * "Sempre para", o cadastro novo já é reaplicado nas pendentes aqui dentro (o fim do lote, que faria o
	 * mesmo, não muda mais nada), para as que saem serem conhecidas antes de o lote fechar.
	 */
	@Transactional
	public Recorded<Decision> decide(CorrectTransactionUseCase.Command command) {
		long id = command.transactionId();
		boolean byRule = command.scope() == CorrectTransactionUseCase.Scope.RULE;
		if (byRule && !transactions.findExisting(id).isPending()) {
			throw new IllegalArgumentException("A regra da revisão parte de uma transação pendente");
		}
		boolean always = byRule || command.scope() == CorrectTransactionUseCase.Scope.PAYEE;
		Set<Long> pendingBefore = pendingIds();
		Recorded<List<Long>> recorded = recorder.recorded(ChangeCause.REVIEW, () -> {
			correct.review(command);
			if (always) {
				reclassifier.reapply();
			}
			Set<Long> pendingAfter = pendingIds();
			List<Long> left = pendingBefore.stream()
				.filter(other -> other != id && !pendingAfter.contains(other))
				.sorted()
				.toList();
			if (!pendingAfter.contains(id)) {
				ReviewMark chosen = byRule ? ReviewMark.chosenByRule(id) : ReviewMark.chosen(id, always);
				marks.save(chosen);
				left.forEach(other -> marks.save(chosen.along(other)));
			}
			return left;
		});
		return new Recorded<>(new Decision(transactions.findExisting(id), recorded.value()), recorded.batchId());
	}

	/** O que a mudança de uma revisada faria (ADR-0033, item 5), sem gravar nada. */
	public EditPreview previewEdit(EditCommand command) {
		EditPlan plan = plan(command, transactions.findAll());
		return new EditPreview(plan.along(), plan.staying(), plan.pending(), plan.payeeName(), plan.ruleBefore(),
				plan.ruleAfter());
	}

	/**
	 * Muda uma revisada na própria revisão (ADR-0033, item 5), num lote de revisão novo. Com "Sempre para",
	 * a regra do favorecido que decide esta passa a dar a nova (ou nasce uma), e esta, as do mesmo lote de revisão que seguem o
	 * cadastro e as pendentes que ele alcança vão para ela; com "Só esta", só esta muda, e a regra do favorecido fica como está (ADR-0036, item 5). As outras já classificadas não mudam (item 3). Esta passa a
	 * ser a escolhida, e as que foram junto apontam para ela; o fora da rotina dela fica.
	 *
	 * @throws IllegalArgumentException se ela não é uma revisada, ou "Sempre para" sem contraparte
	 */
	@Transactional
	public Recorded<Edit> edit(EditCommand command) {
		long id = command.transactionId();
		Recorded<Edit> recorded = recorder.recorded(ChangeCause.REVIEW, () -> {
			List<Transaction> all = transactions.findAll();
			EditPlan plan = plan(command, all);
			Set<Long> pendingBefore = all.stream()
				.filter(Transaction::isPending)
				.map(Transaction::id)
				.collect(Collectors.toSet());
			List<Long> along = plan.along().stream().map(Transaction::id).toList();
			Boolean extraordinary = plan.transaction().extraordinary() ? Boolean.TRUE : null;
			CorrectTransactionUseCase.Scope scope = command.remember() ? CorrectTransactionUseCase.Scope.PAYEE
					: CorrectTransactionUseCase.Scope.ONLY_THIS;
			correct.review(new CorrectTransactionUseCase.Command(id, scope, command.accountId(), null, null,
					extraordinary, null, Set.copyOf(along), null));
			if (command.remember()) {
				reclassifier.reapply();
			}
			Set<Long> pendingAfter = pendingIds();
			List<Long> left = pendingBefore.stream()
				.filter(other -> other != id && !pendingAfter.contains(other))
				.sorted()
				.toList();
			// com "Sempre para", a decisão continua uma só: as do lote que ficaram também apontam para esta
			List<Long> regrouped = command.remember()
					? Stream.of(along, plan.staying().stream().map(Transaction::id).toList(), left)
						.flatMap(List::stream)
						.toList()
					: List.of();
			ReviewMark.edited(id, command.remember(), regrouped).forEach(marks::save);
			Classifier now = reclassifier.classifier();
			recorder.describe("Revisão alterada: " + now.resolve(plan.transaction()).name() + " → "
					+ Labels.account(now, command.accountId())
					+ (command.remember() ? " · sempre para " + plan.payeeName() : " · só esta"));
			return new Edit(plan.transaction(), along, left);
		});
		return new Recorded<>(new Edit(transactions.findExisting(id), recorded.value().along(),
				recorded.value().leftTheQueue()), recorded.batchId());
	}

	/**
	 * A mudança de uma revisada, calculada sobre o cadastro de agora: a prévia e a mudança usam a mesma.
	 *
	 * @param payee o favorecido (cadastrado ou o rascunho); vazio sem contraparte
	 */
	private record EditPlan(Transaction transaction, Optional<Payee> payee, String payeeName, List<Transaction> along,
			List<Transaction> staying, List<Transaction> pending, Long ruleBefore, Long ruleAfter) {
	}

	private EditPlan plan(EditCommand command, List<Transaction> all) {
		long id = command.transactionId();
		Transaction tx = transactions.findExisting(id);
		ReviewMark mark = marks.findByTransaction(id)
			.filter(found -> !tx.isPending())
			.orElseThrow(() -> new IllegalArgumentException("Esta transação não foi revisada"));
		Classifier now = reclassifier.classifier();
		boolean rememberable = remembersByDefault(tx);
		Optional<Payee> payee = rememberable ? now.payees().resolveOrDraft(tx.facts().getFirst().counterparty())
				: Optional.empty();
		if (command.remember() && payee.isEmpty()) {
			throw new IllegalArgumentException("Esta transação não tem contraparte para lembrar a categoria");
		}
		String payeeName = payeeName(tx, reclassifier.resolutionOf(tx), rememberable);
		Map<Long, Transaction> byId = all.stream().collect(Collectors.toMap(Transaction::id, found -> found));
		List<Transaction> group = marks.findAll()
			.stream()
			.filter(other -> other.sameDecision(mark) && other.transactionId() != id)
			.map(other -> byId.get(other.transactionId()))
			.filter(other -> other != null && !other.isPending())
			.sorted(Comparator.comparing(Transaction::id))
			.toList();
		Rule deciding = payee.flatMap(p -> decidingFor(now, p, tx)).orElse(null);
		Long before = deciding == null ? null : deciding.then().counterAccountId();
		if (command.remember()) {
			Payee to = payee.orElseThrow();
			// o "Sempre para" edita a regra do favorecido que decide esta transação, ou cria uma sem direção
			if (!now.reaches(to, deciding, tx)) {
				throw new IllegalArgumentException(
						"Uma regra classifica esta transação: escolha \"Só esta\" ou mude a regra na sidebar");
			}
			// as que o "aplicar também" da correção leva (seguem o cadastro e são deste favorecido) e que essa
			// regra decide: as que uma regra que vale antes pega ficam onde estão
			List<Transaction> along = group.stream()
				.filter(other -> now.follows(other) && now.reaches(to, deciding, other))
				.toList();
			List<Transaction> staying = group.stream().filter(other -> !along.contains(other)).toList();
			List<Transaction> pending = now.reachedBy(to, deciding, all)
				.stream()
				.filter(other -> other.id() != id)
				.sorted(Comparator.comparing(Transaction::id))
				.toList();
			return new EditPlan(tx, payee, payeeName, along, staying, pending, before, command.accountId());
		}
		// "Só esta" não mexe na regra do favorecido (ADR-0036, item 5): a transação vira manual e a regra fica
		return new EditPlan(tx, payee, payeeName, List.of(), group, List.of(), before, before);
	}

	/** A regra do favorecido que decide a transação; vazio sem ela (ou com o favorecido ainda sem cadastro). */
	private static Optional<Rule> decidingFor(Classifier classifier, Payee payee, Transaction tx) {
		return payee.id() == null ? Optional.empty()
				: PayeeRules.deciding(classifier.rules(), payee.id(), tx.facts().getFirst());
	}

	private Set<Long> pendingIds() {
		return transactions.findAll()
			.stream()
			.filter(Transaction::isPending)
			.map(Transaction::id)
			.collect(Collectors.toSet());
	}

	/** O favorecido do "Sempre para": o cadastrado ou, sem cadastro, o nome informado como o Cofre o mostra. */
	private static String payeeName(Transaction tx, Resolution resolution, boolean remember) {
		return resolution.payeeName() != null || !remember ? resolution.payeeName()
				: DisplayNames.of(tx.facts().getFirst().counterparty().name().strip());
	}

	private static boolean remembersByDefault(Transaction tx) {
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		return tx.facts().size() == 1 && reported != null && CounterpartyNames.key(reported.name()) != null;
	}
}
