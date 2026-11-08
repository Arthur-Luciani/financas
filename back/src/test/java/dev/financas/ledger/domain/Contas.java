package dev.financas.ledger.domain;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.SystemAccount;

/**
 * Contas prontas para os testes do Livro, já com id (como se viessem do banco). Cada chamada
 * devolve uma conta nova, com id próprio.
 */
public final class Contas {

	private static final AtomicLong IDS = new AtomicLong(1_000);

	public static final LocalDate ABERTURA = LocalDate.of(2020, 1, 1);

	private Contas() {
	}

	public static Account umaCorrente() {
		return persistida(Account.tracked("Santander", AccountType.CHECKING, new BankDetails("Santander", "0001 / 12345-6"),
				ABERTURA, 0));
	}

	/** A corrente acompanhada desde `desde` (nulo: sem data de início dos lançamentos). */
	public static Account umaCorrenteDesde(LocalDate desde) {
		return persistida(Account.tracked("Santander", AccountType.CHECKING, new BankDetails("Santander", "0001 / 12345-6"),
				desde, 0));
	}

	public static Account umaPoupanca() {
		return persistida(Account.tracked("Poupança", AccountType.SAVINGS, new BankDetails("Santander", "0001 / 60012-3"),
				ABERTURA, 1));
	}

	public static Account umCartao() {
		return persistida(Account.tracked("Cartão", AccountType.CREDIT_CARD, null, ABERTURA, 2));
	}

	/** Categoria de gasto (conta de despesa). */
	public static Account umaCategoria(String nome) {
		return persistida(Account.category(nome, AccountClass.EXPENSE, 0));
	}

	/** Categoria de receita (conta de receita). */
	public static Account umaCategoriaDeReceita(String nome) {
		return persistida(Account.category(nome, AccountClass.INCOME, 0));
	}

	public static Account umaSubcategoria(Account mae, String nome) {
		return persistida(Account.childOf(mae, nome, 0));
	}

	/** A mãe "A receber" (ADR-0048). */
	public static Account aReceber() {
		return persistida(Account.receivable("A receber", 3));
	}

	/** Uma filha de "A receber": o devedor. */
	public static Account umDevedor(String nome) {
		return persistida(Account.childOf(aReceber(), nome, 0));
	}

	public static Account aClassificar() {
		return persistida(Account.system(SystemAccount.SUSPENSE));
	}

	public static Account saldoInicial() {
		return persistida(Account.system(SystemAccount.OPENING_BALANCE));
	}

	public static Account propriasNaoAcompanhadas() {
		return persistida(Account.system(SystemAccount.OWN_UNTRACKED));
	}

	/** A mesma conta com um id novo, como se tivesse sido gravada. */
	public static Account persistida(Account conta) {
		return new Account(IDS.incrementAndGet(), conta.name(), conta.klass(), conta.type(), conta.parentId(),
				conta.position(), conta.archived(), conta.system(), conta.openedOn(), conta.closedOn(), conta.details());
	}
}
