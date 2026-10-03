package dev.financas.domain.rule;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Regra (ADR-0012): condicoes que precisam casar todas e o que ela da a transacao. Nao
 * pertence a um favorecido: o favorecido e uma condicao como as outras. A ordem entre as
 * regras e a {@code priority} (menor vem antes); cada campo (nome, categoria,
 * extraordinario) vem da primeira regra que casa e o define ({@link Classifier}).
 *
 * @param id            nulo antes de gravar
 * @param priority      menor = vale antes
 * @param enabled       desligada nao casa com nada
 * @param payeeId       favorecido cadastrado (todos os nomes do extrato dele); nulo = qualquer
 * @param counterparty  o nome do favorecido no extrato e/contem/comeca com; nulo = qualquer
 * @param description   a descricao do extrato e/contem; nula = qualquer
 * @param kinds         tipos aceitos (Pix enviado, debito...); vazio = qualquer
 * @param direction     entrada, saida ou nula (qualquer)
 * @param amountMin     piso do valor absoluto; nulo = sem piso
 * @param amountMax     teto do valor absoluto; nulo = sem teto (exato = piso igual ao teto)
 * @param dayMin        dia do mes (lancamento) a partir do qual vale; nulo = sem limite
 * @param dayMax        dia do mes ate o qual vale; nulo = sem limite
 * @param title         nome que a regra da; nulo = nenhum
 * @param categoryId    categoria que a regra da; nula = nenhuma
 * @param extraordinary a regra marca a transacao como extraordinaria
 */
public record Rule(Long id, int priority, boolean enabled, Long payeeId, TextMatch counterparty,
		TextMatch description, Set<TransactionKind> kinds, Direction direction, BigDecimal amountMin,
		BigDecimal amountMax, Integer dayMin, Integer dayMax, String title, Long categoryId, boolean extraordinary) {

	/** Tamanho maximo do nome que a regra da (o mesmo do nome da transacao). */
	public static final int MAX_TITLE_LENGTH = Transaction.MAX_TITLE_LENGTH;

	public enum Direction {
		IN, OUT
	}

	public Rule {
		kinds = kinds == null || kinds.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(kinds));
		amountMin = amountMin == null ? null : amountMin.stripTrailingZeros();
		amountMax = amountMax == null ? null : amountMax.stripTrailingZeros();
		title = title == null || title.isBlank() ? null : title.strip();
		if (payeeId == null && counterparty == null && description == null && kinds.isEmpty() && direction == null
				&& amountMin == null && amountMax == null && dayMin == null && dayMax == null) {
			throw new IllegalArgumentException("A regra precisa de pelo menos uma condição");
		}
		if (title == null && categoryId == null && !extraordinary) {
			throw new IllegalArgumentException("A regra precisa dar um nome, uma categoria ou marcar extraordinário");
		}
		if (title != null && title.length() > MAX_TITLE_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + MAX_TITLE_LENGTH + " caracteres");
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
	 * Uma regra nova (sem id), so com as condicoes mais comuns; as outras se acrescentam com
	 * os {@code with*}.
	 */
	public static Rule of(Long payeeId, Direction direction, BigDecimal amountMin, BigDecimal amountMax,
			TextMatch description, String title, Long categoryId, boolean extraordinary) {
		return new Rule(null, 0, true, payeeId, null, description, Set.of(), direction, amountMin, amountMax, null,
				null, title, categoryId, extraordinary);
	}

	/** Regra de valor exato do favorecido, na direcao da transacao (o "lembrar quando for R$ 55"). */
	public static Rule exactly(long payeeId, Transaction example, String title, Long categoryId,
			boolean extraordinary) {
		BigDecimal value = example.amount().abs();
		return of(payeeId, directionOf(example), value, value, null, title, categoryId, extraordinary);
	}

	/**
	 * A regra casa com a transacao?
	 *
	 * @param transactionPayeeId o favorecido cadastrado da transacao; nulo se a chave nao tem
	 *                           cadastro
	 */
	public boolean matches(Transaction transaction, Long transactionPayeeId) {
		if (!enabled) {
			return false;
		}
		if (payeeId != null && !payeeId.equals(transactionPayeeId)) {
			return false;
		}
		if (counterparty != null && !counterparty.matches(transaction.counterparty())) {
			return false;
		}
		if (description != null && !description.matches(transaction.description())) {
			return false;
		}
		if (!kinds.isEmpty() && !kinds.contains(transaction.kind())) {
			return false;
		}
		if (direction != null && directionOf(transaction) != direction) {
			return false;
		}
		BigDecimal value = transaction.amount().abs();
		if (amountMin != null && value.compareTo(amountMin) < 0) {
			return false;
		}
		if (amountMax != null && value.compareTo(amountMax) > 0) {
			return false;
		}
		int day = transaction.date().getDayOfMonth();
		return (dayMin == null || day >= dayMin) && (dayMax == null || day <= dayMax);
	}

	/**
	 * So o favorecido separa as transacoes que a regra pega? Direcao e tipo nao separam
	 * compras (todo PIX Marketplace e Pix enviado); valor, descricao e dia separam.
	 */
	public boolean onlyIdentifiesPayee() {
		return description == null && amountMin == null && amountMax == null && dayMin == null && dayMax == null;
	}

	public static Direction directionOf(Transaction transaction) {
		return transaction.amount().signum() < 0 ? Direction.OUT : Direction.IN;
	}

	public Rule withId(Long id) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	public Rule withPriority(int priority) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	public Rule withEnabled(boolean enabled) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	public Rule withPayee(Long payeeId) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	public Rule withCounterparty(TextMatch counterparty) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	public Rule withKinds(Set<TransactionKind> kinds) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	public Rule withDays(Integer dayMin, Integer dayMax) {
		return new Rule(id, priority, enabled, payeeId, counterparty, description, kinds, direction, amountMin,
				amountMax, dayMin, dayMax, title, categoryId, extraordinary);
	}

	/** O mesmo que a outra, sem contar id e prioridade (a regra "e a mesma" na tela). */
	public boolean sameAs(Rule other) {
		return other != null && withId(null).withPriority(0).equals(other.withId(null).withPriority(0));
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof Rule r)) {
			return false;
		}
		return priority == r.priority && enabled == r.enabled && extraordinary == r.extraordinary
				&& Objects.equals(id, r.id) && Objects.equals(payeeId, r.payeeId)
				&& Objects.equals(counterparty, r.counterparty) && Objects.equals(description, r.description)
				&& kinds.equals(r.kinds) && direction == r.direction && sameAmount(amountMin, r.amountMin)
				&& sameAmount(amountMax, r.amountMax) && Objects.equals(dayMin, r.dayMin)
				&& Objects.equals(dayMax, r.dayMax) && Objects.equals(title, r.title)
				&& Objects.equals(categoryId, r.categoryId);
	}

	@Override
	public int hashCode() {
		return Objects.hash(id, priority, payeeId, title, categoryId);
	}

	private static boolean sameAmount(BigDecimal a, BigDecimal b) {
		return a == null ? b == null : b != null && a.compareTo(b) == 0;
	}
}
