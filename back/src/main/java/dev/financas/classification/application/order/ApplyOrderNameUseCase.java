package dev.financas.classification.application.order;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.domain.order.OrderSearch;
import dev.financas.classification.domain.order.SearchOutcome;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Dá à transação o nome do pedido achado no email (ADR-0042, item 5 e ADR-0045): o que foi comprado, numa alteração
 * ({@link ChangeCause#ORDERS}), que se desfaz pelo Histórico. O nome dado pela pessoa nunca é trocado (o {@code title}
 * da transação só é gravado por ela; o nome que uma regra ou o CNPJ dá é derivado na leitura), e o do pedido vale
 * sobre o da regra. Cada resultado é aplicado uma vez: depois de desfeito, o nome não volta. A categoria e a anotação
 * não são tocadas.
 */
@Service
public class ApplyOrderNameUseCase {

	private static final Logger log = LoggerFactory.getLogger(ApplyOrderNameUseCase.class);

	private final OrderSearchRepository results;

	private final TransactionRepository transactions;

	private final ChangeRecorder recorder;

	private final Clock clock;

	public ApplyOrderNameUseCase(OrderSearchRepository results, TransactionRepository transactions,
			ChangeRecorder recorder, Clock clock) {
		this.results = results;
		this.transactions = transactions;
		this.recorder = recorder;
		this.clock = clock;
	}

	/** Aplica o nome do pedido à transação; devolve se ela ganhou nome. */
	@Transactional
	public boolean execute(long transactionId) {
		Optional<OrderSearch> search = results.findByTransactionId(transactionId);
		if (search.isEmpty() || search.get().named() || !(search.get().outcome() instanceof SearchOutcome.Found found)) {
			return false;
		}
		Optional<Transaction> transaction = transactions.findById(transactionId);
		Optional<String> name = found.read().order().name();
		boolean renamed = transaction.isPresent() && transaction.get().title() == null && name.isPresent();
		if (renamed) {
			Transaction named = transaction.get().withTitle(name.get());
			recorder.within(ChangeCause.ORDERS, () -> {
				recorder.describe("Pedidos do email: nome de 1 transação");
				transactions.saveAll(List.of(named), List.of());
			});
			log.info("Pedidos do email: nome aplicado à transação {}", transactionId);
		}
		results.markNamed(transactionId, clock.instant());
		return renamed;
	}
}
