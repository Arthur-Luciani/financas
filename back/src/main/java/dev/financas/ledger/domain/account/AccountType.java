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

	CHECKING("conta corrente", ASSET), SAVINGS("poupança", ASSET), PAYMENT("conta de pagamento", ASSET),
	INVESTMENT("investimento", ASSET), CASH("dinheiro", ASSET),
	/** Conta sua que o Cofre não acompanha (sem lançamentos de fato): destino das transferências. */
	OWN_UNTRACKED("conta própria não acompanhada", ASSET),
	/**
	 * Valor a receber de terceiros (o racha de uma conta, ADR-0048): ativo, sem fonte e não acompanhado, uma conta
	 * por devedor.
	 */
	RECEIVABLE("valor a receber", ASSET),
	CREDIT_CARD("cartão de crédito", LIABILITY), LOAN("empréstimo", LIABILITY),
	/** Categoria: conta de despesa (gasto) ou de receita. */
	CATEGORY("categoria", EXPENSE, INCOME),
	/** Contas internas do sistema ("A classificar", "Saldo inicial"). */
	SYSTEM("sistema", EQUITY);

	private final String label;

	// Só lido aqui dentro: o conjunto nunca sai do enum, então não há como mudá-lo.
	@SuppressWarnings("ImmutableEnumChecker")
	private final Set<AccountClass> classes;

	AccountType(String label, AccountClass first, AccountClass... others) {
		this.label = label;
		this.classes = EnumSet.of(first, others);
	}

	/** O nome do tipo nas mensagens. */
	public String label() {
		return label;
	}

	public boolean allows(AccountClass klass) {
		return classes.contains(klass);
	}

	/** A classe do tipo, quando ele só admite uma. */
	public AccountClass singleClass() {
		if (classes.size() != 1) {
			throw new IllegalArgumentException("O tipo " + label + " admite mais de uma classe");
		}
		return classes.iterator().next();
	}

	/** Conta sua acompanhada: recebe lançamentos de fato vindos de uma fonte. */
	public boolean isTracked() {
		return this != OWN_UNTRACKED && this != RECEIVABLE && (allows(ASSET) || allows(LIABILITY));
	}
}
