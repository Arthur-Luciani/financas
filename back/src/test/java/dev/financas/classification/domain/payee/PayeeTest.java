package dev.financas.classification.domain.payee;

import static dev.financas.ledger.domain.Contas.aClassificar;
import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Stamp;
import dev.financas.ledger.domain.account.Account;

class PayeeTest {

	private final Account restaurantes = umaCategoria("Restaurantes");

	private final Account poupanca = umaPoupanca();

	private static final PayeeIdentifier AURORA = PayeeIdentifier.name("AURORA");

	private static final PayeeIdentifier MARKETPLACE = PayeeIdentifier.name("PIX MARKETPLACE");

	@Test
	void aNewPayeeHasOnlyTheIdentifierItWasCreatedFor() {
		Payee payee = Payee.createFor(AURORA);

		assertThat(payee.id()).isNull();
		assertThat(payee.identifiers()).containsExactly(AURORA);
		assertThat(payee.nickname()).isNull();
		assertThat(payee.defaultAccountId()).isNull();
		assertThat(payee.self()).isFalse();
	}

	@Test
	void theIdentityChangesWhenSelfFlipsOrANameLeaves() {
		PayeeIdentifier vilanova = PayeeIdentifier.name("AURORAVILANOVA");
		Payee aurora = new Payee(1L, Set.of(AURORA, vilanova), null, restaurantes.id(), false);

		assertThat(Payee.identityChange(aurora, aurora.withNickname("Aurora"))).isEmpty();
		assertThat(Payee.identityChange(aurora, aurora.withDefaultAccount(null))).isEmpty();
		assertThat(Payee.identityChange(aurora, aurora.withoutIdentifier(vilanova))).containsExactly(vilanova);
		assertThat(Payee.identityChange(aurora, aurora.withIdentifier(MARKETPLACE))).containsExactly(MARKETPLACE);
		assertThat(Payee.identityChange(aurora, aurora.markSelf(null))).containsExactlyInAnyOrder(AURORA, vilanova);
		assertThat(Payee.identityChange(aurora, null)).containsExactlyInAnyOrder(AURORA, vilanova);
		assertThat(Payee.identityChange(null, aurora)).isEmpty();
		assertThat(Payee.identityChange(null, aurora.markSelf(null))).containsExactlyInAnyOrder(AURORA, vilanova);
	}

	@Test
	void theStampGoesAlongAndDoesNotCountAsWhatThePayeeDecides() {
		Stamp stamp = Stamp.createdAt(Instant.parse("2026-10-01T12:00:00Z"));
		Payee aurora = new Payee(1L, Set.of(AURORA), null, null, false).withStamp(stamp);

		assertThat(aurora.withNickname("Aurora").withDefaultAccount(restaurantes).withId(2L).stamp()).isEqualTo(stamp);
		assertThat(aurora.withIdentifier(MARKETPLACE).markSelf(null).unmarkSelf().stamp()).isEqualTo(stamp);
		assertThat(aurora.withId(2L).decidesTheSameAs(aurora.withStamp(null))).isTrue();
		assertThat(aurora.decidesTheSameAs(aurora.withNickname("Aurora"))).isFalse();
		assertThat(aurora.decidesTheSameAs(aurora.withDefaultAccount(restaurantes))).isFalse();
		assertThat(aurora.decidesTheSameAs(aurora.withIdentifier(MARKETPLACE))).isFalse();
		assertThat(Payee.createFor(AURORA).stamp()).isNull();
	}

	@Test
	void theSameIdentityIsTheSamePayeeWithTheSameSelf() {
		Payee aurora = new Payee(1L, Set.of(AURORA), null, null, false);

		assertThat(Payee.sameIdentity(Optional.of(aurora), Optional.of(aurora.withNickname("Aurora")))).isTrue();
		assertThat(Payee.sameIdentity(Optional.empty(), Optional.empty())).isTrue();
		assertThat(Payee.sameIdentity(Optional.of(aurora), Optional.of(aurora.markSelf(null)))).isFalse();
		assertThat(Payee.sameIdentity(Optional.of(aurora), Optional.of(aurora.withId(2L)))).isFalse();
		assertThat(Payee.sameIdentity(Optional.of(aurora), Optional.empty())).isFalse();
	}

	@Test
	void needsAnIdentifier() {
		assertThatThrownBy(() -> new Payee(1L, Set.of(), null, null, false))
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
	void theDefaultAccountIsACategoryOrAnAccountOfYours() {
		assertThat(Payee.createFor(AURORA).withDefaultAccount(restaurantes).defaultAccountId())
			.isEqualTo(restaurantes.id());
		assertThat(Payee.createFor(AURORA).withDefaultAccount(poupanca).defaultAccountId()).isEqualTo(poupanca.id());
		assertThat(Payee.createFor(AURORA).withDefaultAccount(restaurantes).withDefaultAccount(null).defaultAccountId())
			.isNull();
	}

	@Test
	void suspenseIsNotADefault() {
		assertThatThrownBy(() -> Payee.createFor(AURORA).withDefaultAccount(aClassificar()))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("\"A classificar\" não é uma classificação");
	}

	@Test
	void archivedAccountIsNotADefault() {
		assertThatThrownBy(() -> Payee.createFor(AURORA).withDefaultAccount(restaurantes.archive()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("\"Restaurantes\" está arquivada");
	}

	@Test
	void aPaymentIntermediaryCanHaveADefaultAccount() {
		assertThat(Payee.createFor(MARKETPLACE).withDefaultAccount(restaurantes).defaultAccountId())
			.isEqualTo(restaurantes.id());
	}

	@Test
	void selfWithoutAnAccountGoesToOwnUntrackedAccounts() {
		Payee me = Payee.createFor(AURORA).withDefaultAccount(restaurantes).markSelf(null);

		assertThat(me.self()).isTrue();
		assertThat(me.defaultAccountId()).isNull();
	}

	@Test
	void selfWithAnAccountOfYours() {
		assertThat(Payee.createFor(AURORA).markSelf(poupanca).defaultAccountId()).isEqualTo(poupanca.id());
		assertThat(Payee.createFor(AURORA).markSelf(propriasNaoAcompanhadas()).self()).isTrue();
	}

	@Test
	void selfAccountMustBeAnAccountOfYours() {
		assertThatThrownBy(() -> Payee.createFor(AURORA).markSelf(restaurantes))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A conta de \"sou eu\" tem de ser uma conta sua");
		assertThatThrownBy(() -> Payee.createFor(AURORA).markSelf(null).withDefaultAccount(restaurantes))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A conta de \"sou eu\" tem de ser uma conta sua");
	}

	@Test
	void unmarkingSelfDropsItsAccount() {
		Payee payee = Payee.createFor(AURORA).markSelf(poupanca).unmarkSelf();

		assertThat(payee.self()).isFalse();
		assertThat(payee.defaultAccountId()).isNull();
	}

	@Test
	void mergeKeepsItsOwnSettingsAndFillsTheRest() {
		Payee aurora = new Payee(1L, Set.of(AURORA), null, restaurantes.id(), false);
		Payee other = new Payee(2L, Set.of(PayeeIdentifier.name("AURORAVILANOVA"), PayeeIdentifier.document("123")),
				"Aurora", 99L, false);

		Payee merged = aurora.merge(other);

		assertThat(merged.id()).isEqualTo(1L);
		assertThat(merged.identifiers()).hasSize(3);
		assertThat(merged.nickname()).isEqualTo("Aurora");
		assertThat(merged.defaultAccountId()).isEqualTo(restaurantes.id());
	}

	@Test
	void absorbingAnIntermediaryNameKeepsTheDefaultAccount() {
		Payee aurora = Payee.createFor(AURORA).withDefaultAccount(restaurantes);

		assertThat(aurora.withIdentifier(MARKETPLACE).defaultAccountId()).isEqualTo(restaurantes.id());
		assertThat(aurora.merge(Payee.createFor(MARKETPLACE)).defaultAccountId()).isEqualTo(restaurantes.id());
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
		Payee payee = new Payee(1L, Set.of(PayeeIdentifier.document("123"), AURORA), null, null, false);

		assertThat(payee.label()).isEqualTo("AURORA");
		assertThat(payee.withNickname("Aurora").label()).isEqualTo("Aurora");
		assertThat(new Payee(1L, Set.of(PayeeIdentifier.document("123")), null, null, false).label()).isEqualTo("123");
	}

	@Test
	void aNicknameOfExactlyTheLimitIsAccepted() {
		assertThat(Payee.createFor(AURORA).withNickname("x".repeat(60)).nickname()).hasSize(60);
	}

	@Test
	void markingSelfKeepsTheIdAndNicknameAndChecksTheAccount() {
		Payee payee = new Payee(7L, Set.of(AURORA), "Aurora", null, false);

		Payee self = payee.markSelf(poupanca);

		assertThat(self.id()).isEqualTo(7L);
		assertThat(self.nickname()).isEqualTo("Aurora");
		assertThat(self.self()).isTrue();
		assertThat(self.defaultAccountId()).isEqualTo(poupanca.id());
		assertThatThrownBy(() -> payee.markSelf(restaurantes)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> payee.markSelf(aClassificar())).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void withIdKeepsTheRest() {
		Payee payee = new Payee(null, Set.of(AURORA), "Aurora", restaurantes.id(), false).withId(5L);

		assertThat(payee.id()).isEqualTo(5L);
		assertThat(payee.identifiers()).containsExactly(AURORA);
		assertThat(payee.nickname()).isEqualTo("Aurora");
		assertThat(payee.defaultAccountId()).isEqualTo(restaurantes.id());
	}

	@Test
	void mergeFillsTheAccountFromTheOtherOnlyWhenThisHasNone() {
		Payee noAccount = new Payee(1L, Set.of(AURORA), null, null, false);
		Payee other = new Payee(2L, Set.of(PayeeIdentifier.name("AURORAVILANOVA")), null, restaurantes.id(), false);

		assertThat(noAccount.merge(other).defaultAccountId()).isEqualTo(restaurantes.id());
		assertThat(other.merge(noAccount).defaultAccountId()).isEqualTo(restaurantes.id());
	}

	@Test
	void mergingASelfIntoAPlainPayeeMakesItSelfWithTheOthersAccount() {
		Payee plain = new Payee(1L, Set.of(AURORA), null, restaurantes.id(), false);
		Payee self = new Payee(2L, Set.of(PayeeIdentifier.name("JOAQUIM")), null, poupanca.id(), true);

		Payee merged = plain.merge(self);

		assertThat(merged.self()).isTrue();
		assertThat(merged.defaultAccountId()).isEqualTo(poupanca.id());
		// o "sou eu" absorvendo um comum mantém a própria conta
		Payee reverse = self.merge(plain);
		assertThat(reverse.self()).isTrue();
		assertThat(reverse.defaultAccountId()).isEqualTo(poupanca.id());
	}
}
