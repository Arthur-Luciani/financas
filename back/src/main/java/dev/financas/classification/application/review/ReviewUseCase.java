package dev.financas.classification.application.review;

import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.review.ReviewMark;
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
 * delas, só esta ou "Sempre para" o favorecido, num lote de revisão que marca a escolhida e as que saem
 * junto.
 */
@Component
public class ReviewUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final CorrectTransactionUseCase correct;

	private final ReviewMarkRepository marks;

	private final ChangeRecorder recorder;

	public ReviewUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			CorrectTransactionUseCase correct, ReviewMarkRepository marks, ChangeRecorder recorder) {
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
	 */
	public record Item(Transaction transaction, Resolution resolution, boolean statusPending, boolean remember,
			String payee, List<Transaction> alike) {
	}

	/**
	 * Uma revisada: saiu da fila por uma decisão da revisão e não voltou a ela.
	 *
	 * @param how        como ficou
	 * @param chosen     a escolhida com que ela saiu junto; nula se ela é a escolhida ou se a escolhida não
	 *                   existe mais (foi juntada a outra)
	 * @param chosenName o nome da escolhida; nulo com ela
	 */
	public record Reviewed(Transaction transaction, Resolution resolution, ReviewMark.How how, Transaction chosen,
			String chosenName) {
	}

	/**
	 * A decisão da revisão.
	 *
	 * @param leftTheQueue as outras pendentes que saíram da fila junto (o cadastro passou a alcançá-las)
	 */
	public record Decision(Transaction transaction, List<Long> leftTheQueue) {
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
		// as iguais de um favorecido são as mesmas para todas as dele: uma varredura por favorecido
		Map<Set<PayeeIdentifier>, List<Transaction>> reached = new HashMap<>();
		return pending.stream().map(tx -> {
			Resolution resolution = resolutions.get(tx.id());
			boolean remember = remembersByDefault(tx);
			String payee = resolution.payeeName() != null || !remember ? resolution.payeeName()
					: DisplayNames.of(tx.facts().getFirst().counterparty().name().strip());
			List<Transaction> alike = !remember ? List.of()
					: classifier.payees()
						.resolveOrDraft(tx.facts().getFirst().counterparty())
						.map(draft -> reached.computeIfAbsent(draft.identifiers(),
								identifiers -> classifier.reachedByDefault(draft, allPending)))
						.orElse(List.of())
						.stream()
						.filter(other -> !other.id().equals(tx.id()))
						.toList();
			return new Item(tx, resolution, tx.facts().stream().anyMatch(fact -> fact.status() == EntryStatus.PENDING),
					remember, payee, alike);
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
			return new Reviewed(tx, resolutions.get(tx.id()), mark.how(), with,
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
		boolean always = command.scope() == CorrectTransactionUseCase.Scope.PAYEE;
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
				ReviewMark chosen = ReviewMark.chosen(id, always);
				marks.save(chosen);
				left.forEach(other -> marks.save(chosen.along(other)));
			}
			return left;
		});
		return new Recorded<>(new Decision(transactions.findExisting(id), recorded.value()), recorded.batchId());
	}

	private Set<Long> pendingIds() {
		return transactions.findAll()
			.stream()
			.filter(Transaction::isPending)
			.map(Transaction::id)
			.collect(Collectors.toSet());
	}

	private static boolean remembersByDefault(Transaction tx) {
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		return tx.facts().size() == 1 && reported != null && CounterpartyNames.key(reported.name()) != null;
	}
}
