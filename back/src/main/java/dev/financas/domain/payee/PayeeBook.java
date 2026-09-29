package dev.financas.domain.payee;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.financas.domain.transaction.Counterparty;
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
		/** a regra com condicao do favorecido que casou */
		RULE,
		/** o apelido do favorecido */
		NICKNAME,
		/** o que o extrato diz */
		ORIGINAL
	}

	/**
	 * O nome da transacao na tela.
	 *
	 * @param name      o nome mostrado
	 * @param payeeName o nome do favorecido: o apelido ou o do extrato (e a ele que "sempre
	 *                  para" e "lembrar" se referem)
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

	/**
	 * Nome mostrado: o dado pelo usuario, o da regra do favorecido que casar, o apelido ou o
	 * que o extrato diz.
	 */
	public Name nameOf(Transaction transaction) {
		Optional<Payee> payee = of(transaction);
		String fromRule = payee.flatMap(p -> p.ruleFor(transaction)).map(PayeeRule::title).orElse(null);
		String nickname = payee.map(Payee::nickname).orElse(null);
		NameSource source = fromRule != null ? NameSource.RULE
				: nickname != null ? NameSource.NICKNAME : NameSource.ORIGINAL;
		String payeeName = nickname != null ? nickname : transaction.originalName();
		if (transaction.title() != null) {
			return new Name(transaction.title(), payeeName, NameSource.MANUAL);
		}
		return new Name(fromRule != null ? fromRule : payeeName, payeeName, source);
	}

	/**
	 * Identidade para agrupar o que se repete (recorrentes): a regra que da nome
	 * ({@code payee:3:FUTEBOL}), o favorecido cadastrado ({@code payee:3}) ou a chave do
	 * extrato ({@code key:ZAMP S A}). Assim o churrasco nao entra no futebol. Nula sem
	 * favorecido.
	 */
	public String groupKeyOf(Transaction transaction) {
		String key = transaction.counterpartyKey();
		if (key == null) {
			return null;
		}
		Payee payee = byKey.get(key);
		if (payee == null) {
			return "key:" + key;
		}
		String title = payee.ruleFor(transaction).map(PayeeRule::title).orElse(null);
		return title != null ? "payee:" + payee.id() + ":" + Counterparty.key(title) : "payee:" + payee.id();
	}

	/** A transacao cai numa regra do favorecido que da nome? */
	public boolean hasNamingRule(Transaction transaction) {
		return of(transaction).flatMap(p -> p.ruleFor(transaction)).map(PayeeRule::title).isPresent();
	}
}
