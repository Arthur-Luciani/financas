package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Stamp;

class PayeeTest {

	private static final PayeeIdentifier AURORA = PayeeIdentifier.name("AURORA");

	private static final PayeeIdentifier MARKETPLACE = PayeeIdentifier.name("PIX MARKETPLACE");

	@Test
	void aNewPayeeHasOnlyTheIdentifierItWasCreatedFor() {
		Payee payee = Payee.createFor(AURORA);

		assertThat(payee.id()).isNull();
		assertThat(payee.identifiers()).containsExactly(AURORA);
		assertThat(payee.nickname()).isNull();
	}

	@Test
	void theStampGoesAlongAndDoesNotCountAsWhatThePayeeDecides() {
		Stamp stamp = Stamp.createdAt(Instant.parse("2026-10-01T12:00:00Z"));
		Payee aurora = new Payee(1L, Set.of(AURORA), null).withStamp(stamp);

		assertThat(aurora.withNickname("Aurora").withId(2L).stamp()).isEqualTo(stamp);
		assertThat(aurora.withIdentifier(MARKETPLACE).stamp()).isEqualTo(stamp);
		assertThat(aurora.withId(2L).decidesTheSameAs(aurora.withStamp(null))).isTrue();
		assertThat(aurora.decidesTheSameAs(aurora.withNickname("Aurora"))).isFalse();
		assertThat(aurora.decidesTheSameAs(aurora.withIdentifier(MARKETPLACE))).isFalse();
		assertThat(Payee.createFor(AURORA).stamp()).isNull();
	}

	@Test
	void needsAnIdentifier() {
		assertThatThrownBy(() -> new Payee(1L, Set.of(), null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Favorecido precisa de pelo menos um identificador");
	}

	@Test
	void nicknameIsTrimmedAndLimited() {
		assertThat(Payee.createFor(AURORA).withNickname("  Aurora ").nickname()).isEqualTo("Aurora");
		assertThat(Payee.createFor(AURORA).withNickname(" ").nickname()).isNull();
		assertThatThrownBy(() -> Payee.createFor(AURORA).withNickname("x".repeat(61)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Nome com no máximo 60 caracteres");
	}

	@Test
	void mergeJoinsTheIdentifiersKeepsItsOwnNicknameAndFillsTheRest() {
		Payee aurora = new Payee(1L, Set.of(AURORA), null);
		Payee other = new Payee(2L, Set.of(PayeeIdentifier.name("AURORAVILANOVA"), PayeeIdentifier.document("123")),
				"Aurora");

		Payee merged = aurora.merge(other);

		assertThat(merged.id()).isEqualTo(1L);
		assertThat(merged.identifiers()).hasSize(3);
		assertThat(merged.nickname()).isEqualTo("Aurora");
		assertThat(other.withNickname("Vila").merge(aurora).nickname()).isEqualTo("Vila");
		assertThat(other.merge(aurora.withNickname("Outro")).nickname()).isEqualTo("Aurora");
	}

	@Test
	void separatesAnIdentifierButNotTheOnlyOne() {
		Payee payee = Payee.createFor(AURORA).withIdentifier(PayeeIdentifier.name("AURORAVILANOVA"));

		assertThat(payee.withoutIdentifier(AURORA).identifiers()).containsExactly(PayeeIdentifier.name("AURORAVILANOVA"));
		assertThatThrownBy(() -> Payee.createFor(AURORA).withoutIdentifier(AURORA))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Este é o único identificador do favorecido");
		assertThatThrownBy(() -> payee.withoutIdentifier(MARKETPLACE)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theNameShownIsTheNicknameOrTheFirstName() {
		Payee payee = new Payee(1L, Set.of(PayeeIdentifier.document("123"), AURORA), null);

		assertThat(payee.label()).isEqualTo("AURORA");
		assertThat(payee.withNickname("Aurora").label()).isEqualTo("Aurora");
		assertThat(new Payee(1L, Set.of(PayeeIdentifier.document("123")), null).label()).isEqualTo("123");
	}

	@Test
	void aNicknameOfExactlyTheLimitIsAccepted() {
		assertThat(Payee.createFor(AURORA).withNickname("x".repeat(60)).nickname()).hasSize(60);
	}

	@Test
	void withIdKeepsTheRest() {
		Payee payee = new Payee(null, Set.of(AURORA), "Aurora").withId(5L);

		assertThat(payee.id()).isEqualTo(5L);
		assertThat(payee.identifiers()).containsExactly(AURORA);
		assertThat(payee.nickname()).isEqualTo("Aurora");
	}
}
