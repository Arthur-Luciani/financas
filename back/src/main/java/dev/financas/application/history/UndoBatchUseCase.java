package dev.financas.application.history;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: desfazer um lote do historico (ADR-0010, entrega 3).
 *
 * <ol>
 * <li><b>Conflito pelo estado:</b> cada transacao e cada favorecido do lote precisa estar
 * exatamente como o lote deixou. Se algo mudou depois, nada e feito e a resposta lista os
 * lotes posteriores que mexeram nas mesmas coisas ({@link UndoConflictException}).</li>
 * <li>Aplica os "antes" num lote novo ({@code UNDO}) ligado ao desfeito. O historico nao
 * apaga nada; desfazer o desfazer e refazer.</li>
 * </ol>
 *
 * Os favorecidos voltam antes das transacoes, e na ordem que evita nome do extrato
 * duplicado: primeiro os que mudaram, depois sai o que foi criado, por fim volta o que
 * deixou de existir (juntado em outro ou apagado).
 */
@Component
public class UndoBatchUseCase {

	private static final String UNDO_PREFIX = "Desfazer: ";
	private static final String REDO_PREFIX = "Refazer: ";

	private final ChangeHistory history;
	private final ChangeRecorder recorder;
	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;

	public UndoBatchUseCase(ChangeHistory history, ChangeRecorder recorder, TransactionRepository transactionRepository,
			PayeeRepository payeeRepository) {
		this.history = history;
		this.recorder = recorder;
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
	}

	/** @return quantas transacoes voltaram */
	@Transactional
	public int execute(long batchId) {
		ChangeHistory.StoredBatch batch = history.find(batchId)
			.orElseThrow(() -> new NoSuchElementException("Lote " + batchId + " não existe"));
		if (batch.undoneBy() != null) {
			throw new IllegalStateException("Este lote já foi desfeito");
		}
		ensureNothingChangedSince(batch);

		return recorder.within(ChangeCause.UNDO, () -> {
			recorder.markUndoes(batchId);
			recorder.describe(undoSummary(batch.summary()));
			restorePayees(batch.payees());
			for (ChangeBatch.TransactionChange change : batch.transactions()) {
				Transaction t = transactionRepository.findById(change.transactionId()).orElseThrow();
				TransactionDecision b = change.before();
				transactionRepository.save(t.withDecisions(b.categoryId(), b.source(), b.extraordinary(), b.title(),
						b.note()));
			}
			return batch.transactions().size();
		});
	}

	/**
	 * "Desfazer: X" para um lote comum; desfazer um "Desfazer: X" e "Refazer: X", e desfazer
	 * um "Refazer: X" volta a ser "Desfazer: X" (sem encadear prefixos).
	 */
	static String undoSummary(String summary) {
		if (summary.startsWith(UNDO_PREFIX)) {
			return REDO_PREFIX + summary.substring(UNDO_PREFIX.length());
		}
		if (summary.startsWith(REDO_PREFIX)) {
			return UNDO_PREFIX + summary.substring(REDO_PREFIX.length());
		}
		return UNDO_PREFIX + summary;
	}

	private void ensureNothingChangedSince(ChangeHistory.StoredBatch batch) {
		List<Long> changedTransactions = new ArrayList<>();
		for (ChangeBatch.TransactionChange change : batch.transactions()) {
			boolean same = transactionRepository.findById(change.transactionId())
				.map(t -> TransactionDecision.of(t).equals(change.after()))
				.orElse(false);
			if (!same) {
				changedTransactions.add(change.transactionId());
			}
		}
		List<Long> changedPayees = new ArrayList<>();
		for (ChangeBatch.PayeeChange change : batch.payees()) {
			Payee now = payeeRepository.findById(change.payeeId()).orElse(null);
			if (!ChangeRecorder.sameState(now, change.after())) {
				changedPayees.add(change.payeeId());
			}
		}
		if (!changedTransactions.isEmpty() || !changedPayees.isEmpty()) {
			throw new UndoConflictException(history.laterTouching(batch.id(), changedTransactions, changedPayees));
		}
	}

	private void restorePayees(List<ChangeBatch.PayeeChange> changes) {
		for (ChangeBatch.PayeeChange c : changes) {
			if (c.before() != null && c.after() != null) {
				payeeRepository.save(c.before());
			}
		}
		for (ChangeBatch.PayeeChange c : changes) {
			if (c.before() == null) {
				payeeRepository.deleteById(c.payeeId());
			}
		}
		for (ChangeBatch.PayeeChange c : changes) {
			if (c.after() == null) {
				payeeRepository.restore(c.before());
			}
		}
	}
}
