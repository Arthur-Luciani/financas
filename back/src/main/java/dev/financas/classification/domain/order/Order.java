package dev.financas.classification.domain.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O que um email de compra diz do pedido (ADR-0042): a loja, o número (se o email traz), a data, o total, o valor da
 * parcela (compra parcelada no cartão: o gasto é a parcela) e o que foi comprado. É fato externo lido do email, nunca
 * decisão da pessoa.
 *
 * @param number      o número do pedido, ou nulo
 * @param installment o valor de cada parcela, ou nulo
 * @param items       o que foi comprado, um texto por item
 */
public record Order(String store, @org.jspecify.annotations.Nullable String number, LocalDate date, BigDecimal total,
		@org.jspecify.annotations.Nullable BigDecimal installment, List<String> items) {

	public Order {
		Objects.requireNonNull(store, "store must not be null");
		Objects.requireNonNull(date, "date must not be null");
		store = store.strip();
		if (store.isEmpty()) {
			throw new IllegalArgumentException("Pedido sem loja");
		}
		number = number == null || number.isBlank() ? null : number.strip();
		total = requireMoney(total, "total");
		installment = installment == null ? null : requireMoney(installment, "parcela");
		items = items.stream().map(item -> Objects.requireNonNull(item, "item must not be null").strip()).toList();
		if (items.stream().anyMatch(String::isEmpty)) {
			throw new IllegalArgumentException("Pedido com item sem texto");
		}
	}

	/** O gasto de {@code value} é este pedido? O total e a parcela valem. */
	public boolean costs(BigDecimal value) {
		return total.compareTo(value) == 0 || (installment != null && installment.compareTo(value) == 0);
	}

	/**
	 * O nome que o pedido dá à transação (ADR-0042): só o que foi comprado, sem a loja. O primeiro item; com mais de
	 * um, "{primeiro} e mais {n}". Cortado em {@link Transaction#MAX_TITLE_LENGTH}: corta o item e mantém o sufixo
	 * inteiro. Sem itens, não há nome.
	 */
	public Optional<String> name() {
		if (items.isEmpty()) {
			return Optional.empty();
		}
		String suffix = items.size() > 1 ? " e mais " + (items.size() - 1) : "";
		int room = Transaction.MAX_TITLE_LENGTH - suffix.length();
		String first = items.getFirst().replaceAll("\\s+", " ");
		if (first.length() > room) {
			first = first.substring(0, room).stripTrailing();
		}
		return Optional.of(first + suffix);
	}

	private static BigDecimal requireMoney(BigDecimal value, String what) {
		Objects.requireNonNull(value, what + " must not be null");
		if (value.scale() != 2 || value.signum() <= 0) {
			throw new IllegalArgumentException("O " + what + " do pedido precisa ser positivo, com duas casas");
		}
		return value;
	}
}
