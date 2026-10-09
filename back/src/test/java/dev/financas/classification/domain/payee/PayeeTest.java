package dev.financas.classification.domain.payee;

import static dev.financas.ledger.domain.Contas.aClassificar;
import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;

class PayeeTest {

	private final Account restaurantes = umaCategoria("Restaurantes");

	private final Account poupanca = umaPoupanca();

	private static final PayeeIdentifier NORDEN = PayeeIdentifier.name("NORDEN");

	private static final PayeeIdentifier MARKETPLACE = PayeeIdentifier.name("PIX MARKETPLACE");

	@Test
	void aNewPayeeHasOnlyTheIdentifierItWasCreatedFor() {
		Payee payee = Payee.createFor(NORDEN);

		assertThat(payee.id()).isNull();
		assertThat(payee.identifiers()).containsExactly(NORDEN);
		assertThat(payee.nickname()).isNull();
		assertThat(payee.defaultAccountId()).isNull();
		assertThat(payee.self()).isFalse();
	}

	@Test
	void needsAnIdentifier() {
		assertThatThrownBy(() -> new Payee(1L, Set.of(), null, null, false))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Favorecido precisa de pelo menos um identificador");
	}

	@Test
	void nicknameIsTrimmedAndLimited() {
		assertThat(Payee.createFor(NORDEN).withNickname("  Norden ").nickname()).isEqualTo("Norden");
		assertThat(Payee.createFor(NORDEN).withNickname(" ").nickname()).isNull();
		assertThatThrownBy(() -> Payee.createFor(NORDEN).withNickname("x".repeat(61)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theDefaultAccountIsACategoryOrAnAccountOfYours() {
		assertThat(Payee.createFor(NORDEN).withDefaultAccount(restaurantes).defaultAccountId())
			.isEqualTo(restaurantes.id());
		assertThat(Payee.createFor(NORDEN).withDefaultAccount(poupanca).defaultAccountId()).isEqualTo(poupanca.id());
		assertThat(Payee.createFor(NORDEN).withDefaultAccount(restaurantes).withDefaultAccount(null).defaultAccountId())
			.isNull();
	}

	@Test
	void suspenseIsNotADefault() {
		assertThatThrownBy(() -> Payee.createFor(NORDEN).withDefaultAccount(aClassificar()))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("\"A classificar\" não é uma classificação");
	}

	@Test
	void archivedAccountIsNotADefault() {
		assertThatThrownBy(() -> Payee.createFor(NORDEN).withDefaultAccount(restaurantes.archive()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("\"Restaurantes\" está arquivada");
	}

	@Test
	void genericPayeeCannotHaveADefaultAccount() {
		assertThatThrownBy(() -> Payee.createFor(MARKETPLACE).withDefaultAccount(restaurantes))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Favorecido genérico agrega compras diferentes: não dá para ter conta padrão");
	}

	@Test
	void selfWithoutAnAccountGoesToOwnUntrackedAccounts() {
		Payee me = Payee.createFor(NORDEN).withDefaultAccount(restaurantes).markSelf(null);

		assertThat(me.self()).isTrue();
		assertThat(me.defaultAccountId()).isNull();
	}

	@Test
	void selfWithAnAccountOfYours() {
		assertThat(Payee.createFor(NORDEN).markSelf(poupanca).defaultAccountId()).isEqualTo(poupanca.id());
		assertThat(Payee.createFor(NORDEN).markSelf(propriasNaoAcompanhadas()).self()).isTrue();
	}

	@Test
	void selfAccountMustBeAnAccountOfYours() {
		assertThatThrownBy(() -> Payee.createFor(NORDEN).markSelf(restaurantes))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A conta de \"sou eu\" tem de ser uma conta sua");
		assertThatThrownBy(() -> Payee.createFor(NORDEN).markSelf(null).withDefaultAccount(restaurantes))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A conta de \"sou eu\" tem de ser uma conta sua");
	}

	@Test
	void unmarkingSelfDropsItsAccount() {
		Payee payee = Payee.createFor(NORDEN).markSelf(poupanca).unmarkSelf();

		assertThat(payee.self()).isFalse();
		assertThat(payee.defaultAccountId()).isNull();
	}

	@Test
	void genericCanBeSelf() {
		assertThat(Payee.createFor(MARKETPLACE).markSelf(null).self()).isTrue();
	}

	@Test
	void mergeKeepsItsOwnSettingsAndFillsTheRest() {
		Payee norden = new Payee(1L, Set.of(NORDEN), null, restaurantes.id(), false);
		Payee other = new Payee(2L, Set.of(PayeeIdentifier.name("NORDENBLUMENAU"), PayeeIdentifier.document("123")),
				"Norden", 99L, false);

		Payee merged = norden.merge(other);

		assertThat(merged.id()).isEqualTo(1L);
		assertThat(merged.identifiers()).hasSize(3);
		assertThat(merged.nickname()).isEqualTo("Norden");
		assertThat(merged.defaultAccountId()).isEqualTo(restaurantes.id());
	}

	@Test
	void absorbingAGenericNameDropsTheDefaultAccount() {
		Payee norden = Payee.createFor(NORDEN).withDefaultAccount(restaurantes);

		assertThat(norden.withIdentifier(MARKETPLACE).defaultAccountId()).isNull();
		assertThat(norden.merge(Payee.createFor(MARKETPLACE)).defaultAccountId()).isNull();
	}

	@Test
	void selfKeepsItsAccountEvenIfGeneric() {
		Payee me = Payee.createFor(NORDEN).markSelf(poupanca);
		assertThat(me.withIdentifier(MARKETPLACE).defaultAccountId()).isEqualTo(poupanca.id());
	}

	@Test
	void separatesAnIdentifierButNotTheOnlyOne() {
		Payee payee = Payee.createFor(NORDEN).withIdentifier(PayeeIdentifier.name("NORDENBLUMENAU"));

		assertThat(payee.withoutIdentifier(NORDEN).identifiers()).containsExactly(PayeeIdentifier.name("NORDENBLUMENAU"));
		assertThatThrownBy(() -> Payee.createFor(NORDEN).withoutIdentifier(NORDEN))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Este é o único identificador do favorecido");
		assertThatThrownBy(() -> payee.withoutIdentifier(MARKETPLACE)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theNameShownIsTheNicknameOrTheFirstName() {
		Payee payee = new Payee(1L, Set.of(PayeeIdentifier.document("123"), NORDEN), null, null, false);

		assertThat(payee.label()).isEqualTo("NORDEN");
		assertThat(payee.withNickname("Norden").label()).isEqualTo("Norden");
		assertThat(new Payee(1L, Set.of(PayeeIdentifier.document("123")), null, null, false).label()).isEqualTo("123");
	}
}
