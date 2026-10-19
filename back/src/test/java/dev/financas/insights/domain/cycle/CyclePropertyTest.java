package dev.financas.insights.domain.cycle;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/** Os números do ciclo sempre fecham (ADR-0027, item 1), seja qual for o que chegou e o que a pessoa fez. */
class CyclePropertyTest {

	private static final Account CORRENTE = umaCorrente();

	private static final Account MERCADO = umaCategoria("Mercado");

	/**
	 * Cada transação que chegou: 0 = classificada sozinho, 1 = ficou e continua pendente, 2 = ficou e a
	 * pessoa classificou, 3 = ficou e foi juntada em outra.
	 */
	@Property
	void arrivedIsClassifiedPlusLeftAndMissingIsAtMostLeft(@ForAll @Size(max = 30) List<@IntRange(max = 3) Integer> fates) {
		List<AggregateChange> changes = new ArrayList<>();
		Map<Long, Transaction> now = new HashMap<>();
		for (int fate : fates) {
			Transaction pending = umaPendente(CORRENTE, "-10.00");
			Transaction arrived = fate == 0 ? pending.classify(MERCADO, ClassificationSource.AUTO) : pending;
			changes.add(new AggregateChange(new AggregateKey("transaction", arrived.id()), null, arrived));
			if (fate != 3) {
				now.put(arrived.id(), fate == 2 ? arrived.classify(MERCADO, ClassificationSource.MANUAL) : arrived);
			}
		}
		ChangeBatch batch = new ChangeBatch(1, Instant.EPOCH, ChangeCause.SYNC, "Sincronização", null, null, changes);

		Cycle cycle = Cycle.of(batch, id -> Optional.ofNullable(now.get(id)), null);

		assertThat(cycle.arrived()).isEqualTo(fates.size()).isEqualTo(cycle.classified() + cycle.leftForYou());
		assertThat(cycle.missing()).isBetween(0, cycle.leftForYou())
			.isEqualTo((int) fates.stream().filter(f -> f == 1).count());
		assertThat(cycle.state() == Cycle.State.PENDING).isEqualTo(cycle.missing() > 0);
	}
}
