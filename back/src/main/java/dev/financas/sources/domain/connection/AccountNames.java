package dev.financas.sources.domain.connection;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import dev.financas.ledger.domain.account.Account;
import dev.financas.sources.domain.snapshot.SourceAccount;

/**
 * O nome da conta do Livro criada para uma conta da fonte: o banco (como o usuário a reconhece), ou
 * o nome que a fonte dá; único entre todas as contas, sem caixa, como o Livro exige (o repetido
 * ganha um número).
 */
public final class AccountNames {

	private static final String FALLBACK = "Conta corrente";

	private AccountNames() {
	}

	public static String suggest(SourceAccount account, Collection<String> taken) {
		Set<String> used = taken.stream().map(AccountNames::key).collect(Collectors.toSet());
		return suggest(account, name -> used.contains(key(name)));
	}

	/** O nome sugerido, perguntando a cada tentativa se ele já é de outra conta (#558, etapa 6). */
	public static String suggest(SourceAccount account, Predicate<String> isTaken) {
		String base = firstText(account.institution(), account.name(), FALLBACK);
		String name = fit(base, "");
		for (int n = 2; isTaken.test(name); n++) {
			name = fit(base, " " + n);
		}
		return name;
	}

	private static String fit(String base, String suffix) {
		int room = Account.MAX_NAME_LENGTH - suffix.length();
		return (base.length() > room ? base.substring(0, room).strip() : base) + suffix;
	}

	private static String firstText(String... options) {
		for (String option : options) {
			if (option != null && !option.isBlank()) {
				return option.strip();
			}
		}
		throw new IllegalArgumentException("Nenhum nome");
	}

	private static String key(String name) {
		return name.strip().toLowerCase(Locale.ROOT);
	}
}
