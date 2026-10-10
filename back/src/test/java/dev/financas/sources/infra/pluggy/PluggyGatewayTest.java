package dev.financas.sources.infra.pluggy;

import static dev.financas.sources.infra.pluggy.PluggyFixtures.CHECKING_ID;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.node.ObjectNode;

import dev.financas.sources.application.sync.SourceGateway.Fetched;
import dev.financas.sources.domain.snapshot.SourceTransaction;

class PluggyGatewayTest {

	private static final FakePluggy PLUGGY = new FakePluggy();

	private final PluggyGateway gateway = gateway(PLUGGY.baseUrl());

	@AfterAll
	static void stop() {
		PLUGGY.close();
	}

	@Test
	void eachTransactionComesWithItsJsonAndItsTranslation() {
		List<Fetched<SourceTransaction>> fetched = gateway.transactions(CHECKING_ID, LocalDate.of(2025, 10, 1));

		assertThat(fetched).hasSize(11).allSatisfy(f -> {
			assertThat(f.translated()).isNotNull();
			assertThat(f.payload()).contains(f.externalId());
		});
	}

	@Test
	void aTransactionTheCofreDoesNotUnderstandIsKeptUntranslatedWithoutStoppingTheOthers() {
		List<ObjectNode> transactions = new ArrayList<>(PluggyFixtures.transactions());
		ObjectNode fraction = PluggyFixtures.transaction(1);
		fraction.put("id", "estranha-1").put("amount", new BigDecimal("0.005"));
		ObjectNode noDate = PluggyFixtures.transaction(2);
		noDate.put("id", "estranha-2").putNull("date");
		transactions.add(fraction);
		PLUGGY.transactions(transactions);

		List<Fetched<SourceTransaction>> fetched = gateway.transactions(CHECKING_ID, LocalDate.of(2025, 10, 1));
		SourceTransaction withoutDate = PluggyGateway.translatedOrNull(noDate, new PluggyTranslator()::transaction);

		assertThat(fetched).hasSize(12);
		assertThat(fetched).filteredOn(f -> f.externalId().equals("estranha-1"))
			.singleElement()
			.satisfies(f -> assertThat(f.translated()).isNull());
		assertThat(fetched).filteredOn(f -> f.translated() != null).hasSize(11);
		assertThat(withoutDate).isNull();
		PLUGGY.reset();
	}

	private static PluggyGateway gateway(URI baseUrl) {
		PluggySettings settings = new PluggySettings(new PluggyProperties(baseUrl, FakePluggy.CLIENT_ID,
				FakePluggy.CLIENT_SECRET, "target/sem-credenciais-pluggy.properties", null, null, null));
		Clock clock = Clock.fixed(Instant.parse("2026-10-10T15:00:00Z"), ZoneOffset.UTC);
		return new PluggyGateway(new PluggyClient(baseUrl, settings::credentials, clock), new PluggyTranslator(),
				settings);
	}
}
