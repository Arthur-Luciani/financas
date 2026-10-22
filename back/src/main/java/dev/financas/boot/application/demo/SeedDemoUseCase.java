package dev.financas.boot.application.demo;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.classification.application.review.ReviewUseCase;
import dev.financas.ledger.application.transaction.EditTransactionUseCase;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.sources.application.connection.ConnectionsUseCase;
import dev.financas.sources.application.sync.SyncConnectionUseCase;
import dev.financas.sources.domain.connection.Connection;

/**
 * Enche a demonstração (ADR-0024, item 3), só num banco recém-criado: conecta a fonte da demonstração e
 * sincroniza (os fatos chegam todos em "A classificar"), grava o cadastro num lote {@code DEMO} (o fim do lote
 * classifica) e faz algumas decisões à mão, cada uma no seu lote, para a Atividade e a linha do tempo terem o que
 * mostrar. Tudo pelos casos de uso de sempre. Por fim arma o segundo retrato da fonte, para o "Sincronizar agora".
 */
@Service
@Profile(SeedDemoUseCase.PROFILE)
public class SeedDemoUseCase {

	static final String PROFILE = "demo";

	private static final Logger log = LoggerFactory.getLogger(SeedDemoUseCase.class);

	private final ConnectionsUseCase connections;

	private final SyncConnectionUseCase sync;

	private final DemoCadastro cadastro;

	private final ReviewUseCase review;

	private final EditTransactionUseCase edit;

	private final DemoSource source;

	private final Clock clock;

	public SeedDemoUseCase(ConnectionsUseCase connections, SyncConnectionUseCase sync, DemoCadastro cadastro,
			ReviewUseCase review, EditTransactionUseCase edit, DemoSource source,
			Clock clock) {
		this.connections = connections;
		this.sync = sync;
		this.cadastro = cadastro;
		this.review = review;
		this.edit = edit;
		this.source = source;
		this.clock = clock;
	}

	/**
	 * Semeia a demonstração num banco ainda sem conexão.
	 *
	 * @return se semeou; num banco que já tem conexão, não faz nada
	 */
	public boolean seedIfEmpty() {
		if (!connections.list().isEmpty()) {
			return false;
		}
		Instant started = clock.instant();
		DemoLife life = source.life();
		Connection connection = connections.create(DemoSource.ITEM_ID);
		sync.sync(connection.id(), true);
		Map<String, Long> categories = cadastro.register(life.registry()).value();
		decisions(life);
		source.advance();
		log.info("Demonstração semeada em {} ms: {} lançamentos, {} categorias",
				Duration.between(started, clock.instant()).toMillis(),
				life.facts().stream().filter(fact -> fact.visibleIn(1)).count(), categories.size());
		return true;
	}

	/**
	 * Decisões à mão, depois do cadastro, cada uma no seu lote: um extraordinário com anotação e um nome, em
	 * saídas do mês anterior que o cadastro deixou em "A classificar". Assim o lote {@code DEMO} continua
	 * desfazível (desfazer confere que ninguém mexeu depois no que ele mudou, nem usou uma categoria dele).
	 */
	private void decisions(DemoLife life) {
		List<Transaction> queue = review.queue(YearMonth.from(life.today()).minusMonths(1))
			.stream()
			.map(ReviewUseCase.Item::transaction)
			.toList();
		if (queue.size() >= 2) {
			edit.execute(queue.get(0).id(), null, "Dividido com a Bia", true);
			edit.execute(queue.get(1).id(), "Compra do mês", null, null);
		}
	}
}
