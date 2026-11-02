package dev.financas.classification.application.order;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import dev.financas.classification.application.order.OrderExpenses.Expense;
import dev.financas.classification.domain.order.Claim;
import dev.financas.classification.domain.order.OrderMatching;
import dev.financas.classification.domain.order.ReadOrder;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Uma rodada da busca de pedidos (ADR-0042): os gastos sem resultado guardado, os mais recentes primeiro, até
 * {@link #MAX_PER_ROUND}; para cada um, procura na caixa o email com o valor, lê os pedidos e casa. Guarda "achou",
 * "nada" e "ambíguo". Se a caixa falha, para (o que já foi buscado fica; o resto é retomado na rodada seguinte). Não
 * passa por lote: a busca é fato externo e não muda nenhuma decisão (o nome vem na etapa seguinte).
 */
@Service
public class SearchOrdersUseCase {

	private static final Logger log = LoggerFactory.getLogger(SearchOrdersUseCase.class);

	public static final int MAX_PER_ROUND = 50;

	/** Dias antes e depois da data do gasto em que o email pode ter sido enviado (ADR-0042, item 3). */
	static final int DAYS_BEFORE = 5;

	static final int DAYS_AFTER = 1;

	private final TransactionRepository transactions;

	private final OrderSearchRepository results;

	private final Mailbox mailbox;

	private final OrderReader reader;

	private final OrderSettings settings;

	private final LayoutLog layouts;

	private final Clock clock;

	public SearchOrdersUseCase(TransactionRepository transactions, OrderSearchRepository results, Mailbox mailbox,
			OrderReader reader, OrderSettings settings, LayoutLog layouts, Clock clock) {
		this.transactions = transactions;
		this.results = results;
		this.mailbox = mailbox;
		this.reader = reader;
		this.settings = settings;
		this.layouts = layouts;
		this.clock = clock;
	}

	/**
	 * O resultado de uma rodada.
	 *
	 * @param searched quantos gastos ganharam resultado guardado
	 * @param found    quantos deles acharam o pedido
	 * @param stoppedBy o motivo, se a rodada parou porque a caixa falhou; senão nulo
	 * @param more     verdadeiro se a rodada parou no teto com mais gastos pendentes
	 */
	public record Round(int searched, int found, @org.jspecify.annotations.Nullable String stoppedBy, boolean more) {
	}

	public Round round() {
		Optional<OrderSettings.Search> config = settings.current();
		if (config.isEmpty()) {
			return new Round(0, 0, null, false);
		}
		Map<Long, Transaction> byId = new HashMap<>();
		for (Transaction transaction : transactions.findAll()) {
			if (transaction.id() != null) {
				byId.put(transaction.id(), transaction);
			}
		}
		Set<Long> done = results.searched();
		List<Expense> pending = byId.values()
			.stream()
			.map(OrderExpenses::of)
			.flatMap(Optional::stream)
			.filter(expense -> !expense.date().isBefore(config.get().since()) && !done.contains(expense.id()))
			.sorted(Comparator.comparing(Expense::date).thenComparingLong(Expense::id).reversed())
			.toList();
		boolean more = pending.size() > MAX_PER_ROUND;
		List<Expense> batch = pending.subList(0, Math.min(pending.size(), MAX_PER_ROUND));

		List<Claim> claims = new ArrayList<>();
		String stoppedBy = null;
		for (Expense expense : batch) {
			Mailbox.Result result = mailbox.search(expense.value(), expense.date().minusDays(DAYS_BEFORE),
					expense.date().plusDays(DAYS_AFTER));
			if (result instanceof Mailbox.Result.Failed failed) {
				stoppedBy = failed.reason();
				more = false;
				break;
			}
			List<ReadOrder> reads = read(((Mailbox.Result.Messages) result).messages(), config.get().ignore());
			claims.add(new Claim(expense.id(), expense.date(), OrderMatching.match(expense.value(), reads)));
		}
		int found = save(claims, byId);
		return new Round(claims.size(), found, stoppedBy, more);
	}

	private List<ReadOrder> read(List<MailMessage> messages, List<String> ignore) {
		List<ReadOrder> reads = new ArrayList<>();
		for (MailMessage message : messages) {
			String sender = message.sender().toLowerCase(java.util.Locale.ROOT);
			if (message.messageId().isBlank()) {
				continue;
			}
			if (ignore.stream().anyMatch(entry -> sender.contains(entry.toLowerCase(java.util.Locale.ROOT)))) {
				continue;
			}
			try {
				OrderReader.Reading reading = reader.read(message);
				if (reading instanceof OrderReader.Reading.Read read) {
					reads.add(read.order());
					if (read.order().layout() != null) {
						noteLayout(message, read.order().translator(), read.order().layout(), true);
					}
				}
				else if (reading instanceof OrderReader.Reading.Unreadable unreadable && unreadable.layout() != null) {
					noteLayout(message, unreadable.translator(), unreadable.layout(), false);
				}
			}
			catch (RuntimeException e) {
				log.warn("Um email não foi lido: {}", e.getMessage());
			}
		}
		return reads;
	}

	/** Registra o layout do email; falha aqui não derruba a rodada. */
	private void noteLayout(MailMessage message, String translator, String layout, boolean read) {
		try {
			layouts.seen(message, translator, layout, read);
		}
		catch (RuntimeException e) {
			log.warn("O layout de um email não foi registrado: {}", e.getMessage());
		}
	}

	/** Desempata (entre as transações da rodada e as já guardadas), grava e devolve quantas ficaram com "achou". */
	private int save(List<Claim> fresh, Map<Long, Transaction> byId) {
		Set<String> messageIds = new HashSet<>();
		for (Claim claim : fresh) {
			if (claim.outcome() instanceof SearchOutcome.Found found) {
				messageIds.add(found.read().messageId());
			}
		}
		List<Claim> all = new ArrayList<>(fresh);
		if (!messageIds.isEmpty()) {
			for (OrderSearchRepository.Stored stored : results.found()) {
				Transaction transaction = byId.get(stored.transactionId());
				if (transaction != null && messageIds.contains(stored.read().messageId())) {
					all.add(new Claim(stored.transactionId(), transaction.date(), new SearchOutcome.Found(stored.read())));
				}
			}
		}
		List<SearchOutcome> resolved = OrderMatching.resolve(all);
		int found = 0;
		for (int i = 0; i < all.size(); i++) {
			boolean isFresh = i < fresh.size();
			SearchOutcome outcome = resolved.get(i);
			if (isFresh || !outcome.equals(all.get(i).outcome())) {
				results.save(all.get(i).transactionId(), outcome, clock.instant());
			}
			if (isFresh && outcome instanceof SearchOutcome.Found) {
				found++;
			}
		}
		return found;
	}
}
