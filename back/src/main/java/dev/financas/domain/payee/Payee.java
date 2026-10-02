package dev.financas.domain.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Transaction;

/**
 * Favorecido cadastrado (ADR-0008): os nomes com que ele aparece no extrato (aliases,
 * chaves normalizadas por {@link Counterparty#key}), um apelido, a categoria padrao, a
 * marcacao "sou eu" e as regras com condicao ({@link PayeeRule}, em ordem: a primeira que
 * casar vale; o que ela nao define vem do padrao). Nasce quando o usuario configura algo;
 * uma chave sem cadastro continua funcionando como antes.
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
	private final List<PayeeRule> rules;
	private final Instant createdAt;
	private final Instant updatedAt;

	private Payee(Long id, String nickname, Long defaultCategoryId, boolean self, Collection<String> aliases,
			List<PayeeRule> rules, Instant createdAt, Instant updatedAt) {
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
		this.rules = List.copyOf(rules);
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
		this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
	}

	/** Um favorecido novo, so com o nome do extrato ({@code key} ja normalizada). */
	public static Payee createFor(String key, Instant now) {
		return new Payee(null, null, null, false, Set.of(Objects.requireNonNull(key, "key must not be null")),
				List.of(), now, now);
	}

	public static Payee reconstruct(Long id, String nickname, Long defaultCategoryId, boolean self,
			Collection<String> aliases, List<PayeeRule> rules, Instant createdAt, Instant updatedAt) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, rules, createdAt, updatedAt);
	}

	/** Apelido; vazio remove (a tela volta a mostrar o nome do extrato). */
	public Payee withNickname(String nickname, Instant now) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, rules, createdAt, now);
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
		return new Payee(id, nickname, categoryId, self, aliases, rules, createdAt, now);
	}

	/** "Sou eu": saida para ele e transferencia propria, e vai para "Nao e gasto". */
	public Payee withSelf(boolean self, Instant now) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, rules, createdAt, now);
	}

	/** Troca todas as regras (a ordem e a prioridade). */
	public Payee withRules(List<PayeeRule> rules, Instant now) {
		return new Payee(id, nickname, defaultCategoryId, self, aliases, rules, createdAt, now);
	}

	/** Acrescenta uma regra antes das outras: a mais nova e mais especifica vence. */
	public Payee withRuleFirst(PayeeRule rule, Instant now) {
		List<PayeeRule> all = new ArrayList<>();
		all.add(Objects.requireNonNull(rule, "rule must not be null"));
		all.addAll(rules);
		return withRules(all, now);
	}

	/** Troca uma regra por outra no mesmo lugar da lista (editar a regra que a transacao segue). */
	public Payee withRuleReplaced(PayeeRule old, PayeeRule replacement, Instant now) {
		List<PayeeRule> all = new ArrayList<>(rules);
		int index = all.indexOf(old);
		if (index < 0) {
			throw new IllegalArgumentException("A regra não é deste favorecido");
		}
		all.set(index, Objects.requireNonNull(replacement, "replacement must not be null"));
		return withRules(all, now);
	}

	/** Tira a primeira regra (desfazer o {@link #withRuleFirst}). */
	public Payee withoutFirstRule(Instant now) {
		return rules.isEmpty() ? this : withRules(rules.subList(1, rules.size()), now);
	}

	/** Acrescenta um nome do extrato (uma chave ainda sem cadastro). */
	public Payee withAlias(String key, Instant now) {
		SortedSet<String> all = new TreeSet<>(aliases);
		all.add(Objects.requireNonNull(key, "key must not be null"));
		return checked(new Payee(id, nickname, defaultCategoryId, self, all, rules, createdAt, now));
	}

	/**
	 * Junta outro favorecido neste: os nomes do extrato somam, as regras do outro vem depois
	 * das deste; apelido e categoria padrao deste prevalecem, e o outro so completa o que
	 * falta.
	 */
	public Payee merge(Payee other, Instant now) {
		SortedSet<String> all = new TreeSet<>(aliases);
		all.addAll(other.aliases);
		List<PayeeRule> allRules = new ArrayList<>(rules);
		allRules.addAll(other.rules);
		return checked(new Payee(id, nickname != null ? nickname : other.nickname,
				defaultCategoryId != null ? defaultCategoryId : other.defaultCategoryId, self || other.self, all,
				allRules, createdAt, now));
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
		return new Payee(id, nickname, defaultCategoryId, self, rest, rules, createdAt, now);
	}

	/** Junta nomes do extrato: se passar a ter um generico, perde a categoria padrao. */
	private static Payee checked(Payee payee) {
		return payee.defaultCategoryId != null && payee.isGeneric()
				? new Payee(payee.id, payee.nickname, null, payee.self, payee.aliases, payee.rules, payee.createdAt,
						payee.updatedAt)
				: payee;
	}

	/** A primeira regra que casa com a transacao. */
	public Optional<PayeeRule> ruleFor(Transaction transaction) {
		return rules.stream().filter(r -> r.matches(transaction)).findFirst();
	}

	/**
	 * A categoria que o cadastro da a transacao, ou nula: a da regra que casar; senao,
	 * saida para "sou eu" vai para "Nao e gasto"; o resto, para a categoria padrao.
	 */
	public Long categoryFor(Transaction transaction, long notSpendingId) {
		Long fromRule = ruleFor(transaction).map(PayeeRule::categoryId).orElse(null);
		if (fromRule != null) {
			return fromRule;
		}
		if (self && transaction.amount().compareTo(BigDecimal.ZERO) < 0) {
			return notSpendingId;
		}
		return defaultCategoryId;
	}

	/** O nome que o cadastro da a transacao: o da regra que casar ou o apelido; nulo se nenhum. */
	public String nameFor(Transaction transaction) {
		return ruleFor(transaction).map(PayeeRule::title).orElse(nickname);
	}

	/** Algum nome do extrato e generico (PIX Marketplace)? */
	public boolean isGeneric() {
		return aliases.stream().anyMatch(Counterparty::isGeneric);
	}

	/** O cadastro categoriza alguma coisa (conta como "regra" na visao geral)? */
	public boolean categorizes() {
		return defaultCategoryId != null || self || rules.stream().anyMatch(r -> r.categoryId() != null);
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

	/** Regras com condicao, em ordem de prioridade. */
	public List<PayeeRule> rules() {
		return rules;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
