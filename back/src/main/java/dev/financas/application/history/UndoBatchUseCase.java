package dev.financas.application.history;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.rule.RuleRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: desfazer um lote do historico (ADR-0010, entrega 3).
 *
 * <ol>
 * <li><b>Conflito pelo estado:</b> cada transacao, favorecido e regra do lote precisa estar
 * exatamente como o lote deixou. Se algo mudou depois, nada e feito e a resposta lista os
 * lotes posteriores que mexeram nas mesmas coisas ({@link UndoConflictException}).</li>
 * <li>Aplica os "antes" num lote novo ({@code UNDO}) ligado ao desfeito. O historico nao
 * apaga nada; desfazer o desfazer e refazer.</li>
 * </ol>
 *
 * Os favorecidos voltam antes das transacoes, e na ordem que evita nome do extrato
 * duplicado: primeiro os que mudaram, depois sai o que foi criado, por fim volta o que
 * deixou de existir (juntado em outro ou apagado). As regras voltam depois dos favorecidos
 * (a regra nao tem FK para o favorecido, entao a ordem entre elas nao importa).
 */
@Component
public class UndoBatchUseCase {

	private static final String UNDO_PREFIX = "Desfazer: ";
	private static final String REDO_PREFIX = "Refazer: ";

	private final ChangeHistory history;
	private final ChangeRecorder recorder;
	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final RuleRepository ruleRepository;

	public UndoBatchUseCase(ChangeHistory history, ChangeRecorder recorder, TransactionRepository transactionRepository,
			PayeeRepository payeeRepository, RuleRepository ruleRepository) {
		this.history = history;
		this.recorder = recorder;
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.ruleRepository = ruleRepository;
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
			restoreRules(batch.rules());
			for (ChangeBatch.TransactionChange change : batch.transactions()) {
				Transaction t = transactionRepository.findById(change.transactionId()).orElseThrow();
				TransactionDecision b = change.before();
				transactionRepository.save(t.withDecisions(b.categoryId(), b.source(), b.extraordinary(), b.title(),
						b.note()));
			}
			restoreFacts(batch.facts());
			return (int) Stream
				.concat(batch.transactions().stream().map(ChangeBatch.TransactionChange::transactionId),
						batch.facts().stream().map(ChangeBatch.FactChange::transactionId))
				.distinct()
				.count();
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
		List<Long> changedRules = new ArrayList<>();
		for (ChangeBatch.RuleChange change : batch.rules()) {
			Rule now = ruleRepository.findById(change.ruleId()).orElse(null);
			if (!Objects.equals(now, change.after())) {
				changedRules.add(change.ruleId());
			}
		}
		for (ChangeBatch.FactChange change : batch.facts()) {
			Transaction now = transactionRepository.findById(change.transactionId()).orElse(null);
			boolean same = change.after() == null ? now == null
					: now != null && ChangeRecorder.sameFacts(now, change.after());
			if (!same) {
				changedTransactions.add(change.transactionId());
			}
		}
		if (!changedTransactions.isEmpty() || !changedPayees.isEmpty() || !changedRules.isEmpty()) {
			throw new UndoConflictException(
					history.laterTouching(batch.id(), changedTransactions, changedPayees, changedRules));
		}
	}

	/**
	 * Volta os fatos de uma releitura: as linhas que ficaram vao para posicoes temporarias
	 * (a posicao no extrato e unica), sai a que entrou, volta a que saiu (mesmo id e
	 * decisoes de antes) e as que ficaram recebem os fatos e a posicao de antes.
	 */
	private void restoreFacts(List<ChangeBatch.FactChange> changes) {
		int temp = 0;
		for (ChangeBatch.FactChange c : changes) {
			if (c.before() != null && c.after() != null) {
				Transaction now = transactionRepository.findById(c.transactionId()).orElseThrow();
				transactionRepository.save(now.withSequence(-(++temp)));
			}
		}
		for (ChangeBatch.FactChange c : changes) {
			if (c.before() == null) {
				transactionRepository.deleteById(c.transactionId());
			}
		}
		for (ChangeBatch.FactChange c : changes) {
			if (c.after() == null) {
				transactionRepository.restore(c.before());
			}
		}
		for (ChangeBatch.FactChange c : changes) {
			if (c.before() != null && c.after() != null) {
				Transaction now = transactionRepository.findById(c.transactionId()).orElseThrow();
				transactionRepository.save(now.withFactsOf(c.before()));
			}
		}
	}

	/** Sai a regra criada; a que mudou ou foi excluida volta como era (mesmo id e prioridade). */
	private void restoreRules(List<ChangeBatch.RuleChange> changes) {
		for (ChangeBatch.RuleChange c : changes) {
			if (c.before() == null) {
				ruleRepository.deleteById(c.ruleId());
			}
			else {
				ruleRepository.restore(c.before());
			}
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
