package dev.financas.history.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OpenChangeSetTest {

	private static final AggregateKey TX_1 = new AggregateKey("transaction", 1);

	private static final AggregateKey TX_2 = new AggregateKey("transaction", 2);

	private static final AggregateKey ACCOUNT_1 = new AggregateKey("account", 1);

	@Test
	void aNewChangeSetIsEmpty() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION);

		assertThat(changeSet.isEmpty()).isTrue();
		assertThat(changeSet.changes()).isEmpty();
	}

	@Test
	void aChangeEntersTheChangeSet() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION).record(TX_1, "pendente", "Mercado");

		assertThat(changeSet.changes()).containsExactly(new AggregateChange(TX_1, "pendente", "Mercado"));
		assertThat(changeSet.isEmpty()).isFalse();
	}

	@Test
	void savingWithoutChangingIsIgnored() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION).record(TX_1, "Mercado", "Mercado");

		assertThat(changeSet.isEmpty()).isTrue();
	}

	@Test
	void twoSavesOfTheSameAggregateAreOneChangeFromTheFirstBeforeToTheLastAfter() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_2, "pendente", "Lazer")
			.record(TX_1, "Mercado", "Farmácia");

		assertThat(changeSet.changes()).containsExactly(new AggregateChange(TX_1, "pendente", "Farmácia"),
				new AggregateChange(TX_2, "pendente", "Lazer"));
	}

	@Test
	void whatWentBackToWhatItWasLeavesTheChangeSet() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_1, "Mercado", "pendente");

		assertThat(changeSet.isEmpty()).isTrue();
	}

	@Test
	void creatingAndDeletingInTheSameChangeSetLeavesNothing() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.record(TX_1, null, "nova")
			.record(TX_1, "nova", null);

		assertThat(changeSet.isEmpty()).isTrue();
	}

	@Test
	void creationAndDeletionAreChanges() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION).record(TX_1, null, "nova").record(TX_2, "velha", null);

		assertThat(changeSet.changes()).extracting(AggregateChange::isCreation).containsExactly(true, false);
		assertThat(changeSet.changes()).extracting(AggregateChange::isDeletion).containsExactly(false, true);
	}

	@Test
	void theSameIdInAnotherTypeIsAnotherChange() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.ACCOUNTS)
			.record(TX_1, "a", "b")
			.record(ACCOUNT_1, "Mercado", "Supermercado");

		assertThat(changeSet.changes()).hasSize(2);
	}

	@Test
	void theSummaryIsTheLastDescriptionOrTheLabelOfTheCause() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION);

		assertThat(changeSet.summary()).isEqualTo(ChangeCause.TRANSACTION.label());
		assertThat(changeSet.describe("Classificar: Mercado").describe("Classificar: Lazer").summary())
			.isEqualTo("Classificar: Lazer");
	}

	@Test
	void aChangeNeedsABeforeOrAnAfter() {
		assertThatThrownBy(() -> new AggregateChange(TX_1, null, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void anUndoChangeSetKnowsWhichChangeSetItUndoes() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.UNDO).undoing(7);

		assertThat(changeSet.undoes()).isEqualTo(7L);
	}

	@Test
	void theSecondAggregateOfTheChangeSetIsFoundToo() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_2, "pendente", "Lazer")
			.record(TX_2, "Lazer", "Farmácia");

		assertThat(changeSet.changes()).containsExactly(new AggregateChange(TX_1, "pendente", "Mercado"),
				new AggregateChange(TX_2, "pendente", "Farmácia"));
	}

	@Test
	void anAggregateNotYetInTheChangeSetHasNoChange() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION).record(TX_1, "pendente", "Mercado");

		assertThat(changeSet.changeOf(TX_2)).isEmpty();
		assertThat(changeSet.changeOf(ACCOUNT_1)).isEmpty();
	}

	@Test
	void anAggregateInTheChangeSetHasItsFirstBeforeAndLastAfter() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_1, "Mercado", "Farmácia");

		assertThat(changeSet.changeOf(TX_1)).contains(new AggregateChange(TX_1, "pendente", "Farmácia"));
	}

	@Test
	void aDeletionInTheChangeSetIsAChangeWithoutAfter() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION).record(TX_1, "Mercado", null);

		assertThat(changeSet.changeOf(TX_1)).contains(new AggregateChange(TX_1, "Mercado", null));
	}

	@Test
	void anAggregateThatWentBackToWhatItWasHasNoChangeAnymore() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_1, "Mercado", "pendente");

		assertThat(changeSet.changeOf(TX_1)).isEmpty();
	}

	@Test
	void savingWithoutChangingLeavesNoChange() {
		OpenChangeSet changeSet = OpenChangeSet.of(ChangeCause.TRANSACTION).record(TX_1, "Mercado", "Mercado");

		assertThat(changeSet.changeOf(TX_1)).isEmpty();
	}

	@Test
	void anAggregateKeyNeedsATypeAndTheCauseHasALabel() {
		assertThatThrownBy(() -> new AggregateKey(" ", 1)).isInstanceOf(IllegalArgumentException.class);
		assertThat(new AggregateKey("transaction", 1)).isEqualTo(TX_1);
		for (ChangeCause cause : ChangeCause.values()) {
			assertThat(cause.label()).isNotBlank();
		}
		assertThat(OpenChangeSet.of(ChangeCause.TRANSACTION).summary()).isEqualTo(ChangeCause.TRANSACTION.label());
	}
}
