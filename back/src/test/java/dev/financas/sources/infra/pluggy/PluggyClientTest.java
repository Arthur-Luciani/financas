package dev.financas.sources.infra.pluggy;

import static dev.financas.sources.infra.pluggy.PluggyFixtures.CHECKING_ID;
import static dev.financas.sources.infra.pluggy.PluggyFixtures.ITEM_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

import dev.financas.sources.application.sync.SourceException;

class PluggyClientTest {

	private static final FakePluggy PLUGGY = new FakePluggy();

	private static final PluggyCredentials CREDENTIALS = new PluggyCredentials(FakePluggy.CLIENT_ID,
			FakePluggy.CLIENT_SECRET);

	private MutableClock clock;

	private PluggyClient client;

	@BeforeEach
	void setUp() {
		PLUGGY.reset();
		clock = new MutableClock(Instant.parse("2026-10-10T12:00:00Z"));
		client = new PluggyClient(PLUGGY.baseUrl(), () -> Optional.of(CREDENTIALS), clock);
	}

	@AfterAll
	static void stop() {
		PLUGGY.close();
	}

	@Test
	void authenticatesAndReadsTheItem() {
		JsonNode item = client.item(ITEM_ID);

		assertThat(item.path("status").asString()).isEqualTo("UPDATED");
		assertThat(PLUGGY.requests()).containsExactly("POST /auth", "GET /items/" + ITEM_ID);
	}

	@Test
	void reusesTheKeyUntilItIsAboutToExpire() {
		client.item(ITEM_ID);
		client.accounts(ITEM_ID);
		assertThat(PLUGGY.auths()).isEqualTo(1);

		clock.advance(PluggyClient.KEY_LIFETIME);
		client.item(ITEM_ID);

		assertThat(PLUGGY.auths()).isEqualTo(2);
	}

	@Test
	void aKeyRefusedByThePluggyIsRenewedOnce() {
		client.item(ITEM_ID);
		PLUGGY.expireKeys();

		assertThat(client.item(ITEM_ID).path("id").asString()).isEqualTo(ITEM_ID);
		assertThat(PLUGGY.auths()).isEqualTo(2);
	}

	@Test
	void wrongCredentialsAreAClearErrorWithoutTheSecret() {
		PluggyClient wrong = new PluggyClient(PLUGGY.baseUrl(),
				() -> Optional.of(new PluggyCredentials(FakePluggy.CLIENT_ID, "outro-segredo")), clock);

		assertThatThrownBy(() -> wrong.item(ITEM_ID)).isInstanceOf(SourceException.class)
			.hasMessageContaining("recusou as credenciais")
			.hasMessageNotContaining("outro-segredo");
	}

	@Test
	void withoutCredentialsNothingIsCalled() {
		PluggyClient none = new PluggyClient(PLUGGY.baseUrl(), Optional::empty, clock);

		assertThatThrownBy(() -> none.item(ITEM_ID)).isInstanceOf(SourceException.class)
			.hasMessageContaining("não configuradas");
		assertThat(PLUGGY.requests()).isEmpty();
	}

	@Test
	void anUnknownItemIsNotFound() {
		assertThatThrownBy(() -> client.item("00000000-0000-4000-8000-000000000999"))
			.isInstanceOf(SourceException.class)
			.hasMessageContaining("não encontrou o item")
			.hasMessageContaining("ITEM_NOT_FOUND");
	}

	@Test
	void readsTheItemWithALoginError() {
		PLUGGY.item(PluggyFixtures.read("item-login-error.json"));

		assertThat(client.item(ITEM_ID).path("status").asString()).isEqualTo("LOGIN_ERROR");
	}

	@Test
	void readsTheAccountsOfTheItem() {
		List<JsonNode> accounts = client.accounts(ITEM_ID);

		assertThat(accounts).extracting(account -> account.path("subtype").asString())
			.containsExactly("CHECKING_ACCOUNT", "CREDIT_CARD");
	}

	@Test
	void followsTheCursorUntilTheLastPage() {
		PLUGGY.pageSize(4);

		List<JsonNode> transactions = client.transactions(CHECKING_ID, LocalDate.of(2025, 10, 1));

		assertThat(transactions).hasSize(11);
		assertThat(PLUGGY.requests().stream().filter(request -> request.startsWith("GET /v2/transactions")))
			.hasSize(3)
			.allSatisfy(request -> assertThat(request).contains("accountId=" + CHECKING_ID)
				.contains("dateFrom=2025-10-01"));
	}

	@Test
	void asksOnlyFromTheDateOn() {
		assertThat(client.transactions(CHECKING_ID, LocalDate.of(2026, 10, 1))).hasSize(2);
	}

	@Test
	void theCursorIsTakenFromAQueryStringOrFromTheEncodedValue() {
		assertThat(PluggyClient.cursorOf("after=YWJj%3D")).isEqualTo("YWJj=");
		assertThat(PluggyClient.cursorOf("?accountId=x&after=YWJj%3D")).isEqualTo("YWJj=");
		assertThat(PluggyClient.cursorOf("YWJj%3D")).isEqualTo("YWJj=");
		assertThat(PluggyClient.cursorOf("abc+def/==")).as("o + do base64 não vira espaço").isEqualTo("abc+def/==");
		assertThat(PluggyClient.cursorOf("after=abc+def%2F")).isEqualTo("abc+def/");
	}

	@Test
	void aPluggyThatIsDownIsAClearError() {
		PluggyClient down = new PluggyClient(java.net.URI.create("http://127.0.0.1:1"), () -> Optional.of(CREDENTIALS),
				clock);

		assertThatThrownBy(() -> down.item(ITEM_ID)).isInstanceOf(SourceException.class)
			.hasMessageContaining("Não foi possível falar com o Pluggy");
	}

	/** Relógio que o teste avança. */
	static final class MutableClock extends Clock {

		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(java.time.Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}
}
