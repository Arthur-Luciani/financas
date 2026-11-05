package dev.financas.classification.domain.payee;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * Os favorecidos cadastrados, indexados pelos identificadores: acha o favorecido de uma contraparte
 * informada (documento, depois conta, depois nome). Cada identificador pertence a no máximo um
 * favorecido. Um retrato imutável, montado uma vez por operação (o volume de um usuário é pequeno).
 */
public final class Payees {

	private final List<Payee> all;

	private final Map<PayeeIdentifier, Payee> byIdentifier = new HashMap<>();

	public Payees(Collection<Payee> payees) {
		this.all = List.copyOf(payees);
		for (Payee payee : all) {
			for (PayeeIdentifier identifier : payee.identifiers()) {
				if (byIdentifier.put(identifier, payee) != null) {
					throw new IllegalArgumentException(
							"O identificador " + identifier.value() + " está em dois favorecidos");
				}
			}
		}
	}

	public static Payees none() {
		return new Payees(List.of());
	}

	public List<Payee> all() {
		return all;
	}

	/** O favorecido da contraparte: pelo documento, senão pela conta, senão pelo nome. */
	public Optional<Payee> resolve(ReportedCounterparty reported) {
		for (PayeeIdentifier identifier : PayeeIdentifier.of(reported)) {
			Payee payee = byIdentifier.get(identifier);
			if (payee != null) {
				return Optional.of(payee);
			}
		}
		return Optional.empty();
	}

	/**
	 * O favorecido da contraparte ou, sem cadastro, o rascunho dele (sem id) com os identificadores dela, como o
	 * cadastro o criaria; vazio se ela não tem identificador.
	 */
	public Optional<Payee> resolveOrDraft(ReportedCounterparty reported) {
		Optional<Payee> existing = resolve(reported);
		if (existing.isPresent()) {
			return existing;
		}
		// nenhum identificador dela tem dono: o rascunho fica com todos
		List<PayeeIdentifier> identifiers = PayeeIdentifier.of(reported);
		return identifiers.isEmpty() ? Optional.empty()
				: Optional.of(new Payee(null, new TreeSet<>(identifiers), null, null));
	}

	/** O favorecido que tem o identificador. */
	public Optional<Payee> owner(PayeeIdentifier identifier) {
		return Optional.ofNullable(byIdentifier.get(identifier));
	}

	/** O favorecido com este id; vazio se nulo ou se ele não existe mais. */
	public Optional<Payee> byId(Long id) {
		return id == null ? Optional.empty() : all.stream().filter(payee -> id.equals(payee.id())).findFirst();
	}

	/**
	 * Garante que o identificador está livre (ou já é de {@code payeeId}).
	 *
	 * @throws IllegalStateException se ele é de outro favorecido
	 */
	public void requireAvailable(PayeeIdentifier identifier, Long payeeId) {
		Payee owner = byIdentifier.get(identifier);
		if (owner != null && !Objects.equals(owner.id(), payeeId)) {
			throw new IllegalStateException(identifier.value() + " já é de \"" + owner.label() + "\"");
		}
	}

	/** O cadastro com o favorecido trocado (ou acrescentado, se ainda não está). */
	public Payees with(Payee changed) {
		List<Payee> next = new ArrayList<>(all);
		next.removeIf(payee -> payee.id() != null && payee.id().equals(changed.id()));
		next.add(changed);
		return new Payees(next);
	}

	public Payees without(long id) {
		return new Payees(all.stream().filter(payee -> !Objects.equals(payee.id(), id)).toList());
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof Payees that && all.equals(that.all);
	}

	@Override
	public int hashCode() {
		return all.hashCode();
	}
}
