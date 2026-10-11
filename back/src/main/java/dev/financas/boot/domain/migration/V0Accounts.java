package dev.financas.boot.domain.migration;

/** As contas dos extratos do app antigo (v0) diante das contas acompanhadas do Livro. */
public final class V0Accounts {

	private V0Accounts() {
	}

	/**
	 * A conta do extrato ({@code santander:0938/01.027295-4}) é esta conta acompanhada? Compara o
	 * número da conta (o que vem depois da agência) com o fim da identificação, só pelos dígitos: o
	 * Pluggy não traz a agência e formata o número de outro jeito.
	 */
	public static boolean matches(String v0Account, String identification) {
		if (v0Account == null || identification == null) {
			return false;
		}
		String account = v0Account.substring(v0Account.lastIndexOf(':') + 1);
		String number = digits(account.substring(account.indexOf('/') + 1));
		String tracked = digits(identification);
		return !number.isEmpty() && !tracked.isEmpty() && tracked.endsWith(number);
	}

	private static String digits(String text) {
		return text.replaceAll("\\D", "");
	}
}
