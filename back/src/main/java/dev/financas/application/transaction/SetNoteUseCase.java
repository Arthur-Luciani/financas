package dev.financas.application.transaction;

import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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

	public SetNoteUseCase(TransactionRepository transactionRepository) {
		this.transactionRepository = transactionRepository;
	}

	@Transactional
	public Transaction execute(long transactionId, String note) {
		Transaction transaction = transactionRepository.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação " + transactionId + " não existe"));
		if (note != null && note.strip().length() > QuickNote.MAX_TEXT_LENGTH) {
			throw new IllegalArgumentException("Anotação com no máximo " + QuickNote.MAX_TEXT_LENGTH + " caracteres");
		}
		return transactionRepository.save(transaction.withNote(note));
	}
}
