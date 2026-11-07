package dev.financas.classification.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;

/** Os textos da Classificação para a tela e para os resumos do histórico, em português. */
public final class Labels {

	private Labels() {
	}

	/** O valor como a tela mostra: "R$ 55,00". */
	public static String money(BigDecimal value) {
		return "R$ " + value.toPlainString().replace('.', ',');
	}

	/** A conta pelo id; "conta N" se ela não existe mais. */
	public static String account(Classifier classifier, Long id) {
		return classifier.account(id).map(Account::name).orElse("conta " + id);
	}

	/** O favorecido pelo id; "favorecido N" se ele não existe mais. */
	public static String payee(Classifier classifier, Long id) {
		return classifier.payees().byId(id).map(Payee::label).orElse("favorecido " + id);
	}

	/** O favorecido pelo nome que as telas mostram (ADR-0046); "favorecido N" se ele não existe mais. */
	public static String shownPayee(Classifier classifier, Long id) {
		return classifier.payees().byId(id).map(classifier::shownName).orElse("favorecido " + id);
	}

	/** A regra em prosa: "Beltrano · saída · R$ 55,00 → Futebol · Esporte". */
	public static String rule(Rule rule, Classifier classifier) {
		return rule(rule, classifier, false);
	}

	/** A regra em prosa; com {@code forScreen}, o favorecido vai pelo nome mostrado e não pelo {@code Payee.label()}. */
	public static String rule(Rule rule, Classifier classifier, boolean forScreen) {
		Rule.Conditions w = rule.when();
		List<String> parts = new ArrayList<>();
		if (w.payeeId() != null) {
			parts.add(forScreen ? shownPayee(classifier, w.payeeId()) : payee(classifier, w.payeeId()));
		}
		if (w.counterparty() != null) {
			parts.add("nome " + op(w.counterparty().op()) + " " + w.counterparty().text());
		}
		if (w.description() != null) {
			parts.add("descrição " + op(w.description().op()) + " " + w.description().text());
		}
		if (!w.channels().isEmpty()) {
			parts.add(w.channels().stream().map(Labels::channel).sorted().collect(Collectors.joining(" ou ")));
		}
		if (w.direction() != null) {
			parts.add(w.direction() == Direction.IN ? "entrada" : "saída");
		}
		if (w.amountMin() != null || w.amountMax() != null) {
			parts.add(amount(w.amountMin(), w.amountMax()));
		}
		if (w.dayMin() != null || w.dayMax() != null) {
			parts.add("dia " + (w.dayMin() == null ? 1 : w.dayMin()) + " a " + (w.dayMax() == null ? 31 : w.dayMax()));
		}
		if (w.accountId() != null) {
			parts.add("em " + account(classifier, w.accountId()));
		}
		if (w.document() != null) {
			parts.add("documento " + w.document());
		}
		List<String> results = new ArrayList<>();
		if (rule.then().title() != null) {
			results.add(rule.then().title());
		}
		if (rule.then().counterAccountId() != null) {
			results.add(account(classifier, rule.then().counterAccountId()));
		}
		if (rule.then().extraordinary()) {
			results.add("fora da rotina");
		}
		return String.join(" · ", parts) + " → " + String.join(" · ", results);
	}

	private static String amount(BigDecimal min, BigDecimal max) {
		if (min != null && max != null) {
			return min.compareTo(max) == 0 ? money(min) : "entre " + money(min) + " e " + money(max);
		}
		return min != null ? "a partir de " + money(min) : "até " + money(max);
	}

	private static String op(TextMatch.Op op) {
		return switch (op) {
			case IS -> "é";
			case CONTAINS -> "contém";
			case STARTS_WITH -> "começa com";
		};
	}

	private static String channel(Channel channel) {
		return switch (channel) {
			case PIX -> "Pix";
			case TED -> "TED";
			case BOLETO -> "boleto";
			case DEBIT -> "débito";
			case CREDIT -> "crédito";
			case FEE -> "tarifa";
			case YIELD -> "rendimento";
			case WITHDRAWAL -> "saque";
			case DEPOSIT -> "depósito";
			case REVERSAL -> "devolução";
			case OTHER -> "outro meio";
		};
	}
}
