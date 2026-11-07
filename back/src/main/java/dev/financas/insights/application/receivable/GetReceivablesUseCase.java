package dev.financas.insights.application.receivable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Entry;

/**
 * Caso de uso: o bloco "A receber" do Início (ADR-0048, item 6): cada devedor com saldo em aberto na conta dele, o
 * maior primeiro, e o total. Saldo positivo: o devedor deve; negativo: o usuário deve a ele.
 */
@Component
public class GetReceivablesUseCase {

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final Clock clock;

	public GetReceivablesUseCase(AccountRepository accounts, TransactionRepository transactions, Clock clock) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.clock = clock;
	}

	/** Um devedor e o que falta pagar. */
	public record Receivable(long accountId, String name, BigDecimal balance,
			@org.jspecify.annotations.Nullable LocalDate lastMovement) {
	}

	/** Os devedores com saldo e a soma dos saldos. */
	public record Receivables(BigDecimal total, List<Receivable> debtors) {
	}

	public Receivables receivables() {
		LocalDate today = LocalDate.now(clock);
		List<Receivable> debtors = accounts.findAll()
			.stream()
			.filter(account -> account.type() == AccountType.RECEIVABLE && !account.isTopLevel() && !account.archived())
			.map(account -> of(account, today))
			.filter(receivable -> receivable.balance().signum() != 0)
			.sorted(Comparator.comparing(Receivable::balance).reversed())
			.toList();
		BigDecimal total = debtors.stream().map(Receivable::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
		return new Receivables(total.setScale(2), debtors);
	}

	private Receivable of(Account account, LocalDate today) {
		BigDecimal balance = transactions.balance(account.id(), today, BalanceMode.WITH_PENDING);
		LocalDate last = transactions.findByAccount(account.id())
			.stream()
			.flatMap(tx -> tx.entries().stream())
			.filter(entry -> entry.account().id() == account.id())
			.map(Entry::postedOn)
			.filter(date -> !date.isAfter(today))
			.max(Comparator.naturalOrder())
			.orElse(null);
		return new Receivable(account.id(), account.name(), balance, last);
	}
}
