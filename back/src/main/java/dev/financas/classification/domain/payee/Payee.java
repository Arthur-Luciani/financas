package dev.financas.classification.domain.payee;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import dev.financas.classification.domain.Stamp;
import dev.financas.history.domain.DomainEvent;
import dev.financas.history.domain.Raises;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Um favorecido (ADR-0008, ADR-0014, item 7): os identificadores com que ele aparece nas fontes
 * (documento, conta, nomes) e um apelido. A conta para onde ele vai não é dele: é uma regra que tem o
 * favorecido como condição (ADR-0036, {@code PayeeRules}). Nasce quando o usuário configura algo.
 *
 * Dispara {@link PayeeDocumentAdded} quando ganha um CNPJ (ADR-0045); a lista de eventos não conta no {@code equals}.
 *
 * @param id     nulo enquanto não gravado
 * @param stamp  quando foi criado e mudado; nulo antes de gravar e nos de antes das datas
 * @param events os eventos disparados desde que nasceu ou foi lido; vazia por padrão
 */
public record Payee(Long id, SortedSet<PayeeIdentifier> identifiers, String nickname, Stamp stamp,
		List<DomainEvent> events) implements Raises {

	/** O mesmo tamanho do nome da transação. */
	public static final int MAX_NICKNAME_LENGTH = Transaction.MAX_TITLE_LENGTH;

	public Payee {
		events = events == null ? List.of() : List.copyOf(events);
		identifiers = Collections.unmodifiableSortedSet(new TreeSet<>(identifiers));
		if (identifiers.isEmpty()) {
			throw new IllegalArgumentException("Favorecido precisa de pelo menos um identificador");
		}
		nickname = nickname == null || nickname.isBlank() ? null : nickname.strip();
		if (nickname != null && nickname.length() > MAX_NICKNAME_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + MAX_NICKNAME_LENGTH + " caracteres");
		}
	}

	/** Sem eventos. */
	public Payee(Long id, SortedSet<PayeeIdentifier> identifiers, String nickname, Stamp stamp) {
		this(id, identifiers, nickname, stamp, List.of());
	}

	/** Sem carimbo. */
	public Payee(Long id, Set<PayeeIdentifier> identifiers, String nickname) {
		this(id, new TreeSet<>(identifiers), nickname, null);
	}

	/** O que o favorecido é, sem os eventos: eles são o que aconteceu com ele, não o que ele é. */
	@Override
	public boolean equals(Object other) {
		return other instanceof Payee that && Objects.equals(id, that.id) && identifiers.equals(that.identifiers)
				&& Objects.equals(nickname, that.nickname) && Objects.equals(stamp, that.stamp);
	}

	@Override
	public int hashCode() {
		return Objects.hash(id, identifiers, nickname, stamp);
	}

	/** Um favorecido novo, só com o identificador. */
	public static Payee createFor(PayeeIdentifier identifier) {
		return createFor(List.of(Objects.requireNonNull(identifier, "identifier must not be null")));
	}

	/** Um favorecido novo com esses identificadores; cada CNPJ completo dispara {@link PayeeDocumentAdded}. */
	public static Payee createFor(Collection<PayeeIdentifier> identifiers) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		return new Payee(null, all, null, null, documentEvents(Set.of(), all, List.of()));
	}

	public Payee withId(Long newId) {
		return new Payee(newId, identifiers, nickname, stamp, events);
	}

	public Payee withStamp(Stamp newStamp) {
		return new Payee(id, identifiers, nickname, newStamp, events);
	}

	/** Decide o mesmo que {@code other}: os mesmos identificadores e apelido. O id e o carimbo não contam. */
	public boolean decidesTheSameAs(Payee other) {
		return identifiers.equals(other.identifiers) && Objects.equals(nickname, other.nickname);
	}

	/** Apelido; vazio tira (a tela volta a mostrar o nome informado). */
	public Payee withNickname(String newNickname) {
		return new Payee(id, identifiers, newNickname, stamp, events);
	}

	/** Acrescenta um identificador. */
	public Payee withIdentifier(PayeeIdentifier identifier) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		all.add(Objects.requireNonNull(identifier, "identifier must not be null"));
		return new Payee(id, all, nickname, stamp, documentEvents(identifiers, all, events));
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
		return new Payee(id, rest, nickname, stamp, events);
	}

	/** Junta outro favorecido neste: os identificadores somam; o apelido deste prevalece, e o outro só completa. */
	public Payee merge(Payee other) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		all.addAll(other.identifiers);
		return new Payee(id, all, nickname != null ? nickname : other.nickname, stamp,
				documentEvents(identifiers, all, events));
	}

	/** Os eventos que já havia mais um {@link PayeeDocumentAdded} por CNPJ completo que entrou e ainda não tem evento. */
	private static List<DomainEvent> documentEvents(Set<PayeeIdentifier> before, Set<PayeeIdentifier> after,
			List<DomainEvent> existing) {
		List<DomainEvent> all = new ArrayList<>(existing);
		for (PayeeIdentifier identifier : after) {
			if (identifier.companyBase().isPresent() && !before.contains(identifier)) {
				PayeeDocumentAdded event = new PayeeDocumentAdded(null, identifier.value());
				if (all.stream().noneMatch(e -> e instanceof PayeeDocumentAdded added && added.cnpj().equals(event.cnpj()))) {
					all.add(event);
				}
			}
		}
		return all;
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
