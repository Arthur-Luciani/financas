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
		if (found.isEmpty()) {
			return Result.SKIPPED;
		}
		return execute(found.get(), again, config.get());
	}

	/**
	 * Como {@link #execute(long, boolean)}, com a transação já lida por quem chama (a busca de novo, #565: sem reler a
	 * transação).
	 */
	public Result execute(Transaction transaction, boolean again) {
		Optional<OrderSettings.Search> config = settings.current();
		return config.isEmpty() ? Result.SKIPPED : execute(transaction, again, config.get());
	}

	/**
	 * Busca o pedido de cada transação ainda não buscada, uma a uma, com as já buscadas achadas numa consulta só (a
	 * busca de um período, #565: sem reler cada transação nem perguntar uma a uma se já foi buscada).
	 *
	 * @throws OrderSourceUnavailable se a caixa ou o modelo está fora (as buscadas antes ficam guardadas)
	 */
	public void executeAll(List<Transaction> all) {
		Optional<OrderSettings.Search> config = settings.current();
		if (config.isEmpty()) {
			return;
		}
		List<Transaction> reached = all.stream().filter(transaction -> reaches(transaction, config.get())).toList();
		if (reached.isEmpty()) {
			return;
		}
		java.util.Set<Long> searched = results.searchedAmong(reached.stream().map(Transaction::id).toList());
		for (Transaction transaction : reached) {
			if (!searched.contains(transaction.id())) {
				search(transaction, false, config.get());
			}
		}
	}

	/** O gasto confirmado com id, a partir do "desde": o que a busca alcança. */
	private static boolean reaches(Transaction transaction, OrderSettings.Search config) {
		return transaction.id() != null && transaction.isConfirmedExpense()
				&& !transaction.date().isBefore(config.since());
	}

	private Result execute(Transaction transaction, boolean again, OrderSettings.Search config) {
		if (!reaches(transaction, config)) {
			return Result.SKIPPED;
		}
		// a pergunta "já foi buscada?" não lê o resultado: quem o lê é a gravação, na transação dela (#565)
		if (!again && !results.searchedAmong(List.of(transaction.id())).isEmpty()) {
			return Result.SKIPPED;
		}
		return search(transaction, again, config);
	}

	private Result search(Transaction transaction, boolean again, OrderSettings.Search config) {
		long transactionId = transaction.id();
		java.math.BigDecimal value = transaction.expenseAmount();
		LocalDate date = transaction.date();
		Mailbox.Result inbox = mailbox.search(value, date.minusDays(DAYS_BEFORE), date.plusDays(DAYS_AFTER));
		if (inbox instanceof Mailbox.Result.Failed failed) {
			throw new OrderSourceUnavailable(failed.reason());
		}
		Reading reading = read(((Mailbox.Result.Messages) inbox).messages(), value, config.ignore());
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
		if (!again && existing != null) {
			// outra busca (a de novo, ou outra publicação) gravou enquanto esta rodava: a primeira busca não a troca
			return existing.outcome();
		}
		List<Claim> all = new ArrayList<>();
		all.add(new Claim(transactionId, date, fresh));
		if (fresh instanceof SearchOutcome.Found found) {
			List<OrderSearchRepository.Stored> others = results.findFoundByMessageId(found.read().messageId())
				.stream()
				.filter(stored -> stored.transactionId() != transactionId)
				.toList();
			// as datas das outras numa leitura só (#565)
			java.util.Map<Long, Transaction> byId = new java.util.HashMap<>();
			if (!others.isEmpty()) {
				transactions.findByIds(others.stream().map(OrderSearchRepository.Stored::transactionId).toList())
					.forEach(other -> byId.put(other.id(), other));
			}
			for (OrderSearchRepository.Stored stored : others) {
				Transaction other = byId.get(stored.transactionId());
				if (other != null) {
					all.add(new Claim(stored.transactionId(), other.date(), new SearchOutcome.Found(stored.read())));
				}
			}
		}
		List<SearchOutcome> resolved = OrderMatching.resolve(all);
		// o resultado guardado de cada uma que muda: o desta já foi lido; o das outras, numa leitura só (#565)
		java.util.Map<Long, OrderSearch> current = new java.util.HashMap<>();
		if (existing != null) {
			current.put(transactionId, existing);
		}
		List<Long> othersChanging = new ArrayList<>();
		for (int i = 1; i < all.size(); i++) {
			if (!resolved.get(i).equals(all.get(i).outcome())) {
				othersChanging.add(all.get(i).transactionId());
			}
		}
		if (!othersChanging.isEmpty()) {
			current.putAll(results.findByTransactionIds(othersChanging));
		}
		for (int i = 0; i < all.size(); i++) {
			SearchOutcome outcome = resolved.get(i);
			if (i == 0 || !outcome.equals(all.get(i).outcome())) {
				long id = all.get(i).transactionId();
				OrderSearch stored = current.get(id);
				OrderSearch next = stored == null ? OrderSearch.of(id, outcome) : stored.record(outcome);
				results.save(next, clock.instant());
			}
		}
		return resolved.getFirst();
	}
}
