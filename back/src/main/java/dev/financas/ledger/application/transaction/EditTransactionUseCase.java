package dev.financas.ledger.application.transaction;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: as decisões que não são a classificação: nome, anotação e extraordinário. Campo nulo
 * não muda; texto em branco limpa.
 */
@Component
public class EditTransactionUseCase {

	private final TransactionRepository transactions;

	private final ChangeRecorder recorder;

	public EditTransactionUseCase(TransactionRepository transactions, ChangeRecorder recorder) {
		this.transactions = transactions;
		this.recorder = recorder;
	}

	@Transactional
	public Recorded<Transaction> execute(long id, String title, String note, Boolean extraordinary) {
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Transaction tx = transactions.findExisting(id);
			List<String> what = new ArrayList<>();
			if (title != null) {
				tx = tx.withTitle(title);
				what.add(tx.title() == null ? "sem nome" : "nome " + tx.title());
			}
			if (note != null) {
				tx = tx.withNote(note);
				what.add(tx.note() == null ? "sem anotação" : "anotação");
			}
			if (extraordinary != null) {
				tx = tx.withExtraordinary(extraordinary);
				what.add(extraordinary ? "fora da rotina" : "do dia a dia");
			}
			recorder.describe("Editar: " + String.join(", ", what));
			return transactions.save(tx);
		});
	}
}
