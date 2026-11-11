package dev.financas.classification.application.order;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import dev.financas.classification.domain.order.AmountInText;
import dev.financas.classification.domain.order.Claim;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.OrderMatching;
import dev.financas.classification.domain.order.OrderSearch;
import dev.financas.classification.domain.order.ReadOrder;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A busca do pedido de uma transação (ADR-0042 e ADR-0045): relê a transação, procura na caixa o email com o valor,
 * confere que o texto cita o valor, pede ao modelo local que diga se é pedido e casa. Guarda "achou", "nada" e
 * "ambíguo". Se a caixa ou o modelo falha, lança {@link OrderSourceUnavailable}: nada é guardado e a publicação
 * espera a fonte voltar. A busca de rede não segura a transação de escrita; só a gravação do resultado (e o
 * desempate com os "achou" do mesmo email) entra numa. Não passa por alteração: a busca é fato externo e não muda nenhuma
 * decisão (o nome vem pelo {@code OrderFound}).
 */
@Service
public class SearchOrderUseCase {

	private static final Logger log = LoggerFactory.getLogger(SearchOrderUseCase.class);

	/** Dias antes e depois da data do gasto em que o email pode ter sido enviado (ADR-0042, item 3). */
	static final int DAYS_BEFORE = 5;

	static final int DAYS_AFTER = 1;

	private final TransactionRepository transactions;

	private final OrderSearchRepository results;

	private final Mailbox mailbox;

	private final OrderModel model;

	private final OrderSettings settings;

	private final TransactionOperations tx;

	private final Clock clock;

	public SearchOrderUseCase(TransactionRepository transactions, OrderSearchRepository results, Mailbox mailbox,
			OrderModel model, OrderSettings settings, TransactionOperations tx, Clock clock) {
		this.transactions = transactions;
		this.results = results;
		this.mailbox = mailbox;
		this.model = model;
		this.settings = settings;
		this.tx = tx;
		this.clock = clock;
	}

	/** O que a busca fez. */
	public enum Result {
		/** Nada a fazer: sem email configurado, a transação sumiu ou não é gasto, é anterior ao "desde" ou já foi buscada. */
		SKIPPED, FOUND, NOTHING, AMBIGUOUS
	}

	/**
	 * Busca o pedido da transação.
	 *
	 * @param again busca mesmo que haja resultado guardado (o "buscar de novo")
	 * @throws OrderSourceUnavailable se a caixa ou o modelo está fora
	 */
	public Result execute(long transactionId, boolean again) {
		Optional<OrderSettings.Search> config = settings.current();
		if (config.isEmpty()) {
			return Result.SKIPPED;
		}
		Optional<Transaction> found = transactions.findById(transactionId);
		if (found.isEmpty() || !found.get().isConfirmedExpense() || found.get().date().isBefore(config.get().since())) {
			return Result.SKIPPED;
		}
		if (!again && results.findByTransactionId(transactionId).isPresent()) {
			return Result.SKIPPED;
		}
		Transaction transaction = found.get();
		java.math.BigDecimal value = transaction.expenseAmount();
		LocalDate date = transaction.date();
		Mailbox.Result inbox = mailbox.search(value, date.minusDays(DAYS_BEFORE), date.plusDays(DAYS_AFTER));
		if (inbox instanceof Mailbox.Result.Failed failed) {
			throw new OrderSourceUnavailable(failed.reason());
		}
		Reading reading = read(((Mailbox.Result.Messages) inbox).messages(), value, config.get().ignore());
		if (reading.failure() != null) {
			throw new OrderSourceUnavailable(reading.failure());
		}
		SearchOutcome outcome = OrderMatching.match(reading.reads());
		SearchOutcome resolved = tx.execute(status -> save(transactionId, date, outcome, again));
		log.info("Pedidos do email: transação {} buscada, {}", transactionId, resolved.getClass().getSimpleName());
		return switch (resolved) {
			case SearchOutcome.Found ignored -> Result.FOUND;
			case SearchOutcome.Nothing ignored -> Result.NOTHING;
			case SearchOutcome.Ambiguous ignored -> Result.AMBIGUOUS;
		};
	}

	private record Reading(List<ReadOrder> reads, @org.jspecify.annotations.Nullable String failure) {
	}

	/** Os emails que citam o valor e que o modelo diz serem pedido; ou a falha do modelo. */
	private Reading read(List<MailMessage> messages, java.math.BigDecimal value, List<String> ignore) {
		List<ReadOrder> reads = new ArrayList<>();
		for (MailMessage message : messages) {
			String sender = message.sender().toLowerCase(Locale.ROOT);
			if (message.messageId().isBlank()) {
				continue;
			}
			if (ignore.stream().anyMatch(entry -> sender.contains(entry.toLowerCase(Locale.ROOT)))) {
				continue;
			}
			String text = message.subject() + "\n" + message.text();
			if (!AmountInText.cites(text, value)) {
				continue;
			}
			OrderModel.Result extracted;
			try {
				extracted = model.extract(text);
			}
			catch (RuntimeException e) {
				log.warn("Um email não foi lido: {}", e.getMessage());
				continue;
			}
			if (extracted instanceof OrderModel.Result.Failed failed) {
				return new Reading(List.of(), failed.reason());
			}
			OrderModel.Result.Extracted ok = (OrderModel.Result.Extracted) extracted;
			List<String> items = ok.items().stream().filter(item -> item != null && !item.isBlank()).toList();
			if (ok.order() && !items.isEmpty()) {
				reads.add(new ReadOrder(new Order(message.sentOn(), items), model.name(), message.messageId()));
			}
		}
		return new Reading(reads, null);
	}

	/**
	 * Desempata (entre esta transação e as já guardadas com o mesmo email), grava e devolve o resultado desta. As
	 * outras só são regravadas se o desempate mudou o resultado delas.
	 */
	private SearchOutcome save(long transactionId, LocalDate date, SearchOutcome fresh, boolean again) {
		OrderSearch existing = results.findByTransactionId(transactionId).orElse(null);
		if (again && existing != null && existing.outcome() instanceof SearchOutcome.Found) {
			// o "achou" chegou enquanto esta busca rodava: refazer não troca um nome bom (ADR-0045)
			return existing.outcome();
		}
		List<Claim> all = new ArrayList<>();
		all.add(new Claim(transactionId, date, fresh));
		if (fresh instanceof SearchOutcome.Found found) {
			for (OrderSearchRepository.Stored stored : results.findFoundByMessageId(found.read().messageId())) {
				if (stored.transactionId() == transactionId) {
					continue;
				}
				transactions.findById(stored.transactionId())
					.ifPresent(other -> all.add(new Claim(stored.transactionId(), other.date(),
							new SearchOutcome.Found(stored.read()))));
			}
		}
		List<SearchOutcome> resolved = OrderMatching.resolve(all);
		for (int i = 0; i < all.size(); i++) {
			SearchOutcome outcome = resolved.get(i);
			if (i == 0 || !outcome.equals(all.get(i).outcome())) {
				long id = all.get(i).transactionId();
				OrderSearch current = results.findByTransactionId(id).orElse(null);
				OrderSearch next = current == null ? OrderSearch.of(id, outcome) : current.record(outcome);
				results.save(next, clock.instant());
			}
		}
		return resolved.getFirst();
	}
}
