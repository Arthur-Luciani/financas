package dev.financas.history.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OpenBatchTest {

	private static final AggregateKey TX_1 = new AggregateKey("transaction", 1);

	private static final AggregateKey TX_2 = new AggregateKey("transaction", 2);

	private static final AggregateKey ACCOUNT_1 = new AggregateKey("account", 1);

	@Test
	void aNewBatchIsEmpty() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION);

		assertThat(batch.isEmpty()).isTrue();
		assertThat(batch.changes()).isEmpty();
	}

	@Test
	void aChangeEntersTheBatch() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION).record(TX_1, "pendente", "Mercado");

		assertThat(batch.changes()).containsExactly(new AggregateChange(TX_1, "pendente", "Mercado"));
		assertThat(batch.isEmpty()).isFalse();
	}

	@Test
	void savingWithoutChangingIsIgnored() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION).record(TX_1, "Mercado", "Mercado");

		assertThat(batch.isEmpty()).isTrue();
	}

	@Test
	void twoSavesOfTheSameAggregateAreOneChangeFromTheFirstBeforeToTheLastAfter() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_2, "pendente", "Lazer")
			.record(TX_1, "Mercado", "Farmácia");

		assertThat(batch.changes()).containsExactly(new AggregateChange(TX_1, "pendente", "Farmácia"),
				new AggregateChange(TX_2, "pendente", "Lazer"));
	}

	@Test
	void whatWentBackToWhatItWasLeavesTheBatch() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_1, "Mercado", "pendente");

		assertThat(batch.isEmpty()).isTrue();
	}

	@Test
	void creatingAndDeletingInTheSameBatchLeavesNothing() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION)
			.record(TX_1, null, "nova")
			.record(TX_1, "nova", null);

		assertThat(batch.isEmpty()).isTrue();
	}

	@Test
	void creationAndDeletionAreChanges() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION).record(TX_1, null, "nova").record(TX_2, "velha", null);

		assertThat(batch.changes()).extracting(AggregateChange::isCreation).containsExactly(true, false);
		assertThat(batch.changes()).extracting(AggregateChange::isDeletion).containsExactly(false, true);
	}

	@Test
	void theSameIdInAnotherTypeIsAnotherChange() {
		OpenBatch batch = OpenBatch.of(ChangeCause.ACCOUNTS)
			.record(TX_1, "a", "b")
			.record(ACCOUNT_1, "Mercado", "Supermercado");

		assertThat(batch.changes()).hasSize(2);
	}

	@Test
	void theSummaryIsTheLastDescriptionOrTheLabelOfTheCause() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION);

		assertThat(batch.summary()).isEqualTo(ChangeCause.TRANSACTION.label());
		assertThat(batch.describe("Classificar: Mercado").describe("Classificar: Lazer").summary())
			.isEqualTo("Classificar: Lazer");
	}

	@Test
	void aChangeNeedsABeforeOrAnAfter() {
		assertThatThrownBy(() -> new AggregateChange(TX_1, null, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void anUndoBatchKnowsWhichBatchItUndoes() {
		OpenBatch batch = OpenBatch.of(ChangeCause.UNDO).undoing(7);

		assertThat(batch.undoes()).isEqualTo(7L);
	}

	@Test
	void theSecondAggregateOfTheBatchIsFoundToo() {
		OpenBatch batch = OpenBatch.of(ChangeCause.TRANSACTION)
			.record(TX_1, "pendente", "Mercado")
			.record(TX_2, "pendente", "Lazer")
			.record(TX_2, "Lazer", "Farmácia");

		assertThat(batch.changes()).containsExactly(new AggregateChange(TX_1, "pendente", "Mercado"),
				new AggregateChange(TX_2, "pendente", "Farmácia"));
	}

	@Test
	void anAggregateKeyNeedsATypeAndTheCauseHasALabel() {
		assertThatThrownBy(() -> new AggregateKey(" ", 1)).isInstanceOf(IllegalArgumentException.class);
		assertThat(new AggregateKey("transaction", 1)).isEqualTo(TX_1);
		for (ChangeCause cause : ChangeCause.values()) {
			assertThat(cause.label()).isNotBlank();
		}
		assertThat(OpenBatch.of(ChangeCause.TRANSACTION).summary()).isEqualTo(ChangeCause.TRANSACTION.label());
	}
}
