package dev.financas.boot.infra.demo;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.sources.application.sync.SourceGateway;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * A fonte da demonstração (ADR-0024, item 3): no lugar do Pluggy, que o perfil {@code demo} desliga. Nesta
 * fase não tem conexão nenhuma, então nada é lido nem escrito; a D2 a enche com os fatos fictícios.
 */
@Component
@Profile(DemoEnvironment.PROFILE)
public class DemoGateway implements SourceGateway {

	private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

	@Override
	public boolean configured() {
		return true;
	}

	@Override
	public String credentialsLocation() {
		return "nenhum (demonstração)";
	}

	@Override
	public ZoneId zone() {
		return ZONE;
	}

	@Override
	public LocalDate historyStart() {
		return null;
	}

	@Override
	public SourceItem item(String itemId) {
		return new SourceItem(ConnectionStatus.OK, null, null);
	}

	@Override
	public List<Fetched<SourceAccount>> accounts(String itemId) {
		return List.of();
	}

	@Override
	public List<Fetched<SourceTransaction>> transactions(String accountExternalId, LocalDate from) {
		return List.of();
	}
}
