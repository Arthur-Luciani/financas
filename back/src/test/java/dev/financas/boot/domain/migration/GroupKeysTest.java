package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

class GroupKeysTest {

	private final Map<Long, Long> payees = Map.of(7L, 31L);

	private final Map<Long, Long> rules = Map.of(2L, 45L);

	@Test
	void aPayeeKeyTakesTheNewId() {
		assertThat(GroupKeys.translate("payee:7", payees, rules)).contains("payee:31");
	}

	@Test
	void aRuleKeyTakesTheNewId() {
		assertThat(GroupKeys.translate("rule:2", payees, rules)).contains("rule:45");
	}

	@Test
	void aNameKeyStaysTheSame() {
		assertThat(GroupKeys.translate("key:NETFLIX COM", payees, rules)).contains("key:NETFLIX COM");
	}

	@Test
	void anIdThatWasNotMigratedIsLeftOut() {
		assertThat(GroupKeys.translate("payee:99", payees, rules)).isEmpty();
		assertThat(GroupKeys.translate("rule:99", payees, rules)).isEmpty();
	}

	@Test
	void anUnknownFormatIsLeftOut() {
		assertThat(GroupKeys.translate("payee:3:FUTEBOL", payees, rules)).isEmpty();
		assertThat(GroupKeys.translate("algo", payees, rules)).isEmpty();
		assertThat(GroupKeys.translate("key:", payees, rules)).isEmpty();
	}
}
