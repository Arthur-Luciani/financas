package dev.financas.boot.domain.migration;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * As chaves dos recorrentes ignorados (ADR-0007, item 6) com os ids novos: {@code payee:7} e
 * {@code rule:2} passam a apontar para o favorecido e a regra migrados; {@code key:NOME} fica igual.
 */
public final class GroupKeys {

	private static final Pattern BY_ID = Pattern.compile("(payee|rule):(\\d+)");

	private static final String BY_NAME = "key:";

	private GroupKeys() {
	}

	/** A chave nova; vazia se o que ela identificava não foi migrado ou se o formato é desconhecido. */
	public static Optional<String> translate(String key, Map<Long, Long> payees, Map<Long, Long> rules) {
		if (key.startsWith(BY_NAME)) {
			return key.length() > BY_NAME.length() ? Optional.of(key) : Optional.empty();
		}
		Matcher matcher = BY_ID.matcher(key);
		if (!matcher.matches()) {
			return Optional.empty();
		}
		String type = matcher.group(1);
		Map<Long, Long> ids = type.equals("payee") ? payees : rules;
		return Optional.ofNullable(ids.get(Long.parseLong(matcher.group(2)))).map(id -> type + ":" + id);
	}
}
