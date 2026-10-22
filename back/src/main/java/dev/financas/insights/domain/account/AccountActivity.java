package dev.financas.insights.domain.account;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.Balance;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.balance.Coverage;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.NaturePart;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A tela Conta de uma conta acompanhada (porte do {@code GetAccountUseCase} do v0, ADR-0011): o saldo
 * é sempre calculado pelos lançamentos (ADR-0014, item 8), cada um na sua data na conta (item 11).
 * Todos os valores estão no sinal da classe da conta, como as telas mostram.
 *
 * A curva e o livro usam os lançamentos efetivados; o saldo com pendentes vem à parte. O saldo de
 * abertura não é entrada: é o saldo da véspera do primeiro lançamento.
 *
 * @param balance            o saldo efetivado hoje
 * @param balanceWithPending o saldo hoje contando os pendentes
 * @param lastAnchor         a âncora mais recente, conferida; nula se não há
 * @param coverage           os intervalos com lançamentos conferidos
 * @param days               o saldo no fim de cada dia com movimento, na véspera do primeiro e no fim
 *                           de cada mês, em ordem
 * @param months             do primeiro ao último mês com lançamento
 * @param highlights         entradas (menos rendimentos e estornos) e extraordinários, por data
 */
public record AccountActivity(long accountId, BigDecimal balance, BigDecimal balanceWithPending,
		BalanceCheck lastAnchor, List<DateRange> coverage, List<Day> days, List<MonthBook> months,
		List<Highlight> highlights) {

	public AccountActivity {
		coverage = List.copyOf(coverage);
		days = List.copyOf(days);
		months = List.copyOf(months);
		highlights = List.copyOf(highlights);
	}

	/**
	 * Monta a atividade de uma conta.
	 *
	 * @param transactions as transações com lançamento na conta
	 * @param checks       as âncoras da conta, conferidas
	 * @param names        o nome mostrado de cada transação
	 */
	public static AccountActivity of(Account account, Collection<Transaction> transactions, List<BalanceCheck> checks,
			LocalDate today, Map<Long, String> names) {
		long id = account.id();
		AccountClass klass = account.klass();
		BigDecimal balance = klass.toNormal(Balance.of(id, transactions, today, BalanceMode.POSTED));
		BigDecimal withPending = klass.toNormal(Balance.of(id, transactions, today, BalanceMode.WITH_PENDING));
		BalanceCheck lastAnchor = checks.stream()
			.max(Comparator.comparing(check -> check.assertion().date()))
			.orElse(null);
		List<DateRange> coverage = Coverage.of(checks, Coverage.startOfData(id, transactions));

		BigDecimal start = Money.ZERO;
		LocalDate first = null;
		NavigableMap<LocalDate, BigDecimal> movement = new TreeMap<>();
		Map<YearMonth, BigDecimal> incomes = new HashMap<>();
		Map<YearMonth, BigDecimal> outflows = new HashMap<>();
		for (Transaction tx : transactions) {
			boolean opening = isOpening(tx);
			// o que a transação move na conta em cada mês: o estorno dentro do mês se anula
			Map<YearMonth, BigDecimal> moved = new HashMap<>();
			for (Entry entry : tx.entries()) {
				if (entry.account().id() != id || entry.status() != EntryStatus.POSTED) {
					continue;
				}
				BigDecimal amount = klass.toNormal(entry.amount());
				first = first == null || entry.postedOn().isBefore(first) ? entry.postedOn() : first;
				if (opening) {
					start = start.add(amount);
				}
				else {
					movement.merge(entry.postedOn(), amount, BigDecimal::add);
					moved.merge(YearMonth.from(entry.postedOn()), amount, BigDecimal::add);
				}
			}
			moved.forEach((month, amount) -> {
				if (amount.signum() > 0) {
					incomes.merge(month, amount, BigDecimal::add);
				}
				else if (amount.signum() < 0) {
					outflows.merge(month, amount.negate(), BigDecimal::add);
				}
			});
		}
		if (first == null) {
			return new AccountActivity(id, balance, withPending, lastAnchor, coverage, List.of(), List.of(), List.of());
		}
		Curve curve = new Curve(start, movement);
		LocalDate last = movement.isEmpty() ? first : movement.lastKey();

		List<Day> days = new ArrayList<>();
		days.add(new Day(first.minusDays(1), start));
		TreeMap<LocalDate, BigDecimal> points = new TreeMap<>();
		movement.keySet().forEach(day -> points.put(day, curve.at(day)));
		MonthCoverage months = MonthCoverage.of(List.of(coverage), today);
		List<MonthBook> book = new ArrayList<>();
		for (YearMonth month = YearMonth.from(first); !month.isAfter(YearMonth.from(last)); month = month.plusMonths(1)) {
			LocalDate end = month.atEndOfMonth();
			if (!end.isAfter(today)) {
				points.put(end, curve.at(end));
			}
			book.add(new MonthBook(month, curve.at(month.atDay(1).minusDays(1)), incomes.getOrDefault(month, Money.ZERO),
					outflows.getOrDefault(month, Money.ZERO), curve.at(end), months.of(month)));
		}
		points.forEach((day, value) -> days.add(new Day(day, value)));
		return new AccountActivity(id, balance, withPending, lastAnchor, coverage, days, book,
				highlights(account, transactions, names));
	}

	/** A transação de abertura (contra "Saldo inicial"). */
	private static boolean isOpening(Transaction tx) {
		return tx.counters().stream().anyMatch(entry -> entry.account().isSystem(SystemAccount.OPENING_BALANCE));
	}

	private static List<Highlight> highlights(Account account, Collection<Transaction> transactions,
			Map<Long, String> names) {
		List<Highlight> highlights = new ArrayList<>();
		for (Transaction tx : transactions) {
			List<Entry> here = tx.entries()
				.stream()
				.filter(entry -> entry.account().id() == account.id() && entry.status() != EntryStatus.REMOVED)
				.toList();
			if (here.isEmpty() || isOpening(tx)) {
				continue;
			}
			BigDecimal ledger = here.stream().map(Entry::amount).reduce(Money.ZERO, BigDecimal::add);
			BigDecimal amount = account.klass().toNormal(ledger);
			// entra na conta (no sinal do livro): no cartão, a compra aumenta a dívida e não é entrada
			boolean income = ledger.signum() > 0 && !isYield(tx) && !isReversal(tx);
			if (tx.extraordinary() || income) {
				LocalDate date = here.stream().map(Entry::postedOn).min(LocalDate::compareTo).orElseThrow();
				highlights.add(new Highlight(tx.id(), date, MonthSummary.nameOf(tx, names), amount, tx.extraordinary()));
			}
		}
		highlights.sort(Comparator.comparing(Highlight::date));
		return highlights;
	}

	private static boolean isYield(Transaction tx) {
		return tx.counters().stream().anyMatch(entry -> entry.account().isSystem(SystemAccount.YIELD));
	}

	private static boolean isReversal(Transaction tx) {
		return tx.natures().stream().map(NaturePart::nature).allMatch(nature -> nature == Nature.REVERSAL);
	}

	/** O saldo efetivado no fim de um dia: o de abertura mais o movimento até ele. */
	private static final class Curve {

		private final NavigableMap<LocalDate, BigDecimal> cumulative = new TreeMap<>();

		private final BigDecimal start;

		Curve(BigDecimal start, NavigableMap<LocalDate, BigDecimal> movement) {
			this.start = start;
			BigDecimal running = start;
			for (Map.Entry<LocalDate, BigDecimal> day : movement.entrySet()) {
				running = running.add(day.getValue());
				cumulative.put(day.getKey(), running);
			}
		}

		BigDecimal at(LocalDate day) {
			Map.Entry<LocalDate, BigDecimal> floor = cumulative.floorEntry(day);
			return floor == null ? start : floor.getValue();
		}
	}
}
