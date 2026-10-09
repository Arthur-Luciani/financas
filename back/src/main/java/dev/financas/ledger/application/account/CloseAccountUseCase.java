package dev.financas.ledger.application.account;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;

/**
 * Caso de uso: encerrar uma conta sua. Ela continua no histórico, mas não recebe lançamento depois
 * da data; por isso não se encerra antes de um lançamento que ela já tem.
 */
@Component
public class CloseAccountUseCase {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final ChangeRecorder recorder;

	public CloseAccountUseCase(AccountRepository accounts, TransactionRepository transactions,
			ChangeRecorder recorder) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.recorder = recorder;
	}

	@Transactional
	public Recorded<Account> execute(long id, LocalDate on) {
		return recorder.recorded(ChangeCause.ACCOUNTS, () -> {
			Account account = accounts.findExisting(id);
			Account closed = account.close(on);
			if (transactions.hasEntriesAfter(id, on)) {
				throw new IllegalStateException(
						"\"" + account.name() + "\" tem lançamentos depois de " + on.format(DATE));
			}
			recorder.describe("Encerrar: " + account.name());
			return accounts.save(closed);
		});
	}
}
