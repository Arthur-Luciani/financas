package dev.financas.application.transaction;

import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: dar (ou tirar, com texto vazio) um nome a uma transacao ("Churrasco"), no
 * lugar do favorecido do extrato. Vale so para ela (ADR-0008) e funciona em qualquer
 * transacao, inclusive entradas e estornos que o sistema categorizou sozinho.
 */
@Component
public class SetTitleUseCase {

	private final TransactionRepository transactionRepository;

	public SetTitleUseCase(TransactionRepository transactionRepository) {
		this.transactionRepository = transactionRepository;
	}

	@Transactional
	public Transaction execute(long transactionId, String title) {
		Transaction transaction = transactionRepository.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação " + transactionId + " não existe"));
		return transactionRepository.save(transaction.withTitle(title));
	}
}
