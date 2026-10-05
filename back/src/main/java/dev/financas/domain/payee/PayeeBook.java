package dev.financas.domain.payee;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.financas.domain.transaction.Transaction;

/**
 * Os favorecidos cadastrados, indexados pelos nomes do extrato: acha o cadastro de uma
 * transacao. Um retrato imutavel, montado uma vez por operacao (o volume de um usuario e
 * pequeno). O nome e a categoria que o cadastro da saem do {@code domain.rule.Classifier}.
 */
public final class PayeeBook {

	private static final PayeeBook EMPTY = new PayeeBook(List.of());

	private final List<Payee> payees;
	private final Map<String, Payee> byKey = new HashMap<>();

	private PayeeBook(Collection<Payee> payees) {
		this.payees = List.copyOf(payees);
		for (Payee payee : this.payees) {
			payee.aliases().forEach(key -> byKey.put(key, payee));
		}
	}

	public static PayeeBook of(Collection<Payee> payees) {
		return new PayeeBook(payees);
	}

	public static PayeeBook empty() {
		return EMPTY;
	}

	public List<Payee> all() {
		return payees;
	}

	public Optional<Payee> byKey(String key) {
		return key == null ? Optional.empty() : Optional.ofNullable(byKey.get(key));
	}

	/** O favorecido com este id; vazio se nulo ou se ele nao existe mais. */
	public Optional<Payee> byId(Long id) {
		return id == null ? Optional.empty() : payees.stream().filter(p -> id.equals(p.id())).findFirst();
	}

	public Optional<Payee> of(Transaction transaction) {
		return byKey(transaction.counterpartyKey());
	}
}
