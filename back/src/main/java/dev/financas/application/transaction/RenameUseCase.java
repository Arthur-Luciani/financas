package dev.financas.application.transaction;

import java.time.Instant;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.rule.Reclassifier;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: dar nome a uma transacao (ADR-0008). Funciona em qualquer transacao,
 * inclusive entradas e estornos que o sistema categorizou sozinho.
 *
 * <ul>
 * <li>{@link Scope#ONLY_THIS}: o nome vale so para ela ("Churrasco"). Vazio, ou igual ao
 * nome que ela ja teria sem ele (apelido ou extrato), tira o nome.</li>
 * <li>{@link Scope#PAYEE}: o nome vira o apelido do favorecido (cadastrado agora, se
 * preciso) e vale para todas as transacoes dele; esta deixa de ter nome proprio. Vazio,
 * ou igual ao nome do extrato, tira o apelido.</li>
 * </ul>
 */
@Component
public class RenameUseCase {

	public enum Scope {
		ONLY_THIS, PAYEE
	}

	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final Reclassifier reclassifier;
	private final ChangeRecorder recorder;

	public RenameUseCase(TransactionRepository transactionRepository, PayeeRepository payeeRepository,
			Reclassifier reclassifier, ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
	}

	@Transactional
	public Transaction execute(long transactionId, String name, Scope scope) {
		return recorder.within(ChangeCause.DRAWER, () -> executeRecorded(transactionId, name, scope));
	}

	private Transaction executeRecorded(long transactionId, String name, Scope scope) {
		Transaction transaction = transactionRepository.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação " + transactionId + " não existe"));
		String wanted = name == null ? "" : name.strip();

		recorder.describe(scope == Scope.PAYEE
				? "Apelido de " + transaction.originalName() + ": " + (wanted.isEmpty() ? "removido" : wanted)
				: "Nome: " + transaction.originalName() + " → " + (wanted.isEmpty() ? "sem nome" : wanted));
		if (scope == Scope.PAYEE) {
			String key = transaction.counterpartyKey();
			if (key == null) {
				throw new IllegalArgumentException("Esta transação não tem favorecido para receber um apelido");
			}
			Instant now = Instant.now();
			payeeRepository.save(payeeRepository.findByKey(key)
				.orElseGet(() -> Payee.createFor(key, now))
				.withNickname(wanted.equals(transaction.originalName()) ? null : wanted, now));
			return transactionRepository.save(transaction.withTitle(null));
		}

		String withoutTitle = reclassifier.classifier().nameOf(transaction.withTitle(null)).name();
		return transactionRepository.save(transaction.withTitle(wanted.equals(withoutTitle) ? null : wanted));
	}
}
