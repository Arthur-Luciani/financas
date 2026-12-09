package dev.financas.insights.domain.month;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * "Para onde foi" o dinheiro no mês (porte do resumo do Mês do v0, pela classe das contas, ADR-0014,
 * item 5). Cada lançamento de contrapartida decide onde entra:
 * <ul>
 * <li>numa conta de despesa: no gasto da categoria de topo (a entrada, um reembolso, abate);</li>
 * <li>numa conta de receita: nas entradas;</li>
 * <li>em "A classificar": a saída vai para "Sem categoria"; a entrada fica de fora até ser
 * revisada;</li>
 * <li>nas demais (transferência, pagamento de dívida, ajuste) e entre os fatos (estorno): fora.</li>
 * </ul>
 * O mês é o da data da operação; lançamento removido não conta. Categorias arquivadas continuam
 * aparecendo: o passado não muda por arquivar.
 *
 * @param spent            o gasto (positivo), nas duas visões
 * @param income           as entradas (positivo)
 * @param left             "Sobrou": entradas − gasto (com os extraordinários)
 * @param pendingCount     transações do mês ainda em "A classificar"
 * @param provisionalCount transações do mês com lançamento ainda pendente no banco
 * @param spending         por categoria de topo, do maior para o menor; "Sem categoria" por último
 * @param incomes          por categoria de receita de topo, do maior para o menor
 */
public record MonthSummary(YearMonth period, Totals spent, BigDecimal income, BigDecimal left, int pendingCount,
		int provisionalCount, List<CategoryGroup> spending, List<CategoryGroup> incomes) {

	private static final Comparator<Totals> BY_TOTAL_DESC = Comparator.comparing(Totals::total).reversed();

	public MonthSummary {
		spending = List.copyOf(spending);
		incomes = List.copyOf(incomes);
	}

	/**
	 * Resume um mês.
	 *
	 * @param transactions as do mês (as de outros meses são ignoradas)
	 * @param accounts     o plano de contas, inclusive as arquivadas
	 * @param names        o nome mostrado de cada transação (a resolução gravada); sem ele, o nome
	 *                     dado ou o informado pela fonte
	 */
	public static MonthSummary of(YearMonth period, Collection<Transaction> transactions, Collection<Account> accounts,
			Map<Long, String> names) {
		Map<Long, Account> byId = accounts.stream().collect(Collectors.toMap(Account::id, Function.identity()));
		Groups spending = new Groups();
		Groups incomes = new Groups();
		int pending = 0;
		int provisional = 0;
		for (Transaction tx : transactions) {
			if (!YearMonth.from(tx.date()).equals(period)) {
				continue;
			}
			List<Entry> counters = tx.counters().stream().filter(entry -> entry.status() != EntryStatus.REMOVED).toList();
			boolean isProvisional = tx.facts().stream().anyMatch(fact -> fact.status() == EntryStatus.PENDING);
			if (isProvisional) {
				provisional++;
			}
			if (counters.stream().anyMatch(entry -> entry.account().isSystem(SystemAccount.SUSPENSE))) {
				pending++;
			}
			for (Entry counter : counters) {
				BigDecimal amount = counter.amount();
				if (counter.account().isSystem(SystemAccount.SUSPENSE)) {
					if (amount.signum() > 0) {
						spending.add(null, null, line(tx, amount, names, isProvisional));
					}
				}
				else if (counter.account().klass() == AccountClass.EXPENSE) {
					Account account = byId.get(counter.account().id());
					spending.add(topOf(account), partOf(account), line(tx, amount, names, isProvisional));
				}
				else if (counter.account().klass() == AccountClass.INCOME) {
					Account account = byId.get(counter.account().id());
					incomes.add(topOf(account), partOf(account), line(tx, amount.negate(), names, isProvisional));
				}
			}
		}
		List<CategoryGroup> spendingGroups = spending.build();
		List<CategoryGroup> incomeGroups = incomes.build();
		Totals spent = sum(spendingGroups);
		BigDecimal income = sum(incomeGroups).total();
		return new MonthSummary(period, spent, income, income.subtract(spent.total()), pending, provisional,
				spendingGroups, incomeGroups);
	}

	/** As contas de contrapartida que {@link #of} consulta: as do plano de contas que o mês usa. */
	public static Set<Long> accountIds(Collection<Transaction> transactions) {
		Set<Long> ids = new TreeSet<>();
		for (Transaction tx : transactions) {
			for (Entry counter : tx.counters()) {
				ids.add(counter.account().id());
			}
		}
		return ids;
	}

	private static Long topOf(Account account) {
		return account.parentId() != null ? account.parentId() : account.id();
	}

	private static Long partOf(Account account) {
		return account.parentId() != null ? account.id() : null;
	}

	private static MonthLine line(Transaction tx, BigDecimal amount, Map<Long, String> names, boolean provisional) {
		return new MonthLine(tx.id(), tx.date(), nameOf(tx, names), Money.of(amount), tx.extraordinary(), provisional,
				tx.note(), tx.facts().isEmpty() ? null : tx.facts().getFirst().channel());
	}

	/** O nome resolvido; sem ele, o nome dado, a contraparte informada ou a descrição. */
	public static String nameOf(Transaction tx, Map<Long, String> names) {
		String name = tx.id() == null ? null : names.get(tx.id());
		if (name != null) {
			return name;
		}
		if (tx.title() != null) {
			return tx.title();
		}
		Entry fact = tx.facts().getFirst();
		if (fact.counterparty() != null && fact.counterparty().name() != null) {
			return fact.counterparty().name();
		}
		return fact.description();
	}

	private static Totals sum(List<CategoryGroup> groups) {
		return groups.stream().map(CategoryGroup::totals).reduce(Totals.ZERO, Totals::plus);
	}

	/** Acumula as linhas por categoria de topo e parte. */
	private static final class Groups {

		/** Categoria de topo (nula = "Sem categoria") → parte (nula = "geral") → linhas. */
		private final Map<Long, Map<Long, List<MonthLine>>> lines = new LinkedHashMap<>();

		void add(Long top, Long part, MonthLine line) {
			lines.computeIfAbsent(top, key -> new LinkedHashMap<>())
				.computeIfAbsent(part, key -> new ArrayList<>())
				.add(line);
		}

		List<CategoryGroup> build() {
			List<CategoryGroup> groups = new ArrayList<>();
			lines.forEach((top, byPart) -> {
				List<Part> parts = new ArrayList<>();
				byPart.forEach((part, partLines) -> parts.add(new Part(part, totalOf(partLines),
						partLines.stream().sorted(Comparator.comparing(MonthLine::date)).toList())));
				parts.sort(Comparator.comparing(Part::totals, BY_TOTAL_DESC));
				groups.add(new CategoryGroup(top,
						parts.stream().map(Part::totals).reduce(Totals.ZERO, Totals::plus), parts));
			});
			groups.sort(Comparator.comparing((CategoryGroup group) -> group.accountId() == null)
				.thenComparing(CategoryGroup::totals, BY_TOTAL_DESC));
			return groups;
		}

		private static Totals totalOf(List<MonthLine> lines) {
			Totals totals = Totals.ZERO;
			for (MonthLine line : lines) {
				totals = totals.plus(line.amount(), line.extraordinary());
			}
			return totals;
		}
	}
}
