package dev.financas.classification.application.order;

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import dev.financas.classification.domain.order.OrderSearch;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O resultado da busca do pedido de uma transação e o "buscar de novo" (ADR-0045, item 7): comando, não evento. A
 * chamada é síncrona; a pessoa vê o resultado ou o motivo da falha na hora. Só vale para "nada" e "ambíguo": o
 * "achou" já deu o nome, e refazer poderia trocar um nome bom. O "achou" novo dispara {@code OrderFound}, e o nome
 * entra pelo evento.
 */
@Service
public class OrderResultUseCase {

	private final OrderSearchRepository results;

	private final TransactionRepository transactions;

	private final SearchOrderUseCase search;

	private final OrderSettings settings;

	public OrderResultUseCase(OrderSearchRepository results, TransactionRepository transactions,
			SearchOrderUseCase search, OrderSettings settings) {
		this.results = results;
		this.transactions = transactions;
		this.search = search;
		this.settings = settings;
	}

	/** O resultado guardado, se a transação já foi buscada. */
	public Optional<Result> find(long transactionId) {
		return results.findByTransactionId(transactionId).map(this::result);
	}

	/**
	 * Busca de novo.
	 *
	 * @throws NoSuchElementException   se a transação não existe
	 * @throws NotAnExpenseException    se a transação não é gasto confirmado
	 * @throws IllegalStateException    se já achou o pedido, se o email não está configurado ou se o gasto é anterior ao "desde"
	 * @throws OrderSourceUnavailable   se o Gmail ou o modelo está fora (nada muda)
	 */
	public Result searchAgain(long transactionId) {
		Transaction transaction = transactions.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação não encontrada"));
		if (!transaction.isConfirmedExpense()) {
			throw new NotAnExpenseException("Só o gasto tem pedido no email");
		}
		if (results.findByTransactionId(transactionId).map(OrderSearch::outcome).orElse(null) instanceof SearchOutcome.Found) {
			throw new IllegalStateException("O pedido desta transação já foi achado");
		}
		if (settings.current().isEmpty()) {
			throw new IllegalStateException("O email não está configurado (tela Sistema)");
		}
		if (search.execute(transactionId, true) == SearchOrderUseCase.Result.SKIPPED) {
			throw new IllegalStateException("O gasto é anterior ao \"desde\" do email: não é buscado");
		}
		return find(transactionId).orElseThrow();
	}

	private Result result(OrderSearch stored) {
		Instant at = results.searchedAt(stored.transactionId()).orElse(null);
		return switch (stored.outcome()) {
			case SearchOutcome.Found found -> new Result(Status.FOUND, found.read().order().name().orElse(null), at,
					settings.current().isPresent());
			case SearchOutcome.Nothing ignored -> new Result(Status.NOTHING, null, at, settings.current().isPresent());
			case SearchOutcome.Ambiguous ignored -> new Result(Status.AMBIGUOUS, null, at, settings.current().isPresent());
		};
	}

	/** O que a busca achou. */
	public enum Status {
		FOUND, NOTHING, AMBIGUOUS
	}

	/**
	 * O resultado guardado, para a API.
	 *
	 * @param name       o nome que o pedido dá à transação, só no "achou"
	 * @param searchedAt quando foi buscada
	 * @param configured o email está configurado (sem isso o "buscar de novo" não faz nada)
	 */
	public record Result(Status status, @Nullable String name, @Nullable Instant searchedAt, boolean configured) {
	}
}
