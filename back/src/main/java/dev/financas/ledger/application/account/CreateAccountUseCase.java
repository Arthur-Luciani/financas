package dev.financas.ledger.application.account;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.ChartOfAccounts;

/**
 * Caso de uso: criar uma conta sua, uma categoria (conta de despesa ou de receita) ou uma subconta.
 * O nome é único entre todas as contas; a nova vai para o fim das irmãs.
 */
@Component
public class CreateAccountUseCase {

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public CreateAccountUseCase(AccountRepository accounts, ChangeRecorder recorder) {
		this.accounts = accounts;
		this.recorder = recorder;
	}

	/**
	 * O pedido de criação de uma conta.
	 *
	 * @param type     o tipo; ignorado com {@code parentId} (a subconta tem o tipo da mãe)
	 * @param klass    a classe da categoria (despesa ou receita); as demais têm a classe do tipo
	 * @param parentId a mãe, para criar uma subconta; nulo = de topo
	 */
	public record Command(String name, AccountType type, AccountClass klass, Long parentId, String institution,
			String identification, LocalDate openedOn) {
	}

	@Transactional
	public Recorded<Account> execute(Command command) {
		return recorder.recorded(ChangeCause.ACCOUNTS, () -> {
			ChartOfAccounts chart = new ChartOfAccounts(accounts.findAll());
			chart.ensureNameAvailable(command.name(), null);
			Account account = build(command, chart);
			recorder.describe((account.isCategory() ? "Nova categoria: " : "Nova conta: ") + account.name());
			return accounts.save(account);
		});
	}

	private Account build(Command command, ChartOfAccounts chart) {
		int position = chart.nextPosition(command.parentId());
		if (command.parentId() != null) {
			return Account.childOf(accounts.findExisting(command.parentId()), command.name(), position);
		}
		if (command.type() == null) {
			throw new IllegalArgumentException("Informe o tipo da conta");
		}
		if (command.type() == AccountType.CATEGORY) {
			if (command.klass() == null) {
				throw new IllegalArgumentException("Informe se a categoria é de despesa ou de receita");
			}
			return Account.category(command.name(), command.klass(), position);
		}
		BankDetails details = command.institution() == null && command.identification() == null ? null
				: new BankDetails(command.institution(), command.identification());
		return Account.tracked(command.name(), command.type(), details, command.openedOn(), position);
	}
}
