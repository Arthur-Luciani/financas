package dev.financas.application.transaction;

import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.domain.transaction.QuickNote;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: definir (ou apagar, com texto vazio) a anotacao de uma transacao - usado
 * quando uma anotacao colada bate com mais de uma transacao e o usuario escolhe, e na
 * gaveta de correcao.
 */
@Component
public class SetNoteUseCase {

	private final TransactionRepository transactionRepository;
	private final ChangeRecorder recorder;

	public SetNoteUseCase(TransactionRepository transactionRepository,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.recorder = recorder;
	}

	@Transactional
	public Transaction execute(long transactionId, String note) {
		return recorder.within(ChangeCause.NOTES, () -> executeRecorded(transactionId, note));
	}

	private Transaction executeRecorded(long transactionId, String note) {
		Transaction transaction = transactionRepository.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação " + transactionId + " não existe"));
		if (note != null && note.strip().length() > QuickNote.MAX_TEXT_LENGTH) {
			throw new IllegalArgumentException("Anotação com no máximo " + QuickNote.MAX_TEXT_LENGTH + " caracteres");
		}
		recorder.describe("Anotação: " + transaction.originalName());
		return transactionRepository.save(transaction.withNote(note));
	}
}
