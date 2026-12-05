package dev.financas.ledger.application.account;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.ChartOfAccounts;

/**
 * Caso de uso: renomear e/ou arquivar ou restaurar uma conta (campos nulos não mudam), como no
 * ADR-0003: arquivar a mãe arquiva as filhas; restaurar a filha exige a mãe ativa; restaurar a mãe
 * não restaura as filhas. Arquivada, a conta some das opções, mas as transações continuam com ela.
 */
@Component
public class UpdateAccountUseCase {

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public UpdateAccountUseCase(AccountRepository accounts, ChangeRecorder recorder) {
		this.accounts = accounts;
		this.recorder = recorder;
	}

	@Transactional
	public Recorded<Account> execute(long id, String name, Boolean archived) {
		return recorder.recorded(ChangeCause.ACCOUNTS, () -> {
			Account account = accounts.findExisting(id);
			String original = account.name();
			if (name != null) {
				new ChartOfAccounts(accounts.findNameCandidates(Account.normalizeName(name))).ensureNameAvailable(name, id);
				account = accounts.save(account.rename(name));
				if (!account.name().equals(original)) {
					recorder.describe("Renomear: " + original + " → " + account.name());
				}
			}
			if (Boolean.TRUE.equals(archived) && !account.archived()) {
				List<Account> changed = new ChartOfAccounts(withChildren(account)).archive(id);
				changed.forEach(accounts::save);
				recorder.describe("Arquivar: " + account.name());
			}
			else if (Boolean.FALSE.equals(archived) && account.archived()) {
				accounts.save(new ChartOfAccounts(withParent(account)).restore(id));
				recorder.describe("Restaurar: " + account.name());
			}
			return accounts.findExisting(id);
		});
	}

	/** A conta e as filhas dela: o que arquivar usa do plano. */
	private List<Account> withChildren(Account account) {
		List<Account> slice = new ArrayList<>(accounts.findChildren(account.id()));
		slice.add(account);
		return slice;
	}

	/** A conta e a mãe dela: o que restaurar usa do plano. */
	private List<Account> withParent(Account account) {
		return account.isTopLevel() ? List.of(account) : List.of(account, accounts.findExisting(account.parentId()));
	}
}
