package dev.financas.classification.domain.payee;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * Um jeito de reconhecer o favorecido no que a fonte informa (ADR-0014, item 7): o documento
 * (CPF/CNPJ), a conta (banco, agência e número) ou o nome. Cada identificador pertence a no máximo um
 * favorecido; a resolução procura nessa ordem.
 *
 * @param value normalizado: o documento só com dígitos (e a máscara {@code *}, se a fonte mascarou);
 *              a conta como {@code banco|agência|número} sem zeros à esquerda; o nome pela chave
 */
public record PayeeIdentifier(Kind kind, String value) implements Comparable<PayeeIdentifier> {

	private static final Pattern FULL_CNPJ = Pattern.compile("\\d{14}");

	/** Na ordem da resolução. Gravado no banco pelo nome. */
	public enum Kind {
		DOCUMENT, ACCOUNT, NAME
	}

	public PayeeIdentifier {
		Objects.requireNonNull(kind, "kind must not be null");
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("Identificador do favorecido vazio");
		}
	}

	public static PayeeIdentifier document(String document) {
		return new PayeeIdentifier(Kind.DOCUMENT, normalizedDocument(document));
	}

	public static PayeeIdentifier account(CounterpartyAccount account) {
		String number = part(account.number());
		if (number == null) {
			throw new IllegalArgumentException("A conta do favorecido precisa do número");
		}
		return new PayeeIdentifier(Kind.ACCOUNT,
				Objects.requireNonNullElse(part(account.bank()), "") + "|"
						+ Objects.requireNonNullElse(part(account.branch()), "") + "|" + number);
	}

	public static PayeeIdentifier name(String name) {
		return new PayeeIdentifier(Kind.NAME, CounterpartyNames.key(name));
	}

	/** O que a contraparte informada permite reconhecer: documento, conta e nome, nessa ordem. */
	public static List<PayeeIdentifier> of(ReportedCounterparty reported) {
		List<PayeeIdentifier> identifiers = new ArrayList<>();
		if (reported == null) {
			return identifiers;
		}
		if (normalizedDocument(reported.document()) != null) {
			identifiers.add(document(reported.document()));
		}
		if (reported.account() != null && part(reported.account().number()) != null) {
			identifiers.add(account(reported.account()));
		}
		if (CounterpartyNames.key(reported.name()) != null) {
			identifiers.add(name(reported.name()));
		}
		return identifiers;
	}

	/**
	 * O CNPJ base (os 8 primeiros dígitos, que é a empresa; os 4 seguintes são a filial): só do documento completo
	 * de 14 dígitos e sem máscara (ADR-0041, item 5). CPF, documento mascarado, conta e nome não têm base.
	 */
	public Optional<String> companyBase() {
		if (kind != Kind.DOCUMENT || !FULL_CNPJ.matcher(value).matches()) {
			return Optional.empty();
		}
		return Optional.of(value.substring(0, 8));
	}

	@Override
	public int compareTo(PayeeIdentifier other) {
		int byKind = kind.compareTo(other.kind);
		return byKind != 0 ? byKind : value.compareTo(other.value);
	}

	/** O documento só com dígitos (e a máscara {@code *}); nulo se não sobra dígito. */
	public static String normalizedDocument(String document) {
		if (document == null) {
			return null;
		}
		String kept = document.replaceAll("[^0-9*]", "");
		return kept.replace("*", "").isEmpty() ? null : kept;
	}

	/** Uma parte da conta: só letras e dígitos, em maiúsculas, sem zeros à esquerda. */
	private static String part(String raw) {
		if (raw == null) {
			return null;
		}
		String kept = raw.replaceAll("[^0-9A-Za-z]", "").toUpperCase(Locale.ROOT).replaceFirst("^0+(?=.)", "");
		return kept.isEmpty() ? null : kept;
	}
}
