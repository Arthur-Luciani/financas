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
 * chamada é síncrona; a pessoa vê o resultado ou o motivo da falha na hora. Vale para "nada", "ambíguo" e o gasto ainda
 * sem resultado (não buscado, ou esperando a fonte voltar; #550): o "achou" já deu o nome, e refazer poderia trocar um
 * nome bom. O "achou" novo dispara {@code OrderFound}, e o nome entra pelo evento.
 */
@Service
public class OrderResultUseCase {

	private final OrderSearchRepository results;

	private final TransactionRepository transactions;

	private final SearchOrderUseCase search;

	private final OrderSettings settings;

	private final OrderSearchWaits waits;

	public OrderResultUseCase(OrderSearchRepository results, TransactionRepository transactions,
			SearchOrderUseCase search, OrderSettings settings, OrderSearchWaits waits) {
		this.results = results;
		this.transactions = transactions;
		this.search = search;
		this.settings = settings;
		this.waits = waits;
	}

	/**
	 * O resultado guardado; sem ele, o gasto confirmado que a busca alcança (sem email configurado, ou a partir do
	 * "desde") diz que ainda não foi buscado ou que espera a fonte. Vazio para o resto: a transação que não existe, a que
	 * não é gasto e o gasto anterior ao "desde".
	 */
	public Optional<Result> find(long transactionId) {
		Optional<OrderSearch> stored = results.findByTransactionId(transactionId);
		if (stored.isPresent()) {
			return stored.map(this::result);
		}
		Optional<OrderSettings.Search> config = settings.current();
		return transactions.findById(transactionId)
			.filter(Transaction::isConfirmedExpense)
			.filter(transaction -> config.map(c -> !transaction.date().isBefore(c.since())).orElse(true))
			.map(transaction -> unsearched(transactionId, config.isPresent()));
	}

	private Result unsearched(long transactionId, boolean configured) {
		String reason = configured ? waits.waitingSource(transactionId).orElse(null) : null;
		return new Result(reason == null ? Status.NOT_SEARCHED : Status.WAITING, null, null, configured, reason);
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
		// o Gmail e o Ollama responderam: as buscas que esperavam por eles (esta inclusive) não esperam a hora marcada
		waits.sourceIsBack();
		return find(transactionId).orElseThrow();
	}

	private Result result(OrderSearch stored) {
		Instant at = results.searchedAt(stored.transactionId()).orElse(null);
		return switch (stored.outcome()) {
			case SearchOutcome.Found found -> new Result(Status.FOUND, found.read().order().name().orElse(null), at,
					settings.current().isPresent(), null);
			case SearchOutcome.Nothing ignored -> new Result(Status.NOTHING, null, at, settings.current().isPresent(), null);
			case SearchOutcome.Ambiguous ignored -> new Result(Status.AMBIGUOUS, null, at, settings.current().isPresent(),
					null);
		};
	}

	/** O que a busca achou; ou, sem resultado guardado, se ela ainda não rodou ou espera a fonte. */
	public enum Status {
		FOUND, NOTHING, AMBIGUOUS,
		/** Gasto que a busca alcança, ainda sem resultado. */
		NOT_SEARCHED,
		/** Gasto sem resultado cuja busca falhou com o Gmail ou o Ollama fora e espera o reenvio. */
		WAITING
	}

	/**
	 * O resultado guardado, para a API.
	 *
	 * @param name       o nome que o pedido dá à transação, só no "achou"
	 * @param searchedAt quando foi buscada; nulo sem resultado guardado
	 * @param configured o email está configurado (sem isso o "buscar de novo" não faz nada)
	 * @param reason     por que a busca espera (o Gmail ou o Ollama fora), só no {@link Status#WAITING}
	 */
	public record Result(Status status, @Nullable String name, @Nullable Instant searchedAt, boolean configured,
			@Nullable String reason) {
	}
}
