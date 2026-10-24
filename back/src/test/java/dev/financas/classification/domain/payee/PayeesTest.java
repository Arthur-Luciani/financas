package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

class PayeesTest {

	private static final PayeeIdentifier DOC = PayeeIdentifier.document("12345678901");

	private static final CounterpartyAccount CONTA = new CounterpartyAccount("260", "1", "999");

	private final Payee byDocument = new Payee(1L, Set.of(DOC), "Pelo documento", null, false);

	private final Payee byAccount = new Payee(2L, Set.of(PayeeIdentifier.account(CONTA)), "Pela conta", null, false);

	private final Payee byName = new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), "Pelo nome", null,
			false);

	private final Payees payees = new Payees(List.of(byDocument, byAccount, byName));

	@Test
	void resolvesByDocumentThenAccountThenName() {
		assertThat(payees.resolve(new ReportedCounterparty("Beltrano Augusto", "123.456.789-01", null, CONTA)))
			.contains(byDocument);
		assertThat(payees.resolve(new ReportedCounterparty("Beltrano Augusto", "999", null, CONTA))).contains(byAccount);
		assertThat(payees.resolve(new ReportedCounterparty("beltrano augusto", null, null, null))).contains(byName);
		assertThat(payees.resolve(new ReportedCounterparty("Outro", null, null, null))).isEmpty();
		assertThat(payees.resolve(null)).isEmpty();
	}

	@Test
	void theRegisteredOneOrADraftWithTheFreeIdentifiers() {
		assertThat(payees.resolveOrDraft(new ReportedCounterparty("Beltrano Augusto", null, null, null)))
			.contains(byName);
		assertThat(payees.resolveOrDraft(new ReportedCounterparty("Zamp S.A.", "11.222.333/0001-81", null, null)))
			.contains(new Payee(null, Set.of(PayeeIdentifier.document("11222333000181"), PayeeIdentifier.name("ZAMP S A")),
					null, null, false));
		assertThat(payees.resolveOrDraft(new ReportedCounterparty(" ", null, null, null))).isEmpty();
		assertThat(payees.resolveOrDraft(null)).isEmpty();
	}

	@Test
	void anIdentifierBelongsToOnePayeeOnly() {
		Payee other = new Payee(4L, Set.of(DOC), null, null, false);

		assertThatThrownBy(() -> new Payees(List.of(byDocument, other)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("O identificador 12345678901 está em dois favorecidos");
	}

	@Test
	void knowsWhoOwnsAnIdentifier() {
		assertThat(payees.owner(DOC)).contains(byDocument);
		assertThat(payees.owner(PayeeIdentifier.name("NINGUEM"))).isEmpty();
		assertThat(payees.byId(2L)).contains(byAccount);
		assertThat(payees.byId(null)).isEmpty();
	}

	@Test
	void anIdentifierThatIsTakenIsRefused() {
		assertThatThrownBy(() -> payees.requireAvailable(DOC, 3L))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("12345678901 já é de \"Pelo documento\"");
		payees.requireAvailable(DOC, 1L);
		payees.requireAvailable(PayeeIdentifier.name("NINGUEM"), null);
	}

	@Test
	void withAndWithoutAPayee() {
		Payee renamed = byName.withNickname("Beltrano");

		assertThat(payees.with(renamed).byId(3L)).contains(renamed);
		assertThat(payees.without(3L).all()).containsExactly(byDocument, byAccount);
	}

	@Test
	void withReplacesThePayeeOfTheSameIdAndAddsOneWithoutId() {
		Payee renamed = byName.withNickname("Outro nome");
		Payee brandNew = Payee.createFor(PayeeIdentifier.name("NOVO LUGAR"));

		assertThat(payees.with(renamed).all()).containsExactlyInAnyOrder(byDocument, byAccount, renamed);
		assertThat(payees.with(brandNew).all()).containsExactlyInAnyOrder(byDocument, byAccount, byName, brandNew);
		assertThat(payees.with(brandNew).with(Payee.createFor(PayeeIdentifier.name("OUTRO LUGAR"))).all())
			.hasSize(5);
	}
}
