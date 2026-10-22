package dev.financas.sources.domain.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;

class ConnectionTest {

	private static final Instant ONTEM = Instant.parse("2026-08-04T09:00:00Z");

	private static final Instant HOJE = Instant.parse("2026-08-05T09:00:00Z");

	private static final SourceAccount CORRENTE = new SourceAccount("c1", AccountKind.CHECKING, "Conta Corrente",
			"Santander", "0001/12345-6", new BigDecimal("1234.56"));

	private static final SourceAccount CARTAO = new SourceAccount("k1", AccountKind.CREDIT_CARD, "Cartão", "Santander",
			"1234", new BigDecimal("-300.00"));

	@Test
	void aNewConnectionHasNeverSynchronized() {
		Connection nova = Connection.pluggy("item-1");

		assertThat(nova.status()).isEqualTo(ConnectionStatus.NEW);
		assertThat(nova.lastSyncAt()).isNull();
		assertThat(nova.accounts()).isEmpty();
		assertThat(nova.hasNewData(new SourceItem(ConnectionStatus.OK, null, null))).isTrue();
	}

	@Test
	void theSourceStopsWhenItWasNotUpdatedForMoreThan36Hours() {
		Instant updated = Instant.parse("2026-08-03T09:00:00Z");
		Connection lida = new Connection(1L, SourceKind.PLUGGY, "item-1", ConnectionStatus.OK, null, updated, updated,
				List.of());

		assertThat(lida.stoppedFor(updated.plus(Connection.STALE_AFTER))).isNull();
		assertThat(lida.stoppedFor(updated.plus(Connection.STALE_AFTER).plusSeconds(1)))
			.isEqualTo(Connection.STALE_AFTER.plusSeconds(1));
		assertThat(lida.stoppedFor(updated.plusSeconds(3600))).isNull();
		assertThat(Connection.STALE_AFTER).hasHours(36);
	}

	@Test
	void aSourceNeverReadHasNoUpdateToCompareSoItIsNotStopped() {
		assertThat(Connection.pluggy("item-1").stoppedFor(HOJE)).isNull();
	}

	@Test
	void theItemIdIsRequired() {
		assertThatThrownBy(() -> Connection.pluggy(" ")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void observingTheItemTakesItsStatusAndDetail() {
		Connection conexao = Connection.pluggy("item-1")
			.observed(new SourceItem(ConnectionStatus.LOGIN_ERROR, "Reconecte no Meu Pluggy", ONTEM));

		assertThat(conexao.status()).isEqualTo(ConnectionStatus.LOGIN_ERROR);
		assertThat(conexao.statusDetail()).isEqualTo("Reconecte no Meu Pluggy");
		assertThat(conexao.sourceUpdatedAt()).as("só a sincronização avança").isNull();
	}

	@Test
	void afterASyncThereIsNewDataOnlyWhenTheSourceUpdatedAgain() {
		Connection sincronizada = Connection.pluggy("item-1").synced(HOJE, new SourceItem(ConnectionStatus.OK, null, ONTEM));

		assertThat(sincronizada.lastSyncAt()).isEqualTo(HOJE);
		assertThat(sincronizada.sourceUpdatedAt()).isEqualTo(ONTEM);
		assertThat(sincronizada.hasNewData(new SourceItem(ConnectionStatus.OK, null, ONTEM))).isFalse();
		assertThat(sincronizada.hasNewData(new SourceItem(ConnectionStatus.OK, null, HOJE))).isTrue();
		assertThat(sincronizada.hasNewData(new SourceItem(ConnectionStatus.OK, null, null))).isFalse();
	}

	@Test
	void theLastUpdateSeenOnlyMovesForward() {
		Connection conexao = Connection.pluggy("item-1")
			.synced(HOJE, new SourceItem(ConnectionStatus.OK, null, HOJE))
			.synced(HOJE.plusSeconds(60), new SourceItem(ConnectionStatus.OK, null, ONTEM));

		assertThat(conexao.sourceUpdatedAt()).isEqualTo(HOJE);
	}

	@Test
	void anItemThatIsUpdatingIsNotReadYet() {
		assertThat(Connection.pluggy("item-1").hasNewData(new SourceItem(ConnectionStatus.UPDATING, null, HOJE)))
			.isFalse();
	}

	@Test
	void onlyTheCheckingAccountIsTracked() {
		Connection conexao = Connection.pluggy("item-1");

		assertThat(conexao.unlinked(List.of(CORRENTE, CARTAO))).containsExactly(CORRENTE, CARTAO);
		assertThat(Connection.tracks(CORRENTE)).isTrue();
		assertThat(Connection.tracks(CARTAO)).isFalse();
	}

	@Test
	void linkingMapsTheSourceAccountToTheLedgerOrIgnoresIt() {
		Connection conexao = Connection.pluggy("item-1").linked(CORRENTE, 7L).linked(CARTAO, null);

		assertThat(conexao.accounts()).containsExactly(new AccountLink("c1", AccountKind.CHECKING, "Conta Corrente", 7L),
				new AccountLink("k1", AccountKind.CREDIT_CARD, "Cartão", null));
		assertThat(conexao.linkOf("c1")).map(AccountLink::accountId).contains(7L);
		assertThat(conexao.unlinked(List.of(CORRENTE, CARTAO))).isEmpty();
	}

	@Test
	void anExistingLinkDoesNotChange() {
		Connection conexao = Connection.pluggy("item-1").linked(CORRENTE, 7L).linked(CORRENTE, 8L);

		assertThat(conexao.accounts()).extracting(AccountLink::accountId).containsExactly(7L);
	}

	@Test
	void theConnectionFollowsATrackedKindUnlessTheMapIgnoresIt() {
		SourceAccount virouCorrente = new SourceAccount("k1", AccountKind.CHECKING, "Cartão", null, "1", BigDecimal.ONE);
		Connection conexao = Connection.pluggy("item-1").linked(CARTAO, null);

		assertThat(conexao.follows(CORRENTE)).as("ainda fora do mapa").isTrue();
		assertThat(conexao.follows(CARTAO)).isFalse();
		assertThat(conexao.follows(virouCorrente)).as("o vínculo ignorado não muda").isFalse();
		assertThat(conexao.linked(CORRENTE, 7L).follows(CORRENTE)).isTrue();
	}

	@Test
	void anUntrackedKindIsNeverLinkedToTheLedger() {
		assertThatThrownBy(() -> Connection.pluggy("item-1").linked(CARTAO, 9L))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void withIdKeepsTheRestAndEveryStatusHasALabel() {
		Connection nova = Connection.pluggy("item-1").withId(9L);

		assertThat(nova.id()).isEqualTo(9L);
		assertThat(nova.externalId()).isEqualTo("item-1");
		assertThat(nova.status()).isEqualTo(ConnectionStatus.NEW);
		for (ConnectionStatus status : ConnectionStatus.values()) {
			assertThat(status.label()).isNotBlank();
		}
	}
}
