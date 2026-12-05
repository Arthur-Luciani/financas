package dev.financas.ledger.application.account;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.ChartOfAccounts;

/** Caso de uso: subir ou descer uma conta entre as irmãs ativas; nos extremos, nada muda. */
@Component
public class MoveAccountUseCase {

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public MoveAccountUseCase(AccountRepository accounts, ChangeRecorder recorder) {
		this.accounts = accounts;
		this.recorder = recorder;
	}

	@Transactional
	public Recorded<Account> execute(long id, ChartOfAccounts.Direction direction) {
		return recorder.recorded(ChangeCause.ACCOUNTS, () -> {
			Account account = accounts.findExisting(id);
			new ChartOfAccounts(accounts.findSiblings(account.parentId(), account.klass())).move(id, direction).forEach(accounts::save);
			recorder.describe("Reordenar: " + account.name());
			return accounts.findExisting(id);
		});
	}
}
