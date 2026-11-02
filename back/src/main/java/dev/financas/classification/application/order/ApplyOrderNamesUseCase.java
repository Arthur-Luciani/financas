package dev.financas.classification.application.order;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Dá às transações o nome do pedido achado no email (ADR-0042, item 5): o que foi comprado, num lote só por rodada
 * ({@link ChangeCause#ORDERS}), que se desfaz pelo Histórico. O nome dado pela pessoa nunca é trocado (o {@code title}
 * da transação só é gravado por ela; o nome que uma regra ou o CNPJ dá é derivado na leitura), e o do pedido vale
 * sobre o da regra. Cada resultado é aplicado uma vez: depois de desfeito, o nome não volta. A categoria e a anotação
 * não são tocadas.
 */
@Service
public class ApplyOrderNamesUseCase {

	private static final Logger log = LoggerFactory.getLogger(ApplyOrderNamesUseCase.class);

	private final OrderSearchRepository results;

	private final TransactionRepository transactions;

	private final ChangeRecorder recorder;

	private final Clock clock;

	public ApplyOrderNamesUseCase(OrderSearchRepository results, TransactionRepository transactions,
			ChangeRecorder recorder, Clock clock) {
		this.results = results;
		this.transactions = transactions;
		this.recorder = recorder;
		this.clock = clock;
	}

	/** Aplica os nomes pendentes e devolve quantas transações ganharam nome. */
	@Transactional
	public int execute() {
		List<OrderSearchRepository.Stored> pending = results.unnamed();
		if (pending.isEmpty()) {
			return 0;
		}
		List<Long> done = new ArrayList<>();
		List<Transaction> renamed = new ArrayList<>();
		for (OrderSearchRepository.Stored stored : pending) {
			Optional<Transaction> transaction = transactions.findById(stored.transactionId());
			done.add(stored.transactionId());
			Optional<String> name = stored.read().order().name();
			if (transaction.isPresent() && transaction.get().title() == null && name.isPresent()) {
				renamed.add(transaction.get().withTitle(name.get()));
			}
		}
		if (!renamed.isEmpty()) {
			recorder.within(ChangeCause.ORDERS, () -> {
				recorder.describe("Pedidos do email: nome de " + renamed.size()
						+ (renamed.size() == 1 ? " transação" : " transações"));
				transactions.saveAll(renamed, List.of());
			});
		}
		results.markNamed(done, clock.instant());
		if (!renamed.isEmpty()) {
			log.info("Pedidos do email: {} nomes aplicados", renamed.size());
		}
		return renamed.size();
	}
}
