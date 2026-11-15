package dev.financas.sources.web.connection;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.sources.application.connection.ConnectionsUseCase;
import dev.financas.sources.application.sync.SyncConnectionUseCase;
import dev.financas.sources.application.sync.SyncResult;
import dev.financas.sources.application.sync.SyncResult.AccountAnchor;

/** As conexões com as fontes (o Pluggy): listar, conectar um item e sincronizar agora. */
@RestController
@RequestMapping("/api/connections")
class ConnectionController {

	private final ConnectionsUseCase connections;

	private final SyncConnectionUseCase sync;

	private final Clock clock;

	ConnectionController(ConnectionsUseCase connections, SyncConnectionUseCase sync, Clock clock) {
		this.connections = connections;
		this.sync = sync;
		this.clock = clock;
	}

	@GetMapping
	List<ConnectionView> list(@RequestParam(defaultValue = "200") int limit, @RequestParam(defaultValue = "0") int offset) {
		boolean configured = connections.credentialsConfigured();
		String file = connections.credentialsLocation();
		return connections.list(offset, limit)
			.stream()
			.map(connection -> ConnectionView.of(connection, configured, file, clock.instant()))
			.toList();
	}

	@PostMapping
	ConnectionCreated create(@RequestBody NewConnection body) {
		if (body.itemId() == null || body.itemId().isBlank()) {
			throw new IllegalArgumentException("Informe o id do item do Pluggy");
		}
		return new ConnectionCreated(ConnectionView.of(connections.create(body.itemId()),
				connections.credentialsConfigured(), connections.credentialsLocation(), clock.instant()));
	}

	/** "Sincronizar agora": lê as transações mesmo que o Pluggy não tenha atualizado. */
	@PostMapping("/{id}/sync")
	SyncView sync(@PathVariable long id) {
		SyncResult result = sync.sync(id, true);
		return new SyncView(ConnectionView.of(result.connection(), true, connections.credentialsLocation(), clock.instant()),
				result.read(), result.created(), result.revised(), result.removed(),
				result.anchors().stream().map(AnchorView::of).toList(), result.removedFromJoined(), result.changeSetId());
	}

	record NewConnection(@Nullable String itemId) {
	}

	record ConnectionCreated(ConnectionView connection) {
	}

	/**
	 * @param removedFromJoined lançamentos que a fonte removeu de transações juntadas: o dinheiro
	 *                          "some" entre as contas
	 */
	record SyncView(ConnectionView connection, boolean read, int created, int revised, int removed,
			List<AnchorView> anchors, List<Long> removedFromJoined, @Nullable Long changeSetId) {
	}

	/** A âncora gravada, conferida; valores no sinal do livro. */
	record AnchorView(long accountId, LocalDate date, BigDecimal balance, BigDecimal computed, BigDecimal difference,
			boolean matches) {

		static AnchorView of(AccountAnchor anchor) {
			BalanceCheck check = anchor.check();
			return new AnchorView(anchor.accountId(), check.assertion().date(), check.assertion().balance(),
					check.computed(), check.difference(), check.matches());
		}
	}
}
