package dev.financas.classification.infra.company;

import java.util.List;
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

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.application.company.ConsultCompaniesUseCase;
import dev.financas.classification.application.company.ConsultCompaniesUseCase.Round;
import dev.financas.history.application.BatchRecorded;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;

/**
 * A consulta de CNPJ em segundo plano, acordada por evento (ADR-0043, que substitui o agendador do ADR-0041, item 2):
 * uma rodada na subida e uma depois de cada lote que mudou algum favorecido. Uma thread só; os pedidos se juntam
 * (com uma rodada na fila, outro {@link #wake()} não agenda nada; durante a rodada, agenda uma só depois dela). Se a
 * rodada parou no teto com mais pendentes, agenda outra em seguida. Desligada por {@code cofre.cnpj.enabled=false}
 * (os testes). Uma linha de log por rodada.
 */
@Component
@ConditionalOnProperty(name = "cofre.cnpj.enabled", havingValue = "true", matchIfMissing = true)
public class CompanyWorker implements BatchRecorded {

	private static final Logger log = LoggerFactory.getLogger(CompanyWorker.class);

	private final Executor executor;

	private final ExecutorService ownExecutor;

	private final Supplier<Round> round;

	/** Há uma rodada na fila que ainda não começou. */
	private final AtomicBoolean queued = new AtomicBoolean();

	/**
	 * A subida terminou. Antes disso os lotes (a semeadura da demonstração, por exemplo) não acordam: a rodada gravaria
	 * ao mesmo tempo que eles e o SQLite recusaria a transação deles; a rodada da subida pega o que ficou pendente.
	 */
	private volatile boolean ready;

	@Autowired
	public CompanyWorker(ConsultCompaniesUseCase consult) {
		this(Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "consulta-cnpj");
			thread.setDaemon(true);
			return thread;
		}), consult::round, true);
	}

	/** Para os testes: o executor e a rodada vêm de fora. */
	CompanyWorker(Executor executor, Supplier<Round> round) {
		this(executor, round, false);
	}

	private CompanyWorker(Executor executor, Supplier<Round> round, boolean owns) {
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
		if (ready && changes.stream().anyMatch(change -> change.key().type().equals(ClassificationAggregates.PAYEE))) {
			wake();
		}
	}

	/** Pede uma rodada; pedidos com uma rodada ainda na fila viram um só. */
	void wake() {
		if (queued.compareAndSet(false, true)) {
			try {
				executor.execute(this::run);
			}
			catch (RuntimeException e) {
				queued.set(false);
				log.warn("A consulta de CNPJ não foi agendada: {}", e.getMessage());
			}
		}
	}

	private void run() {
		queued.set(false);
		try {
			Round result = round.get();
			if (result.stoppedBy() != null) {
				log.info("Consulta de CNPJ: {} consultados; parou porque {}", result.consulted(), result.stoppedBy());
			}
			else if (result.consulted() > 0) {
				log.info("Consulta de CNPJ: {} consultados", result.consulted());
			}
			if (result.more()) {
				wake();
			}
		}
		catch (RuntimeException e) {
			log.warn("A consulta de CNPJ falhou: {}", e.getMessage());
		}
	}

	@PreDestroy
	void close() {
		if (ownExecutor != null) {
			ownExecutor.shutdownNow();
		}
	}
}
