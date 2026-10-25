package dev.financas.classification.domain.rule;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Uma regra (ADR-0012, com o ADR-0014): condições sobre o lançamento de fato, que precisam casar
 * todas, e o que ela dá à transação. Vale antes a regra com mais condições
 * ({@link Conditions#specificity}); a {@code priority} (menor vale antes) desempata (ADR-0036,
 * {@link RuleOrder}); cada campo (nome, conta de contrapartida, extraordinário) vem da primeira regra que casa
 * e o define (o {@code Classifier}).
 *
 * @param id       nulo antes de gravar
 * @param priority a ordem manual: menor = vale antes, entre as de mesma especificidade
 * @param enabled  desligada não casa com nada
 * @param stamp    quando foi criada e mudada; nulo antes de gravar e nas de antes das datas
 */
public record Rule(Long id, int priority, boolean enabled, Conditions when, Actions then, Stamp stamp) {

	public Rule {
		Objects.requireNonNull(when, "when must not be null");
		Objects.requireNonNull(then, "then must not be null");
	}

	/** Sem carimbo. */
	public Rule(Long id, int priority, boolean enabled, Conditions when, Actions then) {
		this(id, priority, enabled, when, then, null);
	}

	/** Uma regra nova (sem id e sem lugar na lista), ligada. */
	public static Rule of(Conditions when, Actions then) {
		return new Rule(null, 0, true, when, then);
	}

	/**
	 * A regra de valor exato do favorecido, na direção do lançamento (o "lembrar quando for R$ 55").
	 */
	public static Rule exactly(long payeeId, Entry example, String title, Long counterAccountId,
			boolean extraordinary) {
		BigDecimal value = example.amount().abs();
		return of(Conditions.builder().payee(payeeId).direction(Direction.of(example)).amount(value, value).build(),
				new Actions(title, counterAccountId, extraordinary));
	}

	/**
	 * A regra casa com o lançamento de fato?
	 *
	 * @param payeeId o favorecido resolvido para a contraparte do lançamento; nulo se não há
	 */
	public boolean matches(Entry fact, Long payeeId) {
		return enabled && when.matches(fact, payeeId);
	}

	public Rule withId(Long newId) {
		return new Rule(newId, priority, enabled, when, then, stamp);
	}

	public Rule withPriority(int newPriority) {
		return new Rule(id, newPriority, enabled, when, then, stamp);
	}

	public Rule withEnabled(boolean newEnabled) {
		return new Rule(id, priority, newEnabled, when, then, stamp);
	}

	public Rule withConditions(Conditions newWhen) {
		return new Rule(id, priority, enabled, newWhen, then, stamp);
	}

	public Rule withActions(Actions newThen) {
		return new Rule(id, priority, enabled, when, newThen, stamp);
	}

	public Rule withStamp(Stamp newStamp) {
		return new Rule(id, priority, enabled, when, then, newStamp);
	}

	/**
	 * Decide o mesmo que {@code other}: as mesmas condições, ações e interruptor. O id, o lugar na lista e
	 * o carimbo não contam.
	 */
	public boolean decidesTheSameAs(Rule other) {
		return enabled == other.enabled && when.equals(other.when) && then.equals(other.then);
	}

	/**
	 * As condições (pelo menos uma). Ausente (nulo ou vazio) = qualquer.
	 *
	 * @param payeeId      o favorecido resolvido (todos os identificadores dele)
	 * @param counterparty o nome da contraparte é/contém/começa com
	 * @param description  a descrição é/contém
	 * @param channels     os meios aceitos
	 * @param amountMin    piso do valor absoluto
	 * @param amountMax    teto do valor absoluto (exato = piso igual ao teto)
	 * @param dayMin       dia do mês (data do lançamento) a partir do qual vale
	 * @param dayMax       dia do mês até o qual vale
	 * @param accountId    a conta do lançamento de fato
	 * @param document     o documento da contraparte, normalizado
	 */
	public record Conditions(Long payeeId, TextMatch counterparty, TextMatch description, Set<Channel> channels,
			Direction direction, BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax,
			Long accountId, String document) {

		public Conditions {
			channels = channels == null || channels.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(channels));
			amountMin = amountMin == null ? null : Money.of(amountMin);
			amountMax = amountMax == null ? null : Money.of(amountMax);
			document = PayeeIdentifier.normalizedDocument(document);
			if (payeeId == null && counterparty == null && description == null && channels.isEmpty()
					&& direction == null && amountMin == null && amountMax == null && dayMin == null && dayMax == null
					&& accountId == null && document == null) {
				throw new IllegalArgumentException("A regra precisa de pelo menos uma condição");
			}
			if ((amountMin != null && amountMin.signum() < 0) || (amountMax != null && amountMax.signum() < 0)) {
				throw new IllegalArgumentException("Valores da regra são sem sinal: use entrada/saída");
			}
			if (amountMin != null && amountMax != null && amountMin.compareTo(amountMax) > 0) {
				throw new IllegalArgumentException("O valor mínimo da regra é maior que o máximo");
			}
			if ((dayMin != null && (dayMin < 1 || dayMin > 31)) || (dayMax != null && (dayMax < 1 || dayMax > 31))) {
				throw new IllegalArgumentException("Dia do mês entre 1 e 31");
			}
			if (dayMin != null && dayMax != null && dayMin > dayMax) {
				throw new IllegalArgumentException("O primeiro dia é maior que o segundo");
			}
		}

		/**
		 * Quantas condições a regra tem (ADR-0036, item 1): contagem simples, sem pesos. O valor (mínimo e máximo),
		 * o dia do mês (primeiro e último) e os meios contam um cada.
		 */
		public int specificity() {
			int count = 0;
			for (boolean filled : new boolean[] { payeeId != null, counterparty != null, description != null,
					!channels.isEmpty(), direction != null, amountMin != null || amountMax != null,
					dayMin != null || dayMax != null, accountId != null, document != null }) {
				if (filled) {
					count++;
				}
			}
			return count;
		}

		/** Nenhuma condição: recusada (só para os testes descreverem a recusa). */
		public static Conditions none() {
			return builder().build();
		}

		public static Builder builder() {
			return new Builder();
		}

		boolean matches(Entry fact, Long resolvedPayeeId) {
			ReportedCounterparty reported = fact.counterparty();
			if (payeeId != null && !payeeId.equals(resolvedPayeeId)) {
				return false;
			}
			if (counterparty != null && !counterparty.matches(reported == null ? null : reported.name())) {
				return false;
			}
			if (description != null && !description.matches(fact.description())) {
				return false;
			}
			// sem meio (o saldo de abertura), não casa: o Set.of não aceita contains(null)
			if (!channels.isEmpty() && (fact.channel() == null || !channels.contains(fact.channel()))) {
				return false;
			}
			if (direction != null && Direction.of(fact) != direction) {
				return false;
			}
			BigDecimal value = fact.amount().abs();
			if ((amountMin != null && value.compareTo(amountMin) < 0)
					|| (amountMax != null && value.compareTo(amountMax) > 0)) {
				return false;
			}
			int day = fact.postedOn().getDayOfMonth();
			if ((dayMin != null && day < dayMin) || (dayMax != null && day > dayMax)) {
				return false;
			}
			if (accountId != null && accountId != fact.account().id()) {
				return false;
			}
			return document == null
					|| (reported != null && document.equals(PayeeIdentifier.normalizedDocument(reported.document())));
		}

		public Conditions withPayee(Long newPayeeId) {
			return new Conditions(newPayeeId, counterparty, description, channels, direction, amountMin, amountMax,
					dayMin, dayMax, accountId, document);
		}

		public Conditions withCounterparty(TextMatch newCounterparty) {
			return new Conditions(payeeId, newCounterparty, description, channels, direction, amountMin, amountMax,
					dayMin, dayMax, accountId, document);
		}

		/** Monta as condições aos poucos; {@link #build} valida. */
		public static final class Builder {

			private Long payeeId;

			private TextMatch counterparty;

			private TextMatch description;

			private Set<Channel> channels;

			private Direction direction;

			private BigDecimal amountMin;

			private BigDecimal amountMax;

			private Integer dayMin;

			private Integer dayMax;

			private Long accountId;

			private String document;

			public Builder payee(Long id) {
				this.payeeId = id;
				return this;
			}

			public Builder counterparty(TextMatch match) {
				this.counterparty = match;
				return this;
			}

			public Builder description(TextMatch match) {
				this.description = match;
				return this;
			}

			public Builder channels(Set<Channel> accepted) {
				this.channels = accepted;
				return this;
			}

			public Builder direction(Direction value) {
				this.direction = value;
				return this;
			}

			public Builder amount(BigDecimal min, BigDecimal max) {
				this.amountMin = min;
				this.amountMax = max;
				return this;
			}

			public Builder days(Integer min, Integer max) {
				this.dayMin = min;
				this.dayMax = max;
				return this;
			}

			public Builder account(Long id) {
				this.accountId = id;
				return this;
			}

			public Builder document(String value) {
				this.document = value;
				return this;
			}

			public Conditions build() {
				return new Conditions(payeeId, counterparty, description, channels, direction, amountMin, amountMax,
						dayMin, dayMax, accountId, document);
			}
		}
	}

	/**
	 * O que a regra dá (pelo menos uma coisa).
	 *
	 * @param title            o nome; nulo = nenhum
	 * @param counterAccountId a conta de contrapartida (categoria ou conta sua); nula = nenhuma
	 * @param extraordinary    marca a transação como fora da rotina
	 */
	public record Actions(String title, Long counterAccountId, boolean extraordinary) {

		public Actions {
			title = title == null || title.isBlank() ? null : title.strip();
			if (title == null && counterAccountId == null && !extraordinary) {
				throw new IllegalArgumentException("A regra precisa dar um nome, uma categoria ou marcar fora da rotina");
			}
			if (title != null && title.length() > Transaction.MAX_TITLE_LENGTH) {
				throw new IllegalArgumentException("Nome com no máximo " + Transaction.MAX_TITLE_LENGTH + " caracteres");
			}
		}
	}
}
