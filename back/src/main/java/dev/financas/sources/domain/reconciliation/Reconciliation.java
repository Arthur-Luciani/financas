package dev.financas.sources.domain.reconciliation;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.sources.domain.reconciliation.Outcome.Created;
import dev.financas.sources.domain.reconciliation.Outcome.Removed;
import dev.financas.sources.domain.reconciliation.Outcome.Revised;
import dev.financas.sources.domain.reconciliation.Outcome.Unchanged;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * A conciliação de uma conta (ADR-0014, item 8): para cada transação que a fonte entregou, decide se
 * é lançamento novo, revisão de um conhecido ou o mesmo de antes; e marca como removido o conhecido
 * que, dentro da janela consultada, não veio mais (sem webhook, a ausência é o único aviso).
 *
 * O casamento, em ordem:
 * <ol>
 * <li>pelo id da fonte;</li>
 * <li>pelo id da instituição ({@code providerId});</li>
 * <li>o pendente que sumiu, com a transação nova mais parecida: mesma direção, valor até 1% ou
 * R$ 1 de diferença (o que for maior), data até {@value #MAX_DAYS} dias de distância e contraparte
 * que não contradiz (documento, senão nome). É o pendente que a fonte recriou efetivado com outro
 * id: a classificação feita nele sobrevive (ADR-0014, item 10).</li>
 * </ol>
 *
 * Função pura: aplicar o resultado e conciliar de novo com a mesma entrada não muda nada.
 */
public final class Reconciliation {

	static final int MAX_DAYS = 5;

	private static final BigDecimal MIN_TOLERANCE = new BigDecimal("1.00");

	private static final BigDecimal RELATIVE_TOLERANCE = new BigDecimal("0.01");

	private Reconciliation() {
	}

	/**
	 * Concilia o que a fonte entregou com os lançamentos já vinculados.
	 *
	 * @param known   os lançamentos da conta já vinculados a registros desta conexão
	 * @param arrived o que a fonte entregou para a conta, na janela
	 * @param window  o intervalo consultado: só o que está nele pode ter sumido
	 */
	public static ReconciliationPlan reconcile(Collection<LinkedFact> known, List<SourceTransaction> arrived,
			DateRange window) {
		Map<String, LinkedFact> byExternalId = new HashMap<>();
		Map<String, LinkedFact> byProviderId = new HashMap<>();
		for (LinkedFact fact : known) {
			fact.externalIds().forEach(id -> byExternalId.putIfAbsent(id, fact));
			fact.providerIds().forEach(id -> byProviderId.putIfAbsent(id, fact));
		}
		Outcome[] outcomes = new Outcome[arrived.size()];
		Set<Long> matched = new HashSet<>();
		for (int i = 0; i < arrived.size(); i++) {
			LinkedFact fact = byExternalId.get(arrived.get(i).externalId());
			if (fact != null && matched.add(fact.entryId())) {
				outcomes[i] = matchedOutcome(fact, arrived.get(i));
			}
		}
		for (int i = 0; i < arrived.size(); i++) {
			String providerId = arrived.get(i).providerId();
			LinkedFact fact = providerId == null ? null : byProviderId.get(providerId);
			if (outcomes[i] == null && fact != null && matched.add(fact.entryId())) {
				outcomes[i] = matchedOutcome(fact, arrived.get(i));
			}
		}
		List<LinkedFact> gone = new ArrayList<>(known.stream()
			.filter(fact -> !matched.contains(fact.entryId()))
			.filter(fact -> fact.entry().status() != EntryStatus.REMOVED)
			.filter(fact -> within(window, fact.entry()))
			.toList());
		for (int i = 0; i < arrived.size(); i++) {
			if (outcomes[i] == null) {
				SourceTransaction tx = arrived.get(i);
				Optional<LinkedFact> pending = closestPending(gone, tx);
				pending.ifPresent(gone::remove);
				outcomes[i] = pending.map(fact -> matchedOutcome(fact, tx)).orElse(new Created(tx));
			}
		}
		List<Outcome> all = new ArrayList<>(List.of(outcomes));
		gone.forEach(fact -> all.add(new Removed(fact.entryId(), fact.joined())));
		return new ReconciliationPlan(all);
	}

	private static Outcome matchedOutcome(LinkedFact fact, SourceTransaction tx) {
		return tx.sameFactAs(fact.entry()) ? new Unchanged(fact.entryId(), tx) : new Revised(fact.entryId(), tx);
	}

	private static boolean within(DateRange window, Entry entry) {
		return !entry.postedOn().isBefore(window.from()) && !entry.postedOn().isAfter(window.to());
	}

	private static Optional<LinkedFact> closestPending(List<LinkedFact> gone, SourceTransaction tx) {
		return gone.stream()
			.filter(fact -> fact.entry().status() == EntryStatus.PENDING)
			.filter(fact -> looksLike(fact.entry(), tx))
			.min(Comparator.<LinkedFact>comparingLong(fact -> days(fact.entry(), tx))
				.thenComparing(fact -> fact.entry().amount().subtract(tx.amount()).abs()));
	}

	private static boolean looksLike(Entry entry, SourceTransaction tx) {
		if (entry.amount().signum() != tx.amount().signum() || days(entry, tx) > MAX_DAYS) {
			return false;
		}
		BigDecimal tolerance = entry.amount().abs().multiply(RELATIVE_TOLERANCE).max(MIN_TOLERANCE);
		return entry.amount().subtract(tx.amount()).abs().compareTo(tolerance) <= 0
				&& compatible(entry.counterparty(), tx.counterparty());
	}

	private static long days(Entry entry, SourceTransaction tx) {
		return Math.abs(ChronoUnit.DAYS.between(entry.postedOn(), tx.date()));
	}

	/** A contraparte não se contradiz: documentos iguais, senão nomes iguais; o que falta não conta. */
	private static boolean compatible(ReportedCounterparty a, ReportedCounterparty b) {
		if (a == null || b == null) {
			return true;
		}
		if (a.document() != null && b.document() != null) {
			return digits(a.document()).equals(digits(b.document()));
		}
		if (a.name() != null && b.name() != null) {
			return key(a.name()).equals(key(b.name()));
		}
		return true;
	}

	private static String digits(String document) {
		return document.replaceAll("\\D", "");
	}

	/** Maiúsculas, sem acento e com a pontuação e os espaços colapsados. */
	private static String key(String name) {
		String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		return plain.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ").strip();
	}
}
