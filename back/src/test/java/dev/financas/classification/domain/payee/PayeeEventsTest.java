package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.history.domain.DomainEvent;

class PayeeEventsTest {

	private static final String CNPJ = "11222333000181";

	private static final PayeeIdentifier DOCUMENT = PayeeIdentifier.document(CNPJ);

	@Test
	void createForWithACnpjRaisesOneEvent() {
		assertThat(Payee.createFor(DOCUMENT).events()).containsExactly(new PayeeDocumentAdded(null, CNPJ));
	}

	@Test
	void createForWithACpfOrANameRaisesNothing() {
		assertThat(Payee.createFor(PayeeIdentifier.document("12345678909")).events()).isEmpty();
		assertThat(Payee.createFor(PayeeIdentifier.name("Maria")).events()).isEmpty();
	}

	@Test
	void withIdentifierRaisesForANewCnpjButNotForOneItAlreadyHad() {
		Payee name = Payee.createFor(PayeeIdentifier.name("Empresa"));

		Payee withCnpj = name.withIdentifier(DOCUMENT);

		assertThat(withCnpj.events()).containsExactly(new PayeeDocumentAdded(null, CNPJ));
		assertThat(withCnpj.withIdentifier(DOCUMENT).events()).hasSize(1);
		assertThat(new Payee(5L, Set.of(DOCUMENT), null).withIdentifier(DOCUMENT).events()).isEmpty();
	}

	@Test
	void mergeRaisesForTheCnpjsTheOtherBrought() {
		Payee kept = new Payee(1L, Set.of(PayeeIdentifier.name("Matriz")), null);
		Payee other = new Payee(2L, Set.of(DOCUMENT), null);

		assertThat(kept.merge(other).events()).containsExactly(new PayeeDocumentAdded(null, CNPJ));
		assertThat(other.merge(kept).events()).isEmpty();
	}

	@Test
	void theEventCarriesTheIdOnceTheAggregateHasOne() {
		DomainEvent event = new PayeeDocumentAdded(null, CNPJ).withAggregateId(9);

		assertThat(event).isEqualTo(new PayeeDocumentAdded(9L, CNPJ));
	}

	@Test
	void equalsIgnoresTheEvents() {
		Payee withEvent = Payee.createFor(DOCUMENT);
		Payee withoutEvent = new Payee(null, Set.of(DOCUMENT), null);

		assertThat(withEvent).isEqualTo(withoutEvent).hasSameHashCodeAs(withoutEvent);
		assertThat(withEvent.events()).isNotEqualTo(List.of());
	}
}
