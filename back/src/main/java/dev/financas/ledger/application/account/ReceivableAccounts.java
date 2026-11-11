package dev.financas.ledger.application.account;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.stereotype.Component;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.ChartOfAccounts;

/**
 * As contas a receber do racha (ADR-0048, itens 1 e 2): a mãe "A receber" e uma filha por devedor, criadas na
 * primeira divisão. Grava pelo repositório, dentro da alteração de quem chama.
 */
@Component
public class ReceivableAccounts {

	/** O nome da mãe. */
	public static final String PARENT_NAME = "A receber";

	private final AccountRepository accounts;

	public ReceivableAccounts(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/**
	 * A conta do devedor: acha a filha de mesmo nome (sem diferenciar caixa), restaurando-a se estava arquivada, ou
	 * cria; a mãe nasce junto, se ainda não existe.
	 */
	public Account ensureFor(String debtorName) {
		String name = Account.normalizeName(debtorName);
		List<Account> all = accounts.findAll();
		Account parent = all.stream()
			.filter(a -> a.type() == AccountType.RECEIVABLE && a.isTopLevel())
			.findFirst()
			.orElse(null);
		if (parent != null && parent.archived()) {
			parent = accounts.save(parent.restore());
		}
		if (parent == null) {
			ChartOfAccounts chart = new ChartOfAccounts(all);
			chart.ensureNameAvailable(PARENT_NAME, null);
			parent = accounts.save(Account.receivable(PARENT_NAME, chart.nextPosition(null)));
			all = accounts.findAll();
		}
		String wanted = name.toLowerCase(Locale.ROOT);
		for (Account child : all) {
			if (child.type() == AccountType.RECEIVABLE && Objects.equals(child.parentId(), parent.id())
					&& child.name().toLowerCase(Locale.ROOT).equals(wanted)) {
				return child.archived() ? accounts.save(child.restore()) : child;
			}
		}
		ChartOfAccounts chart = new ChartOfAccounts(all);
		chart.ensureNameAvailable(name, null);
		return accounts.save(Account.childOf(parent, name, chart.nextPosition(parent.id())));
	}
}
