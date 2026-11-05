package dev.financas.classification.infra.order;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.ApplyOrderNamesUseCase;
import dev.financas.classification.application.order.SearchOrdersUseCase;
import dev.financas.classification.application.order.SearchOrdersUseCase.Round;
import dev.financas.history.application.BatchRecorded;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A busca de pedidos do email em segundo plano, acordada por evento (ADR-0042 e ADR-0043, o mesmo mecanismo que o
 * CNPJ tinha antes do ADR-0045): uma rodada na subida e uma depois de cada lote gravado que trouxe lançamento de fato novo
 * (o critério do {@code ClassifyOnBatchClose}). Uma thread só; os pedidos se juntam. Se a rodada parou no teto com
 * mais gastos pendentes, agenda outra; se a caixa falhou, não (o próximo evento retoma). Desligada por
 * {@code cofre.email.enabled=false} (os testes) e, sem o {@code email.properties}, a rodada não faz nada. Ao fim da
 * rodada, aplica os nomes dos pedidos achados ({@link ApplyOrderNamesUseCase}). Uma linha de log por rodada.
 */
@Component
@ConditionalOnProperty(name = "cofre.email.enabled", havingValue = "true", matchIfMissing = true)
public class OrderSearchWorker implements BatchRecorded {

	private static final Logger log = LoggerFactory.getLogger(OrderSearchWorker.class);

	private final Executor executor;

	private final ExecutorService ownExecutor;

	private final Supplier<Round> round;

	/** Há uma rodada na fila que ainda não começou. */
	private final AtomicBoolean queued = new AtomicBoolean();

	/** A subida terminou: antes disso os lotes (a semeadura da demonstração) não acordam, como no CNPJ. */
	private volatile boolean ready;

	@Autowired
	public OrderSearchWorker(SearchOrdersUseCase search, ApplyOrderNamesUseCase names) {
		this(Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "busca-pedidos");
			thread.setDaemon(true);
			return thread;
		}), () -> {
			Round result = search.round();
			try {
				names.execute();
			}
			catch (RuntimeException e) {
				log.warn("Os nomes dos pedidos não foram aplicados: {}", e.getMessage());
			}
			return result;
		}, true);
	}

	/** Para os testes: o executor e a rodada vêm de fora. */
	OrderSearchWorker(Executor executor, Supplier<Round> round) {
		this(executor, round, false);
	}

	private OrderSearchWorker(Executor executor, Supplier<Round> round, boolean owns) {
		this.executor = executor;
		this.ownExecutor = owns ? (ExecutorService) executor : null;
		this.round = round;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onReady() {
		ready = true;
		wake();
	}

	@Override
	public void recorded(ChangeCause cause, List<AggregateChange> changes) {
		if (ready && cause != ChangeCause.UNDO && hasNewFact(changes)) {
			wake();
		}
	}

	/** Algum lançamento de fato que não estava em nenhum "antes" do lote. */
	static boolean hasNewFact(List<AggregateChange> changes) {
		Set<Long> before = new HashSet<>();
		for (AggregateChange change : changes) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION) && change.before() instanceof Transaction t) {
				t.facts().stream().map(Entry::id).forEach(before::add);
			}
		}
		for (AggregateChange change : changes) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION) && change.after() instanceof Transaction t
					&& t.facts().stream().anyMatch(fact -> !before.contains(fact.id()))) {
				return true;
			}
		}
		return false;
	}

	/** Pede uma rodada; pedidos com uma rodada ainda na fila viram um só. */
	void wake() {
		if (queued.compareAndSet(false, true)) {
			try {
				executor.execute(this::run);
			}
			catch (RuntimeException e) {
				queued.set(false);
				log.warn("A busca de pedidos não foi agendada: {}", e.getMessage());
			}
		}
	}

	private void run() {
		queued.set(false);
		try {
			Round result = round.get();
			if (result.stoppedBy() != null) {
				log.info("Pedidos do email: {} buscados, {} achados; parou porque {}", result.searched(),
						result.found(), result.stoppedBy());
			}
			else if (result.searched() > 0) {
				log.info("Pedidos do email: {} buscados, {} achados", result.searched(), result.found());
			}
			if (result.more()) {
				wake();
			}
		}
		catch (RuntimeException e) {
			log.warn("A busca de pedidos falhou: {}", e.getMessage());
		}
	}

	@PreDestroy
	void close() {
		if (ownExecutor != null) {
			ownExecutor.shutdown();
		}
	}
}
