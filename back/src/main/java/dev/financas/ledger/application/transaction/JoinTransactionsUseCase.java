package dev.financas.ledger.application.transaction;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: juntar duas transações numa só (transferência, estorno, pagamento de fatura;
 * ADR-0014, item 6) e separar o que foi juntado. As duas são decisões e se desfazem pelo
 * histórico: juntar grava a que fica e apaga a absorvida; separar grava as partes, e a primeira
 * mantém o id. Os lançamentos de fato mantêm os ids, só mudam de transação.
 */
@Component
public class JoinTransactionsUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public JoinTransactionsUseCase(TransactionRepository transactions, AccountRepository accounts,
			ChangeRecorder recorder) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.recorder = recorder;
	}

	/** Junta {@code otherId} em {@code id}: fica o id de {@code id}, a outra deixa de existir. */
	@Transactional
	public Recorded<Transaction> join(long id, long otherId) {
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Transaction tx = transactions.findExisting(id);
			Transaction other = transactions.findExisting(otherId);
			if (transactions.isOpeningBalance(tx) || transactions.isOpeningBalance(other)) {
				throw new IllegalStateException("O saldo de abertura não se junta com outra transação");
			}
			Transaction joined = tx.join(other, ClassificationSource.MANUAL);
			recorder.describe("Juntar 2 transações");
			return transactions.saveAll(List.of(joined), List.of(otherId)).getFirst();
		});
	}

	/** Separa a transação juntada: cada fato volta a ser uma transação pendente. */
	@Transactional
	public Recorded<List<Transaction>> separate(long id) {
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Transaction tx = transactions.findExisting(id);
			List<Transaction> parts = tx.separate(accounts.findSystem(SystemAccount.SUSPENSE));
			recorder.describe("Separar em " + parts.size() + " transações");
			return transactions.saveAll(parts, List.of());
		});
	}
}
