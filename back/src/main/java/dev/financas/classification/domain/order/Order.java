package dev.financas.classification.domain.order;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O que um email de compra diz do pedido (ADR-0044): a data e o que foi comprado. Não guarda loja, número nem total:
 * quem confere o email com o gasto é o valor no texto ({@link AmountInText}). É fato externo lido do email, nunca
 * decisão da pessoa.
 *
 * @param items o que foi comprado, um texto por item; pelo menos um
 */
public record Order(LocalDate date, List<String> items) {

	public Order {
		Objects.requireNonNull(date, "date must not be null");
		items = items.stream().map(item -> Objects.requireNonNull(item, "item must not be null").strip()).toList();
		if (items.isEmpty()) {
			throw new IllegalArgumentException("Pedido sem item");
		}
		if (items.stream().anyMatch(String::isEmpty)) {
			throw new IllegalArgumentException("Pedido com item sem texto");
		}
	}

	/**
	 * O nome que o pedido dá à transação (ADR-0042, item 6): só o que foi comprado. O primeiro item; com mais de um,
	 * "{primeiro} e mais {n}". Cortado em {@link Transaction#MAX_TITLE_LENGTH}: corta o item e mantém o sufixo
	 * inteiro.
	 */
	public Optional<String> name() {
		String suffix = items.size() > 1 ? " e mais " + (items.size() - 1) : "";
		int room = Transaction.MAX_TITLE_LENGTH - suffix.length();
		String first = items.getFirst().replaceAll("\\s+", " ");
		if (first.length() > room) {
			first = first.substring(0, room).stripTrailing();
		}
		return Optional.of(first + suffix);
	}
}
