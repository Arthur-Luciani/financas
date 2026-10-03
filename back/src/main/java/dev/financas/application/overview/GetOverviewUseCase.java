package dev.financas.application.overview;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

import org.springframework.stereotype.Component;

import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.rule.RuleRepository;
import dev.financas.application.statement.StatementRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.statement.Statement;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: a visao geral que a casca do app mostra o tempo todo - quais meses existem,
 * quais faltam importar e quais tem transacoes para revisar (um item por mes).
 *
 * O extrato do banco so sai com o mes fechado, entao "a importar" vai ate o mes anterior
 * ao atual ({@link Clock} injetado para os testes).
 */
@Component
public class GetOverviewUseCase {

	private final StatementRepository statementRepository;
	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final RuleRepository ruleRepository;
	private final Clock clock;

	public GetOverviewUseCase(StatementRepository statementRepository, TransactionRepository transactionRepository,
			PayeeRepository payeeRepository, RuleRepository ruleRepository, Clock clock) {
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.ruleRepository = ruleRepository;
		this.clock = clock;
	}

	public Overview execute() {
		SortedSet<YearMonth> imported = new TreeSet<>();
		for (Statement s : statementRepository.findAll()) {
			imported.add(s.period());
		}
		YearMonth lastClosed = YearMonth.now(clock).minusMonths(1);

		List<Overview.Month> months = new ArrayList<>();
		List<YearMonth> toImport = new ArrayList<>();
		if (imported.isEmpty()) {
			toImport.add(lastClosed);
		}
		else {
			for (YearMonth m = imported.first(); !m.isAfter(imported.last()); m = m.plusMonths(1)) {
				boolean has = imported.contains(m);
				months.add(new Overview.Month(m, has));
				if (!has) {
					toImport.add(m);
				}
			}
			for (YearMonth m = imported.last().plusMonths(1); !m.isAfter(lastClosed); m = m.plusMonths(1)) {
				toImport.add(m);
			}
		}

		Map<YearMonth, List<Transaction>> pendingByMonth = new TreeMap<>();
		for (Transaction t : transactionRepository.findPending()) {
			pendingByMonth.computeIfAbsent(YearMonth.from(t.date()), m -> new ArrayList<>()).add(t);
		}
		List<Overview.PendingMonth> toReview = new ArrayList<>();
		pendingByMonth.forEach((period, txs) -> {
			BigDecimal amount = txs.stream()
				.filter(t -> t.amount().signum() < 0)
				.map(t -> t.amount().negate())
				.reduce(BigDecimal.ZERO, BigDecimal::add);
			toReview.add(new Overview.PendingMonth(period, txs.size(), amount));
		});

		return new Overview(months, imported.isEmpty() ? null : imported.last(), toImport, toReview,
				payeeRepository.findAll().stream().filter(Payee::categorizes).count()
						+ ruleRepository.findAll().stream().filter(r -> r.enabled() && r.categoryId() != null).count());
	}
}
