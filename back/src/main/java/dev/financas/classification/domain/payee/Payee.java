package dev.financas.classification.domain.payee;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Um favorecido (ADR-0008, ADR-0014, item 7): os identificadores com que ele aparece nas fontes
 * (documento, conta, nomes), um apelido, a conta padrão e a marca "sou eu" — o padrão. As exceções
 * são regras, que têm o favorecido como condição. Nasce quando o usuário configura algo.
 *
 * <ul>
 * <li>A conta padrão é normalmente uma categoria, mas pode ser uma conta sua.</li>
 * <li>"Sou eu": a saída para ele é transferência para a conta dele (sem conta, "Contas próprias não
 * acompanhadas"), que tem de ser uma conta sua.</li>
 * <li>Genérico (intermediário de pagamento): não tem conta padrão, salvo "sou eu".</li>
 * </ul>
 *
 * @param id               nulo enquanto não gravado
 * @param defaultAccountId a conta padrão; em "sou eu", a conta sua para onde vão as saídas (nula =
 *                         "Contas próprias não acompanhadas")
 */
public record Payee(Long id, SortedSet<PayeeIdentifier> identifiers, String nickname, Long defaultAccountId,
		boolean self) {

	/** O mesmo tamanho do nome da transação. */
	public static final int MAX_NICKNAME_LENGTH = Transaction.MAX_TITLE_LENGTH;

	public Payee {
		identifiers = Collections.unmodifiableSortedSet(new TreeSet<>(identifiers));
		if (identifiers.isEmpty()) {
			throw new IllegalArgumentException("Favorecido precisa de pelo menos um identificador");
		}
		nickname = nickname == null || nickname.isBlank() ? null : nickname.strip();
		if (nickname != null && nickname.length() > MAX_NICKNAME_LENGTH) {
			throw new IllegalArgumentException("Apelido com no máximo " + MAX_NICKNAME_LENGTH + " caracteres");
		}
		if (!self && defaultAccountId != null && isGeneric(identifiers)) {
			throw new IllegalArgumentException(
					"Favorecido com nome genérico agrega compras diferentes: não dá para ter categoria padrão");
		}
	}

	public Payee(Long id, Set<PayeeIdentifier> identifiers, String nickname, Long defaultAccountId, boolean self) {
		this(id, new TreeSet<>(identifiers), nickname, defaultAccountId, self);
	}

	/** Um favorecido novo, só com o identificador. */
	public static Payee createFor(PayeeIdentifier identifier) {
		return new Payee(null, Set.of(Objects.requireNonNull(identifier, "identifier must not be null")), null, null,
				false);
	}

	public Payee withId(Long newId) {
		return new Payee(newId, identifiers, nickname, defaultAccountId, self);
	}

	/** Apelido; vazio tira (a tela volta a mostrar o nome informado). */
	public Payee withNickname(String newNickname) {
		return new Payee(id, identifiers, newNickname, defaultAccountId, self);
	}

	/**
	 * A conta padrão; nula tira. Uma categoria ou uma conta sua (em "sou eu", só conta sua).
	 *
	 * @throws IllegalArgumentException se não é uma classificação, ou se o favorecido é genérico
	 * @throws IllegalStateException    se a conta está arquivada
	 */
	public Payee withDefaultAccount(Account account) {
		if (account != null) {
			requireClassification(account);
			if (self) {
				requireOwn(account);
			}
		}
		return new Payee(id, identifiers, nickname, account == null ? null : account.id(), self);
	}

	/** Marca "sou eu", com a conta sua para onde vão as saídas (nula = "Contas próprias não acompanhadas"). */
	public Payee markSelf(Account ownAccount) {
		if (ownAccount != null) {
			requireClassification(ownAccount);
			requireOwn(ownAccount);
		}
		return new Payee(id, identifiers, nickname, ownAccount == null ? null : ownAccount.id(), true);
	}

	/** Deixa de ser "sou eu"; a conta de "sou eu" sai junto. */
	public Payee unmarkSelf() {
		return new Payee(id, identifiers, nickname, null, false);
	}

	/** Acrescenta um identificador. Se ele é genérico, a conta padrão sai (salvo em "sou eu"). */
	public Payee withIdentifier(PayeeIdentifier identifier) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		all.add(Objects.requireNonNull(identifier, "identifier must not be null"));
		return checked(all, nickname, defaultAccountId, self);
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
		return new Payee(id, rest, nickname, defaultAccountId, self);
	}

	/**
	 * Junta outro favorecido neste: os identificadores somam; apelido, conta padrão e "sou eu" deste
	 * prevalecem, e o outro só completa o que falta.
	 */
	public Payee merge(Payee other) {
		SortedSet<PayeeIdentifier> all = new TreeSet<>(identifiers);
		all.addAll(other.identifiers);
		boolean mergedSelf = self || other.self;
		Long account;
		if (self != mergedSelf) {
			// este vira "sou eu" pelo outro: a conta é a de "sou eu" do outro
			account = other.defaultAccountId;
		}
		else {
			account = defaultAccountId != null || other.self != mergedSelf ? defaultAccountId : other.defaultAccountId;
		}
		return checked(all, nickname != null ? nickname : other.nickname, account, mergedSelf);
	}

	/** Algum nome é de intermediário de pagamento (PIX Marketplace)? */
	public boolean isGeneric() {
		return isGeneric(identifiers);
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

	private Payee checked(Collection<PayeeIdentifier> all, String newNickname, Long account, boolean newSelf) {
		Long kept = !newSelf && isGeneric(all) ? null : account;
		return new Payee(id, new TreeSet<>(all), newNickname, kept, newSelf);
	}

	private static boolean isGeneric(Collection<PayeeIdentifier> identifiers) {
		return identifiers.stream()
			.anyMatch(identifier -> identifier.kind() == PayeeIdentifier.Kind.NAME
					&& CounterpartyNames.isGeneric(identifier.value()));
	}

	private static void requireClassification(Account account) {
		if (account.klass() == AccountClass.EQUITY) {
			throw new IllegalArgumentException("\"" + account.name() + "\" não é uma classificação");
		}
		if (account.archived()) {
			throw new IllegalStateException("\"" + account.name() + "\" está arquivada");
		}
	}

	private static void requireOwn(Account account) {
		if (account.klass() != AccountClass.ASSET) {
			throw new IllegalArgumentException("A conta de \"sou eu\" tem de ser uma conta sua");
		}
	}
}
