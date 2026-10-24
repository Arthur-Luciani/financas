package dev.financas.classification.application.review;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.history.application.Recorded;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A revisão (ADR-0002): a fila das transações pendentes de classificação, da mais antiga para a mais
 * nova, mês a mês; e a decisão sobre uma delas, só esta ou "Sempre para" o favorecido, num lote de
 * revisão.
 */
@Component
public class ReviewUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final CorrectTransactionUseCase correct;

	public ReviewUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			CorrectTransactionUseCase correct) {
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.correct = correct;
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
	 * A decisão da revisão.
	 *
	 * @param leftTheQueue as outras pendentes que saíram da fila junto (o cadastro passou a alcançá-las)
	 */
	public record Decision(Transaction transaction, List<Long> leftTheQueue) {
	}

	/**
	 * Lista a fila de revisão.
	 *
	 * @param month o mês da fila (pela data da operação); nulo = todos
	 */
	public List<Item> queue(YearMonth month) {
		List<Transaction> allPending = transactions.findAll().stream().filter(Transaction::isPending).toList();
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

	@Transactional
	public Recorded<Decision> decide(CorrectTransactionUseCase.Command command) {
		Set<Long> pendingBefore = pendingIds();
		Recorded<Transaction> recorded = correct.review(command);
		Set<Long> pendingAfter = pendingIds();
		List<Long> left = pendingBefore.stream()
			.filter(id -> id != command.transactionId() && !pendingAfter.contains(id))
			.sorted()
			.toList();
		return new Recorded<>(new Decision(recorded.value(), left), recorded.batchId());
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
