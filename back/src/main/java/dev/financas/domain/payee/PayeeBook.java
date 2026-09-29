package dev.financas.domain.payee;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.financas.domain.transaction.Transaction;

/**
 * Os favorecidos cadastrados, indexados pelos nomes do extrato: acha o cadastro de uma
 * transacao e resolve o nome que a tela mostra. Um retrato imutavel, montado uma vez por
 * operacao (o volume de um usuario e pequeno).
 */
public final class PayeeBook {

	/** De onde veio o nome mostrado. */
	public enum NameSource {
		/** o usuario deu nome a esta transacao */
		MANUAL,
		/** o apelido do favorecido */
		NICKNAME,
		/** o que o extrato diz */
		ORIGINAL
	}

	/**
	 * O nome da transacao na tela.
	 *
	 * @param name      o nome mostrado
	 * @param payeeName o nome sem o dado pelo usuario: o apelido ou, sem ele, o do extrato
	 * @param source    de onde veio {@code name}
	 */
	public record Name(String name, String payeeName, NameSource source) {
	}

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

	public Optional<Payee> of(Transaction transaction) {
		return byKey(transaction.counterpartyKey());
	}

	/** Nome mostrado: o dado pelo usuario, o apelido do favorecido ou o que o extrato diz. */
	public Name nameOf(Transaction transaction) {
		String nickname = of(transaction).map(Payee::nickname).orElse(null);
		String payeeName = nickname != null ? nickname : transaction.originalName();
		if (transaction.title() != null) {
			return new Name(transaction.title(), payeeName, NameSource.MANUAL);
		}
		return new Name(payeeName, payeeName, nickname != null ? NameSource.NICKNAME : NameSource.ORIGINAL);
	}
}
