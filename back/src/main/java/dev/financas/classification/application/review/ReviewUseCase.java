package dev.financas.classification.application.review;

import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Outcome;
import dev.financas.classification.application.Outcomes;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.resolution.GetResolutionUseCase;
import dev.financas.classification.application.tally.TallyRepository;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.guess.CategoryGuesses;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.review.ReviewMark;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A revisão (ADR-0002): a fila das transações pendentes de classificação, da mais antiga para a mais
 * nova, mês a mês; as revisadas do mês, pela marca de revisão (ADR-0033, item 4); e a decisão sobre uma
 * delas, só esta, "Sempre para" o favorecido ou uma regra criada ali, numa alteração de revisão que marca a escolhida e as que saem
 * junto; e a mudança de uma revisada na própria revisão (ADR-0033, item 5).
 */
@Component
public class ReviewUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final CorrectTransactionUseCase correct;

	private final ReviewMarkRepository marks;

	private final ChangeRecorder recorder;

	private final CompanyNames companyNames;

	private final TallyRepository tallies;

	private final Outcomes outcomes;

	private final GetResolutionUseCase resolutions;

	public ReviewUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			CorrectTransactionUseCase correct, ReviewMarkRepository marks,
			ChangeRecorder recorder, CompanyNames companyNames, Outcomes outcomes, TallyRepository tallies,
			GetResolutionUseCase resolutions) {
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.correct = correct;
		this.marks = marks;
		this.recorder = recorder;
		this.companyNames = companyNames;
		this.outcomes = outcomes;
		this.tallies = tallies;
		this.resolutions = resolutions;
	}

	/** O que a decisão fez dentro da alteração: as que saíram junto e o que foi gravado (ainda sem a contagem). */
	private record Decided(List<Long> leftTheQueue, Outcome outcome) {
	}

	/**
	 * Uma pendente na fila.
	 *
	 * @param statusPending algum lançamento ainda não efetivado na fonte (ADR-0014, item 10)
	 * @param payee         o favorecido: o cadastrado ou, sem cadastro, o nome informado como o Cofre o
	 *                      mostra; nulo sem contraparte
	 * @param guesses       o palpite e as alternativas, com o motivo; vazio sem base
	 */
	public record Item(Transaction transaction, Resolution resolution, boolean statusPending,
			String payee, List<CategoryGuesses.Guess> guesses) {
	}

	/**
	 * Uma revisada: saiu da fila por uma decisão da revisão e não voltou a ela.
	 *
	 * @param payee      o favorecido, como no {@link Item}
	 * @param how        como ficou
	 * @param chosen     a escolhida com que ela saiu junto; nula se ela é a escolhida ou se a escolhida não
	 *                   existe mais (foi juntada a outra)
	 * @param chosenName o nome da escolhida; nulo com ela
	 */
	public record Reviewed(Transaction transaction, Resolution resolution, String payee,
			ReviewMark.How how, Transaction chosen, String chosenName) {
	}

	/**
	 * A decisão da revisão.
	 *
	 * @param resolution   o que a tela de resolução mostra dela depois da decisão, na mesma transação do banco
	 * @param leftTheQueue as outras pendentes que saíram da fila junto (o cadastro passou a alcançá-las)
	 * @param outcome      o que a decisão gravou (para o aviso), com a contagem da alteração
	 */
	public record Decision(Transaction transaction, GetResolutionUseCase.View resolution, List<Long> leftTheQueue,
			Outcome outcome) {
	}

	/**
	 * A mudança de uma revisada (ADR-0033, item 5).
	 *
	 * @param accountId a categoria nova
	 */
	public record EditCommand(long transactionId, long accountId) {
	}

	/**
	 * O que a mudança de uma revisada faz, sem gravar: os mesmos critérios da mudança.
	 *
	 * @param staying       as da mesma alteração de revisão que ficam onde estão
	 * @param payee         o favorecido; nulo sem contraparte
	 * @param ruleBefore    a conta que a regra do favorecido que decide a transação dá hoje; nula sem regra
	 */
	public record EditPreview(List<Transaction> staying, String payee, Long ruleBefore) {
	}

	/**
	 * A mudança de uma revisada, feita.
	 *
	 * @param resolution o que a tela de resolução mostra dela depois da mudança, na mesma transação do banco
	 * @param outcome    o que a mudança gravou (só esta), com a contagem da alteração
	 */
	public record Edit(Transaction transaction, GetResolutionUseCase.View resolution, Outcome outcome) {
	}

	/** O mês na revisão: a fila e as revisadas, de uma leitura só do Livro. */
	public record Month(List<Item> pending, List<Reviewed> reviewed) {
	}

	/**
	 * O mês na revisão.
	 *
	 * @param month o mês (pela data da operação)
	 */
	@Transactional(readOnly = true)
	public Month month(YearMonth month) {
		List<Transaction> ofTheMonth = ofTheMonth(month);
		return new Month(queue(ofTheMonth), reviewed(ofTheMonth));
	}

	/**
	 * Lista a fila de revisão.
	 *
	 * @param month o mês da fila (pela data da operação)
	 */
	public List<Item> queue(YearMonth month) {
		return queue(ofTheMonth(month));
	}

	/** As transações do mês, filtradas no banco pela data (ADR-0052, item 6: o mês basta; sem mês não há leitura). */
	private List<Transaction> ofTheMonth(YearMonth month) {
		return transactions.findByPeriod(month.atDay(1), month.atEndOfMonth(), null);
	}

	private List<Item> queue(List<Transaction> ofTheMonth) {
		List<Transaction> pending = ofTheMonth.stream().filter(Transaction::isPending).toList();
		Map<Long, Resolution> resolutions = reclassifier.resolutionsOf(pending);
		CategoryGuesses guesses = pending.isEmpty() ? null : guesses(pending);
		return pending.stream().map(tx -> {
			Resolution resolution = resolutions.get(tx.id());
			String payee = payeeName(tx, resolution, remembersByDefault(tx));
			return new Item(tx, resolution, tx.facts().stream().anyMatch(fact -> fact.status() == EntryStatus.PENDING),
					payee, guesses.forTransaction(tx));
		}).toList();
	}

	/**
	 * O palpite das pendentes (#558, etapa 3): o histórico inteiro, agregado no banco ({@link TallyRepository}), e o
	 * classificador das pendentes, das contrapartes dos grupos e das contas deles.
	 */
	private CategoryGuesses guesses(List<Transaction> pending) {
		List<CategoryGuesses.Tally> tallies = this.tallies.classified();
		Set<Long> accountIds = tallies.stream().map(CategoryGuesses.Tally::accountId).collect(Collectors.toSet());
		Classifier classifier = reclassifier.classifierFor(pending, new Also(Set.of(), accountIds, Set.of()),
				tallies.stream().map(CategoryGuesses.Tally::counterparty).filter(Objects::nonNull).distinct().toList());
		return CategoryGuesses.of(classifier, tallies,
				companyNames.activityClasses(Candidates.cnpjs(classifier.payees().all(), List.of())));
	}

	/**
	 * As revisadas do mês, da mais antiga para a mais nova: as que têm a marca (a que volta para a fila a
	 * perde, {@link ForgetReviewOnChangeSetClose}).
	 */
	private List<Reviewed> reviewed(List<Transaction> ofTheMonth) {
		List<Transaction> done = ofTheMonth.stream().filter(tx -> !tx.isPending()).toList();
		Map<Long, ReviewMark> marked = marks.findByTransactions(done.stream().map(Transaction::id).toList())
			.stream()
			.collect(Collectors.toMap(ReviewMark::transactionId, mark -> mark));
		List<Transaction> reviewed = done.stream()
			.filter(tx -> marked.containsKey(tx.id()))
			.sorted(Comparator.comparing(Transaction::date).thenComparing(Transaction::id))
			.toList();
		// a escolhida pode ser de outro mês: vem pelo id
		Map<Long, Transaction> all = new HashMap<>();
		ofTheMonth.forEach(tx -> all.put(tx.id(), tx));
		Set<Long> outside = reviewed.stream()
			.map(tx -> marked.get(tx.id()))
			.filter(mark -> !mark.isChosen() && !all.containsKey(mark.decidedWith()))
			.map(ReviewMark::decidedWith)
			.collect(Collectors.toCollection(LinkedHashSet::new));
		transactions.findByIds(outside).forEach(tx -> all.put(tx.id(), tx));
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
			return new Reviewed(tx, resolution, payeeName(tx, resolution, remembersByDefault(tx)), mark.how(), with,
					with == null ? null : resolutions.get(with.id()).name());
		}).toList();
	}

	/**
	 * Decide uma pendente e marca a escolhida e as que saíram junto (ADR-0033, item 4), na mesma alteração: com
	 * "Sempre para", o cadastro novo já é reaplicado nas pendentes aqui dentro (o fim da alteração, que faria o
	 * mesmo, não muda mais nada), para as que saem serem conhecidas antes de a alteração fechar.
	 */
	@Transactional
	public Recorded<Decision> decide(CorrectTransactionUseCase.Command command) {
		long id = command.transactionId();
		boolean byRule = command.scope() == CorrectTransactionUseCase.Scope.RULE;
		if (byRule && !transactions.findExisting(id).isPending()) {
			throw new IllegalArgumentException("A regra da revisão parte de uma transação pendente");
		}
		boolean always = byRule || command.scope() == CorrectTransactionUseCase.Scope.PAYEE;
		Recorded<Decided> recorded = recorder.recorded(ChangeCause.REVIEW, () -> {
			Outcome outcome = correct.review(command);
			if (always) {
				reclassifier.reapply();
			}
			List<Long> left = leftTheQueue().stream().filter(other -> other != id).toList();
			if (!transactions.findExisting(id).isPending()) {
				ReviewMark chosen = byRule ? ReviewMark.chosenByRule(id) : ReviewMark.chosen(id, always);
				marks.save(chosen);
				left.forEach(other -> marks.save(chosen.along(other)));
			}
			return new Decided(left, outcome);
		});
		Decided decided = recorded.value();
		GetResolutionUseCase.View view = resolutions.of(id);
		return new Recorded<>(new Decision(view.transaction(), view, decided.leftTheQueue(),
				decided.outcome().withAlong(outcomes.along(recorded.changeSetId(), id))), recorded.changeSetId());
	}

	/** O que a mudança de uma revisada faria (ADR-0033, item 5), sem gravar nada. */
	public EditPreview previewEdit(EditCommand command) {
		EditPlan plan = plan(command);
		return new EditPreview(plan.staying(), plan.payeeName(), plan.ruleBefore());
	}

	/**
	 * Muda uma revisada na própria revisão (ADR-0033, item 5), numa alteração de revisão nova: só esta muda, e a regra
	 * do favorecido fica como está (ADR-0036, item 5). As outras já classificadas não mudam (item 3). Esta passa
	 * a ser a escolhida; o fora da rotina dela fica.
	 *
	 * @throws IllegalArgumentException se ela não é uma revisada
	 */
	@Transactional
	public Recorded<Edit> edit(EditCommand command) {
		long id = command.transactionId();
		Recorded<Outcome> recorded = recorder.recorded(ChangeCause.REVIEW, () -> {
			EditPlan plan = plan(command);
			Boolean extraordinary = plan.transaction().extraordinary() ? Boolean.TRUE : null;
			Outcome done = correct.review(new CorrectTransactionUseCase.Command(id,
					CorrectTransactionUseCase.Scope.ONLY_THIS, command.accountId(), null, null, extraordinary, null,
					Set.of(), null));
			ReviewMark.edited(id, false, List.of()).forEach(marks::save);
			Classifier now = reclassifier.classifierFor(List.of(plan.transaction()), Also.accounts(command.accountId()));
			recorder.describe("Revisão alterada: " + now.resolve(plan.transaction()).name() + " → "
					+ Labels.account(now, command.accountId()) + " · só esta");
			return done;
		});
		GetResolutionUseCase.View view = resolutions.of(id);
		return new Recorded<>(new Edit(view.transaction(), view,
				recorded.value().withAlong(outcomes.along(recorded.changeSetId(), id))), recorded.changeSetId());
	}

	/**
	 * A mudança de uma revisada, calculada sobre o cadastro de agora: a prévia e a mudança usam a mesma.
	 */
	private record EditPlan(Transaction transaction, String payeeName,
			List<Transaction> staying, Long ruleBefore) {
	}

	private EditPlan plan(EditCommand command) {
		long id = command.transactionId();
		// a marca e as da mesma decisão primeiro: a transação e o grupo dela vêm numa leitura só (#565)
		Optional<ReviewMark> found = marks.findByTransaction(id);
		List<Long> sameDecision = found.map(mark -> marks.findByDecision(mark.decidedWith())
			.stream()
			.map(ReviewMark::transactionId)
			.filter(other -> other != id)
			.toList()).orElse(List.of());
		Map<Long, Transaction> read = new HashMap<>();
		transactions.findByIds(Stream.concat(Stream.of(id), sameDecision.stream()).toList())
			.forEach(other -> read.put(other.id(), other));
		Transaction tx = read.containsKey(id) ? read.get(id) : transactions.findExisting(id);
		if (found.isEmpty() || tx.isPending()) {
			throw new IllegalArgumentException("Esta transação não foi revisada");
		}
		Classifier now = reclassifier.classifierFor(List.of(tx));
		boolean rememberable = remembersByDefault(tx);
		Optional<Payee> payee = rememberable ? now.payees().resolveOrDraft(tx.facts().getFirst().counterparty())
				: Optional.empty();
		String payeeName = payeeName(tx, reclassifier.resolutionOf(tx), rememberable);
		List<Transaction> group = sameDecision.stream()
			.map(read::get)
			.filter(Objects::nonNull)
			.filter(other -> !other.isPending())
			.sorted(Comparator.comparing(Transaction::id))
			.toList();
		Rule deciding = payee.flatMap(p -> decidingFor(now, p, tx)).orElse(null);
		Long before = deciding == null ? null : deciding.then().counterAccountId();
		// só esta não mexe na regra do favorecido (ADR-0036, item 5): a transação vira manual e a regra fica
		return new EditPlan(tx, payeeName, group, before);
	}

	/** A regra do favorecido que decide a transação; vazio sem ela (ou com o favorecido ainda sem cadastro). */
	private static Optional<Rule> decidingFor(Classifier classifier, Payee payee, Transaction tx) {
		return payee.id() == null ? Optional.empty()
				: PayeeRules.deciding(classifier.rules(), payee.id(), tx.facts().getFirst());
	}

	/**
	 * As transações que saíram da fila até aqui na alteração aberta, pela ordem do id: pendentes antes dela (o primeiro
	 * antes da mudança) e não mais agora (o último depois, ou apagadas). Só a alteração mexe nelas: as que ela não tocou
	 * ficam como estavam.
	 */
	private List<Long> leftTheQueue() {
		return recorder.openChanges()
			.stream()
			.filter(change -> LedgerAggregates.TRANSACTION.equals(change.key().type()))
			.filter(change -> change.before() instanceof Transaction before && before.isPending())
			.filter(change -> !(change.after() instanceof Transaction after && after.isPending()))
			.map(change -> change.key().id())
			.distinct()
			.sorted()
			.toList();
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
