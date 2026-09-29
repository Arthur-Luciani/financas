package dev.financas.domain.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Transaction;

/**
 * Favorecido cadastrado (ADR-0008): os nomes com que ele aparece no extrato (aliases,
 * chaves normalizadas por {@link Counterparty#key}), um apelido, a categoria padrao e a
 * marcacao "sou eu". Nasce quando o usuario configura algo; uma chave sem cadastro
 * continua funcionando como antes.
 *
 * Entidade de dominio pura e imutavel: as mudancas devolvem uma nova instancia.
 */
public final class Payee {

	/** Tamanho maximo do apelido (o mesmo do nome da transacao). */
	public static final int MAX_NICKNAME_LENGTH = Transaction.MAX_TITLE_LENGTH;

	private final Long id;
	private final String nickname;
	private final Long defaultCategoryId;
	private final boolean self;
	private final SortedSet<String> aliases;
	private final Instant createdAt;
	private final Instant updatedAt;

	private Payee(Long id, String nickname, Long defaultCategoryId, boolean self, Collection<String> aliases,
			Instant createdAt, Instant updatedAt) {
		this.id = id;
		this.nickname = nickname == null || nickname.isBlank() ? null : nickname.strip();
		if (this.nickname != null && this.nickname.length() > MAX_NICKNAME_LENGTH) {
			throw new IllegalArgumentException("Apelido com no máximo " + MAX_NICKNAME_LENGTH + " caracteres");
		}
		this.defaultCategoryId = defaultCategoryId;
		this.self = self;
		this.aliases = Collections.unmodifiableSortedSet(new TreeSet<>(aliases));
		if (this.aliases.isEmpty()) {
			throw new IllegalArgumentException("Favorecido precisa de pelo menos um nome do extrato");
		}
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
		this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
	}

	/** Um favorecido novo, so com o nome do extrato ({@code key} ja normalizada). */
	public static Payee createFor(String key, Instant now) {
		return new Payee(null, null, null, false, Set.of(Objects.requireNonNull(key, "key must not be null")), now,
				now);
	}

	public static Payee reconstruct(Long id, String nickname, Long defaultCategoryId, boolean self,
			Collection<String> aliases, Instant createdAt, Instant updatedAt) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, createdAt, updatedAt);
	}

	/** Apelido; vazio remove (a tela volta a mostrar o nome do extrato). */
	public Payee withNickname(String nickname, Instant now) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, createdAt, now);
	}

	/**
	 * Categoria padrao; nula remove. Favorecido generico (PIX Marketplace) nao pode ter:
	 * ele agrega compras diferentes (ADR-0002).
	 */
	public Payee withDefaultCategory(Long categoryId, Instant now) {
		if (categoryId != null && isGeneric()) {
			throw new IllegalArgumentException(
					"Favorecido genérico agrega compras diferentes: não dá para ter categoria padrão");
		}
		return new Payee(id, nickname, categoryId, self, aliases, createdAt, now);
	}

	/** "Sou eu": saida para ele e transferencia propria, e vai para "Nao e gasto". */
	public Payee withSelf(boolean self, Instant now) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, createdAt, now);
	}

	/** Acrescenta um nome do extrato (uma chave ainda sem cadastro). */
	public Payee withAlias(String key, Instant now) {
		SortedSet<String> all = new TreeSet<>(aliases);
		all.add(Objects.requireNonNull(key, "key must not be null"));
		return checked(new Payee(id, nickname, defaultCategoryId, self, all, createdAt, now));
	}

	/**
	 * Junta outro favorecido neste: os nomes do extrato somam; apelido e categoria padrao
	 * deste prevalecem, e o outro so completa o que falta.
	 */
	public Payee merge(Payee other, Instant now) {
		SortedSet<String> all = new TreeSet<>(aliases);
		all.addAll(other.aliases);
		return checked(new Payee(id, nickname != null ? nickname : other.nickname,
				defaultCategoryId != null ? defaultCategoryId : other.defaultCategoryId, self || other.self, all,
				createdAt, now));
	}

	/** Separa um nome do extrato, que volta a ser uma chave sem cadastro. */
	public Payee withoutAlias(String key, Instant now) {
		if (!aliases.contains(key)) {
			throw new IllegalArgumentException("\"" + key + "\" não é um nome deste favorecido");
		}
		if (aliases.size() == 1) {
			throw new IllegalArgumentException("Este é o único nome do favorecido");
		}
		SortedSet<String> rest = new TreeSet<>(aliases);
		rest.remove(key);
		return new Payee(id, nickname, defaultCategoryId, self, rest, createdAt, now);
	}

	/** Junta nomes do extrato: se passar a ter um generico, perde a categoria padrao. */
	private static Payee checked(Payee payee) {
		return payee.defaultCategoryId != null && payee.isGeneric()
				? new Payee(payee.id, payee.nickname, null, payee.self, payee.aliases, payee.createdAt,
						payee.updatedAt)
				: payee;
	}

	/**
	 * A categoria que o cadastro da a transacao, ou nula: saida para "sou eu" vai para
	 * "Nao e gasto"; o resto, para a categoria padrao.
	 */
	public Long categoryFor(Transaction transaction, long notSpendingId) {
		if (self && transaction.amount().compareTo(BigDecimal.ZERO) < 0) {
			return notSpendingId;
		}
		return defaultCategoryId;
	}

	/** Algum nome do extrato e generico (PIX Marketplace)? */
	public boolean isGeneric() {
		return aliases.stream().anyMatch(Counterparty::isGeneric);
	}

	/** O cadastro categoriza alguma coisa (conta como "regra" na visao geral)? */
	public boolean categorizes() {
		return defaultCategoryId != null || self;
	}

	public Long id() {
		return id;
	}

	/** Apelido; nulo se nao ha. */
	public String nickname() {
		return nickname;
	}

	public Long defaultCategoryId() {
		return defaultCategoryId;
	}

	public boolean self() {
		return self;
	}

	/** Chaves normalizadas, em ordem. */
	public SortedSet<String> aliases() {
		return aliases;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
