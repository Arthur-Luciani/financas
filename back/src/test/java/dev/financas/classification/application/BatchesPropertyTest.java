package dev.financas.classification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.Fatos;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Passar por todas em lotes (#558, etapa 5; ADR-0052, item 6): para qualquer tamanho de lote, inclusive 1, cada
 * transação é visitada uma vez, na ordem do id, e nenhum lote passa do tamanho. O lote incompleto é o último: não se
 * pede outro depois dele (#565, etapa 2).
 */
class BatchesPropertyTest {

	private static final Plano PLANO = new Plano();

	@Property(tries = 100)
	void everyTransactionIsVisitedOnceInIdOrderForAnyBatchSize(@ForAll @IntRange(min = 1, max = 25) int batch,
			@ForAll @Size(max = 60) List<@IntRange(min = 1, max = 500) Integer> ids) {
		List<Transaction> all = ids.stream()
			.distinct()
			.sorted()
			.map(id -> Fatos.pix(PLANO.corrente, "-1.00", "Primor").withId((long) id))
			.toList();
		List<Long> seen = new ArrayList<>();
		List<Integer> sizes = new ArrayList<>();

		Reclassifier.inBatches((after, limit) -> all.stream().filter(tx -> tx.id() > after).limit(limit).toList(), batch,
				lot -> {
					sizes.add(lot.size());
					lot.forEach(tx -> seen.add(tx.id()));
				});

		assertThat(seen).isEqualTo(all.stream().map(Transaction::id).toList());
		assertThat(sizes).allSatisfy(size -> assertThat(size).isBetween(1, batch));
	}

	@Property(tries = 100)
	void aShortBatchIsTheLastOneAsked(@ForAll @IntRange(min = 1, max = 25) int batch,
			@ForAll @IntRange(min = 0, max = 80) int count) {
		List<Transaction> all = new ArrayList<>();
		for (long id = 1; id <= count; id++) {
			all.add(Fatos.pix(PLANO.corrente, "-1.00", "Primor").withId(id));
		}
		List<Long> asked = new ArrayList<>();

		Reclassifier.inBatches((after, limit) -> {
			asked.add(after);
			return all.stream().filter(tx -> tx.id() > after).limit(limit).toList();
		}, batch, lot -> {
		});

		// menos que um lote: uma leitura; um lote certo: ele e a vazia que diz que acabou; mais: até o incompleto
		assertThat(asked).hasSize(count / batch + 1);
	}

	@Property(tries = 5)
	void aBatchWithoutTransactionsIsRefused(@ForAll @IntRange(min = -5, max = 0) int batch) {
		assertThatThrownBy(() -> Reclassifier.inBatches((after, limit) -> List.of(), batch, lot -> {
		})).isInstanceOf(IllegalArgumentException.class);
	}
}
