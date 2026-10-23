package dev.financas.ledger.web.account;

import java.time.LocalDate;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.SystemAccount;
import org.jspecify.annotations.Nullable;

/**
 * Uma conta na API.
 *
 * @param category conta de despesa ou de receita: na interface, "categoria"
 * @param system   o código da conta de sistema; nulo nas demais
 */
public record AccountView(long id, String name, AccountClass klass, AccountType type, boolean category, @Nullable Long parentId,
		int position, boolean archived, @Nullable SystemAccount system, @Nullable LocalDate openedOn, @Nullable LocalDate closedOn,
		@Nullable String institution, @Nullable String identification) {

	public static AccountView of(Account a) {
		BankDetails bank = a.details() instanceof BankDetails details ? details : null;
		return new AccountView(a.id(), a.name(), a.klass(), a.type(), a.isCategory(), a.parentId(), a.position(),
				a.archived(), a.system(), a.openedOn(), a.closedOn(), bank == null ? null : bank.institution(),
				bank == null ? null : bank.identification());
	}
}
