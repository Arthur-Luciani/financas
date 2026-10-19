package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.boot.domain.demo.DemoLife.Fact;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.sources.application.sync.SourceException;
import dev.financas.sources.application.sync.SourceGateway.Fetched;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * A fonte da demonstração entrega a vida fictícia no formato do Pluggy, traduzida pelo tradutor de verdade, e
 * tem dois retratos (ADR-0024, item 3).
 */
class DemoGatewayTest {

	private static final Instant NOW = Instant.parse("2026-10-19T15:00:00Z");

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);

	private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

	private final DemoGateway gateway = new DemoGateway(clock);

	private final DemoLife life = gateway.life();

	@Test
	void theTranslatedFactsAreTheOnesTheGeneratorMade() {
		List<Fetched<SourceTransaction>> read = gateway.transactions(life.checking().id(), gateway.historyStart());

		List<Fact> expected = life.facts().stream().filter(fact -> fact.visibleIn(1)).toList();
		assertThat(read).hasSize(expected.size());
		assertThat(read).allSatisfy(fetched -> assertThat(fetched.translated()).isNotNull());
		assertThat(read.stream().map(f -> f.translated().amount()).reduce(BigDecimal.ZERO, BigDecimal::add))
			.isEqualByComparingTo(expected.stream().map(Fact::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
		assertThat(read.stream().map(f -> f.translated().date()).toList())
			.containsExactlyInAnyOrderElementsOf(expected.stream().map(Fact::date).toList());
	}

	@Test
	void theBankVocabularyReachesTheLedgerAsTheRealTranslatorSeesIt() {
		List<SourceTransaction> read = gateway.transactions(life.checking().id(), gateway.historyStart())
			.stream()
			.map(Fetched::translated)
			.toList();

		assertThat(read).anyMatch(tx -> tx.channel() == Channel.YIELD);
		assertThat(read).anyMatch(tx -> tx.channel() == Channel.REVERSAL && tx.amount().signum() > 0);
		assertThat(read).anyMatch(tx -> tx.channel() == Channel.BOLETO
				&& "IMOBILIARIA CASA NOVA".equals(tx.counterparty().name()));
		assertThat(read).anyMatch(tx -> tx.channel() == Channel.DEBIT && "MERCADO GIRASSOL".equals(tx.counterparty().name()));
		assertThat(read).anyMatch(tx -> tx.channel() == Channel.PIX && "Metade do jantar".equals(tx.suggestedNote())
				&& "CAIO REZENDE PRADO".equals(tx.counterparty().name()));
		assertThat(read).filteredOn(tx -> tx.counterparty() != null)
			.allSatisfy(tx -> assertThat(tx.counterparty().document()).isNotBlank());
	}

	@Test
	void theFirstSnapshotHasThePendingOnesAndNotWhatOnlyArrivesToday() {
		List<SourceTransaction> read = gateway.transactions(life.checking().id(), gateway.historyStart())
			.stream()
			.map(Fetched::translated)
			.toList();

		assertThat(read).filteredOn(tx -> tx.status() == EntryStatus.PENDING).hasSizeGreaterThanOrEqualTo(2);
		assertThat(read).filteredOn(tx -> tx.date().equals(TODAY) && tx.status() == EntryStatus.POSTED).isEmpty();
	}

	@Test
	void afterAdvancingTheTodaysArriveAndThePendingOnesComeBackSettledWithAnotherId() {
		List<Fetched<SourceTransaction>> before = gateway.transactions(life.checking().id(), gateway.historyStart());
		gateway.advance();
		List<Fetched<SourceTransaction>> after = gateway.transactions(life.checking().id(), gateway.historyStart());

		assertThat(after).hasSize(before.size() + (int) life.facts().stream().filter(f -> !f.visibleIn(1)).count());
		assertThat(after).allSatisfy(fetched -> assertThat(fetched.translated().status()).isEqualTo(EntryStatus.POSTED));
		List<String> pendingBefore = before.stream()
			.filter(f -> f.translated().status() == EntryStatus.PENDING)
			.map(Fetched::externalId)
			.toList();
		assertThat(pendingBefore).isNotEmpty();
		assertThat(after.stream().map(Fetched::externalId).toList()).doesNotContainAnyElementsOf(pendingBefore);
	}

	@Test
	void readingAgainAfterAdvancingChangesNothing() {
		gateway.advance();

		assertThat(gateway.transactions(life.checking().id(), gateway.historyStart()))
			.isEqualTo(gateway.transactions(life.checking().id(), gateway.historyStart()));
		assertThat(gateway.accounts(DemoGateway.ITEM_ID)).isEqualTo(gateway.accounts(DemoGateway.ITEM_ID));
	}

	@Test
	void theBalanceFollowsTheSnapshot() {
		SourceAccount first = checking(gateway);
		gateway.advance();
		SourceAccount second = checking(gateway);

		assertThat(first.balance()).isEqualByComparingTo(life.balance(1));
		assertThat(second.balance()).isEqualByComparingTo(life.balance(2));
		assertThat(second.balance()).isNotEqualByComparingTo(first.balance());
	}

	@Test
	void onlyTheCheckingAccountIsFollowedWhileTheSavingsAndTheCardAreOnTheSource() {
		List<SourceAccount> accounts = gateway.accounts(DemoGateway.ITEM_ID).stream().map(Fetched::translated).toList();

		assertThat(accounts).extracting(SourceAccount::kind)
			.containsExactlyInAnyOrder(AccountKind.CHECKING, AccountKind.SAVINGS, AccountKind.CREDIT_CARD);
		assertThat(gateway.transactions(accounts.stream().filter(a -> a.kind() == AccountKind.SAVINGS).findFirst().orElseThrow()
			.externalId(), gateway.historyStart())).isEmpty();
	}

	@Test
	void theItemIsUpdatedAndTheSecondSnapshotIsNewer() {
		var first = gateway.item(DemoGateway.ITEM_ID);
		gateway.advance();
		var second = gateway.item(DemoGateway.ITEM_ID);

		assertThat(first.status()).isEqualTo(ConnectionStatus.OK);
		assertThat(second.updatedAt()).isAfter(first.updatedAt());
		assertThat(gateway.historyStart()).isEqualTo(LocalDate.of(2026, 4, 1));
	}

	@Test
	void anUnknownConnectionIsRefusedInPortuguese() {
		assertThatThrownBy(() -> gateway.item("outro")).isInstanceOf(SourceException.class)
			.hasMessage("Esta conexão não existe na demonstração");
		assertThatThrownBy(() -> gateway.accounts("outro")).isInstanceOf(SourceException.class);
	}

	@Test
	void twoStartsOnTheSameDayDeliverTheSameThing() {
		DemoGateway other = new DemoGateway(clock);

		assertThat(other.transactions(life.checking().id(), other.historyStart()))
			.isEqualTo(gateway.transactions(life.checking().id(), gateway.historyStart()));
		assertThat(other.accounts(DemoGateway.ITEM_ID)).isEqualTo(gateway.accounts(DemoGateway.ITEM_ID));
	}

	@Test
	void thePayloadIsTheJsonAsThePluggySendsIt() {
		Fetched<SourceTransaction> any = gateway.transactions(life.checking().id(), gateway.historyStart()).getFirst();

		assertThat(any.payload()).contains("\"operationType\"").contains("\"paymentData\"").contains(any.externalId());
	}

	private static SourceAccount checking(DemoGateway gateway) {
		return gateway.accounts(DemoGateway.ITEM_ID)
			.stream()
			.map(Fetched::translated)
			.filter(account -> account.kind() == AccountKind.CHECKING)
			.findFirst()
			.orElseThrow();
	}
}
