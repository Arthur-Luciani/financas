package dev.financas.insights.application.receivable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.balance.BalanceMode;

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
		List<Account> open = accounts.findChildrenOfType(AccountType.RECEIVABLE)
			.stream()
			.filter(account -> !account.archived())
			.toList();
		// os saldos e os últimos dias de todos os devedores numa leitura cada (#565, etapa 8)
		Map<Long, List<LocalDate>> onToday = new LinkedHashMap<>();
		open.forEach(account -> onToday.put(account.id(), List.of(today)));
		Map<Long, Map<LocalDate, BigDecimal>> balances = onToday.isEmpty() ? Map.of()
				: transactions.balancesOf(onToday, BalanceMode.WITH_PENDING);
		// o último dia com lançamento em cada conta, agregado no banco (#558, etapa 3)
		Map<Long, LocalDate> last = onToday.isEmpty() ? Map.of() : transactions.lastPostedOnOf(onToday.keySet(), today);
		List<Receivable> debtors = open.stream()
			.map(account -> new Receivable(account.id(), account.name(),
					balances.getOrDefault(account.id(), Map.of()).getOrDefault(today, BigDecimal.ZERO.setScale(2)),
					last.get(account.id())))
			.filter(receivable -> receivable.balance().signum() != 0)
			.sorted(Comparator.comparing(Receivable::balance).reversed())
			.toList();
		BigDecimal total = debtors.stream().map(Receivable::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
		return new Receivables(total.setScale(2), debtors);
	}
}
