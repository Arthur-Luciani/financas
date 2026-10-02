package dev.financas.application.review;

import java.time.Instant;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.payee.PayeeReclassifier;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: desfazer a ultima decisao da revisao, a partir do {@link ReviewResult}
 * devolvido por {@link CategorizeInReviewUseCase}:
 *
 * <ol>
 * <li>o cadastro do favorecido volta ao que era (ou e apagado, se a decisao o criou) e e
 * reaplicado, o que restaura as transacoes que ja o seguiam;</li>
 * <li>as transacoes que estavam pendentes voltam a ficar pendentes, a escolhida com o
 * nome que tinha antes.</li>
 * </ol>
 */
@Component
public class UndoReviewUseCase {

	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final PayeeReclassifier payeeReclassifier;
	private final ChangeRecorder recorder;

	public UndoReviewUseCase(TransactionRepository transactionRepository, PayeeRepository payeeRepository,
			PayeeReclassifier payeeReclassifier,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.payeeReclassifier = payeeReclassifier;
		this.recorder = recorder;
	}

	@Transactional
	public void execute(ReviewResult decision) {
		recorder.within(ChangeCause.UNDO, () -> executeRecorded(decision));
	}

	private void executeRecorded(ReviewResult decision) {
		recorder.describe("Desfazer revisão");
		ReviewResult.PayeeChange change = decision.payeeChange();
		if (change != null) {
			payeeRepository.findById(change.payeeId()).ifPresent(payee -> {
				Set<String> keys = Set.copyOf(payee.aliases());
				if (change.created()) {
					payeeRepository.deleteById(payee.id());
				}
				else {
					Instant now = Instant.now();
					Payee restored = payee.withNickname(change.previousNickname(), now)
						.withDefaultCategory(change.previousDefaultCategoryId(), now);
					payeeRepository.save(change.ruleAdded() ? restored.withoutFirstRule(now) : restored);
				}
				payeeReclassifier.reapply(keys);
			});
		}
		for (Long id : decision.transactionIds()) {
			transactionRepository.findById(id).ifPresent(t -> {
				Transaction reverted = t.uncategorize();
				boolean chosen = id.equals(decision.transactionIds().getFirst());
				transactionRepository.save(chosen && decision.titleChanged()
						? reverted.withTitle(decision.previousTitle()) : reverted);
			});
		}
	}
}
