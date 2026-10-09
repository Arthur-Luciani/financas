package dev.financas.ledger.domain.account;

import static dev.financas.ledger.domain.account.AccountClass.ASSET;
import static dev.financas.ledger.domain.account.AccountClass.EQUITY;
import static dev.financas.ledger.domain.account.AccountClass.EXPENSE;
import static dev.financas.ledger.domain.account.AccountClass.INCOME;
import static dev.financas.ledger.domain.account.AccountClass.LIABILITY;

import java.util.EnumSet;
import java.util.Set;

/** O tipo da conta e as classes que ele admite (ADR-0014, item 2). */
public enum AccountType {

	CHECKING(ASSET), SAVINGS(ASSET), PAYMENT(ASSET), INVESTMENT(ASSET), CASH(ASSET),
	/** Conta sua que o Cofre não acompanha (sem lançamentos de fato): destino das transferências. */
	OWN_UNTRACKED(ASSET),
	CREDIT_CARD(LIABILITY), LOAN(LIABILITY),
	/** Categoria: conta de despesa (gasto) ou de receita. */
	CATEGORY(EXPENSE, INCOME),
	/** Contas internas do sistema ("A classificar", "Saldo inicial"). */
	SYSTEM(EQUITY);

	private final Set<AccountClass> classes;

	AccountType(AccountClass first, AccountClass... others) {
		this.classes = EnumSet.of(first, others);
	}

	public boolean allows(AccountClass klass) {
		return classes.contains(klass);
	}

	/** A classe do tipo, quando ele só admite uma. */
	public AccountClass singleClass() {
		if (classes.size() != 1) {
			throw new IllegalArgumentException("O tipo " + this + " admite mais de uma classe");
		}
		return classes.iterator().next();
	}

	/** Conta sua acompanhada: recebe lançamentos de fato vindos de uma fonte. */
	public boolean isTracked() {
		return this != OWN_UNTRACKED && (allows(ASSET) || allows(LIABILITY));
	}
}
