package dev.financas.boot.domain.migration;

/** As contas do app antigo (v0) diante das contas acompanhadas do Livro. */
public final class V0Accounts {

	private V0Accounts() {
	}

	/**
	 * A conta antiga, pelo número ({@code 01.027295-4}), é esta conta acompanhada? Compara só os
	 * dígitos, com o número no fim da identificação: a fonte não traz a agência e formata o número de
	 * outro jeito.
	 */
	public static boolean matches(String accountNumber, String identification) {
		if (accountNumber == null || identification == null) {
			return false;
		}
		String number = digits(accountNumber);
		String tracked = digits(identification);
		return !number.isEmpty() && !tracked.isEmpty() && tracked.endsWith(number);
	}

	private static String digits(String text) {
		return text.replaceAll("\\D", "");
	}
}
