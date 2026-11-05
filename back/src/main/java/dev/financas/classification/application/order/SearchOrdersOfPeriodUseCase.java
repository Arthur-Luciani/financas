package dev.financas.classification.application.order;

import java.time.Clock;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Busca o pedido das saídas de um período que o "desde" do email deixava de fora (ADR-0045): de {@code after} até o dia
 * anterior a {@code before}, ou até hoje se não havia email configurado. As já buscadas são puladas pelo
 * {@link SearchOrderUseCase}, então se uma busca falha e a publicação é reenviada, o período recomeça sem repetir.
 */
@Service
public class SearchOrdersOfPeriodUseCase {

	private final TransactionRepository transactions;

	private final SearchOrderUseCase search;

	private final Clock clock;

	public SearchOrdersOfPeriodUseCase(TransactionRepository transactions, SearchOrderUseCase search, Clock clock) {
		this.transactions = transactions;
		this.search = search;
		this.clock = clock;
	}

	/** Busca os gastos confirmados do período e devolve quantos viu. */
	public int execute(LocalDate after, @Nullable LocalDate before) {
		LocalDate to = before == null ? LocalDate.now(clock) : before.minusDays(1);
		if (to.isBefore(after)) {
			return 0;
		}
		int seen = 0;
		for (Transaction transaction : transactions.findByPeriod(after, to, null)) {
			if (transaction.id() != null && transaction.isConfirmedExpense()) {
				search.execute(transaction.id(), false);
				seen++;
			}
		}
		return seen;
	}
}
