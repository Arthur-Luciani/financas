package dev.financas.application.history;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.rule.TextMatch;

/** Textos curtos para os resumos dos lotes do historico, como a tela os mostra. */
public final class Labels {

	private Labels() {
	}

	/** "Hobbies › Futebol", "Mercado" ou "Sem categoria". */
	public static String category(CategoryRepository categories, Long id) {
		if (id == null) {
			return "Sem categoria";
		}
		Category category = categories.findById(id).orElse(null);
		if (category == null) {
			return "categoria " + id;
		}
		if (category.parentId() == null) {
			return category.name();
		}
		return categories.findById(category.parentId()).map(p -> p.name() + " › ").orElse("") + category.name();
	}

	/** O apelido ou o primeiro nome do extrato. */
	public static String payee(Payee payee) {
		return payee.nickname() != null ? payee.nickname() : payee.aliases().first();
	}

	/**
	 * "Beltrano · saída · R$ 55 → Futebol · Hobbies › Futebol" ou "nome contém AURORA →
	 * Restaurantes": as condições e o que a regra dá.
	 */
	public static String rule(Rule rule, PayeeRepository payees, CategoryRepository categories) {
		List<String> when = new ArrayList<>();
		if (rule.payeeId() != null) {
			when.add(payees.findById(rule.payeeId()).map(Labels::payee).orElse("favorecido " + rule.payeeId()));
		}
		if (rule.counterparty() != null) {
			when.add("nome " + text(rule.counterparty()));
		}
		if (rule.description() != null) {
			when.add("descrição " + text(rule.description()));
		}
		if (!rule.kinds().isEmpty()) {
			when.add(rule.kinds().stream().map(Enum::name).sorted().collect(Collectors.joining("/")));
		}
		if (rule.direction() != null) {
			when.add(rule.direction() == Rule.Direction.IN ? "entrada" : "saída");
		}
		if (rule.amountMin() != null || rule.amountMax() != null) {
			when.add("R$ " + amount(rule.amountMin(), rule.amountMax()));
		}
		if (rule.dayMin() != null || rule.dayMax() != null) {
			when.add("dia " + (rule.dayMin() == null ? "até " + rule.dayMax()
					: rule.dayMax() == null ? "a partir de " + rule.dayMin()
							: rule.dayMin().equals(rule.dayMax()) ? rule.dayMin() : rule.dayMin() + " a " + rule.dayMax()));
		}
		List<String> then = new ArrayList<>();
		if (rule.title() != null) {
			then.add(rule.title());
		}
		if (rule.categoryId() != null) {
			then.add(category(categories, rule.categoryId()));
		}
		if (rule.extraordinary()) {
			then.add("extraordinário");
		}
		return String.join(" · ", when) + " → " + String.join(" · ", then);
	}

	private static String text(TextMatch match) {
		return switch (match.op()) {
			case IS -> "é ";
			case CONTAINS -> "contém ";
			case STARTS_WITH -> "começa com ";
		} + match.text();
	}

	/** "55", "3500 a 4500", "a partir de 100", "até 30". */
	private static String amount(BigDecimal min, BigDecimal max) {
		if (min != null && max != null) {
			return min.compareTo(max) == 0 ? plain(min) : plain(min) + " a " + plain(max);
		}
		return min != null ? "a partir de " + plain(min) : "até " + plain(max);
	}

	/** "55" e nao "55.00" nem "5.5E+1". */
	private static String plain(BigDecimal value) {
		return value.stripTrailingZeros().toPlainString();
	}
}
