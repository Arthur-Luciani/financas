package dev.financas.classification.application.review;

import java.time.YearMonth;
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
import dev.financas.classification.domain.payee.Payee;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A revisão (ADR-0002): a fila das transações pendentes de classificação, da mais antiga para a mais
 * nova, mês a mês; e a decisão sobre uma delas, com "lembrar" (para o favorecido ou pelo valor), num
 * lote de revisão.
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
	 * @param remember      o padrão do "lembrar": estabelecimento sim; pessoa e genérico, não
	 */
	public record Item(Transaction transaction, Resolution resolution, boolean statusPending, boolean remember) {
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
		Classifier classifier = reclassifier.classifier();
		List<Transaction> pending = transactions.findAll()
			.stream()
			.filter(Transaction::isPending)
			.filter(tx -> month == null || YearMonth.from(tx.date()).equals(month))
			.toList();
		Map<Long, Resolution> resolutions = reclassifier.resolutionsOf(pending);
		return pending.stream()
			.map(tx -> new Item(tx, resolutions.get(tx.id()),
					tx.facts().stream().anyMatch(fact -> fact.status() == EntryStatus.PENDING),
					remembersByDefault(tx, classifier)))
			.toList();
	}

	@Transactional
	public Recorded<Decision> decide(CorrectTransactionUseCase.Command command) {
		Set<Long> pendingBefore = pendingIds();
		Recorded<Transaction> recorded = correct.correct(command, ChangeCause.REVIEW);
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

	private static boolean remembersByDefault(Transaction tx, Classifier classifier) {
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		if (tx.facts().size() != 1 || reported == null || CounterpartyNames.key(reported.name()) == null) {
			return false;
		}
		boolean generic = classifier.payeeOf(tx).map(Payee::isGeneric).orElse(false)
				|| CounterpartyNames.isGeneric(CounterpartyNames.key(reported.name()));
		return !generic && !CounterpartyNames.isPerson(reported.personType(), reported.name());
	}
}
