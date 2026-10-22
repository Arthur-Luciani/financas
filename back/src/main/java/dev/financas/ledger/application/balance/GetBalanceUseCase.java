package dev.financas.ledger.application.balance;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceMode;

/** Caso de uso: o saldo de uma conta no fim de um dia, calculado pelos lançamentos. */
@Component
public class GetBalanceUseCase {

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	public GetBalanceUseCase(AccountRepository accounts, TransactionRepository transactions) {
		this.accounts = accounts;
		this.transactions = transactions;
	}

	public AccountBalance balance(long accountId, LocalDate date, BalanceMode mode) {
		Account account = accounts.findExisting(accountId);
		BigDecimal balance = transactions.balance(accountId, date, mode);
		return new AccountBalance(account.id(), date, mode, balance, account.klass().toNormal(balance));
	}

	/**
	 * O saldo de uma conta numa data.
	 *
	 * @param balance       no sinal do livro (a dívida do cartão é negativa)
	 * @param normalBalance no sinal da classe, como as telas mostram (a dívida do cartão, positiva)
	 */
	public record AccountBalance(long accountId, LocalDate date, BalanceMode mode, BigDecimal balance,
			BigDecimal normalBalance) {
	}
}
