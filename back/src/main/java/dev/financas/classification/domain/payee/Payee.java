package dev.financas.classification.domain.payee;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import dev.financas.classification.domain.Stamp;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Um favorecido (ADR-0008, ADR-0014, item 7): os identificadores com que ele aparece nas fontes
 * (documento, conta, nomes) e um apelido. A conta para onde ele vai não é dele: é uma regra que tem o
 * favorecido como condição (ADR-0036, {@code PayeeRules}). Nasce quando o usuário configura algo.
 *
 * @param id    nulo enquanto não gravado
 * @param stamp quando foi criado e mudado; nulo antes de gravar e nos de antes das datas
 */
public record Payee(Long id, SortedSet<PayeeIdentifier> identifiers, String nickname, Stamp stamp) {

	/** O mesmo tamanho do nome da transação. */
	public static final int MAX_NICKNAME_LENGTH = Transaction.MAX_TITLE_LENGTH;

	public Payee {
		identifiers = Collections.unmodifiableSortedSet(new TreeSet<>(identifiers));
		if (identifiers.isEmpty()) {
			throw new IllegalArgumentException("Favorecido precisa de pelo menos um identificador");
		}
		nickname = nickname == null || nickname.isBlank() ? null : nickname.strip();
		if (nickname != null && nickname.length() > MAX_NICKNAME_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + MAX_NICKNAME_LENGTH + " caracteres");
		}
	}

	/** Sem carimbo. */
	public Payee(Long id, Set<PayeeIdentifier> identifiers, String nickname) {
		this(id, new TreeSet<>(identifiers), nickname, null);
	}

	/** Um favorecido novo, só com o identificador. */
	public static Payee createFor(PayeeIdentifier identifier) {
		return new Payee(null, Set.of(Objects.requireNonNull(identifier, "identifier must not be null")), null);
	}

	public Payee withId(Long newId) {
		return new Payee(newId, identifiers, nickname, stamp);
	}

	public Payee withStamp(Stamp newStamp) {
		return new Payee(id, identifiers, nickname, newStamp);
	}

	/** Decide o mesmo que {@code other}: os mesmos identificadores e apelido. O id e o carimbo não contam. */
	public boolean decidesTheSameAs(Payee other) {
		return identifiers.equals(other.identifiers) && Objects.equals(nickname, other.nickname);
	}

	/** Apelido; vazio tira (a tela volta a mostrar o nome informado). */
	public Payee withNickname(String newNickname) {
		return new Payee(id, identifiers, newNickname, stamp);
	}

	/** Acrescenta um identificador. */
	public Payee withIdentifier(PayeeIdentifier identifier) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		all.add(Objects.requireNonNull(identifier, "identifier must not be null"));
		return new Payee(id, all, nickname, stamp);
	}

	/** Separa um identificador, que volta a não ter favorecido. */
	public Payee withoutIdentifier(PayeeIdentifier identifier) {
		if (!identifiers.contains(identifier)) {
			throw new IllegalArgumentException("\"" + identifier.value() + "\" não é deste favorecido");
		}
		if (identifiers.size() == 1) {
			throw new IllegalArgumentException("Este é o único identificador do favorecido");
		}
		SortedSet<PayeeIdentifier> rest = new TreeSet<>(identifiers);
		rest.remove(identifier);
		return new Payee(id, rest, nickname, stamp);
	}

	/** Junta outro favorecido neste: os identificadores somam; o apelido deste prevalece, e o outro só completa. */
	public Payee merge(Payee other) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		all.addAll(other.identifiers);
		return new Payee(id, all, nickname != null ? nickname : other.nickname, stamp);
	}

	/** O nome do favorecido na tela: o apelido, senão o primeiro nome, senão o primeiro identificador. */
	public String label() {
		if (nickname != null) {
			return nickname;
		}
		return identifiers.stream()
			.filter(identifier -> identifier.kind() == PayeeIdentifier.Kind.NAME)
			.findFirst()
			.orElse(identifiers.first())
			.value();
	}
}
