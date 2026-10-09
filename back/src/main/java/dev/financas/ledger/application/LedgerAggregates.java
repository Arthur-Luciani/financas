package dev.financas.ledger.application;

/** Os nomes dos agregados do Livro no histórico. Gravados no banco: nunca mudam. */
public final class LedgerAggregates {

	public static final String TRANSACTION = "transaction";

	public static final String ACCOUNT = "account";

	private LedgerAggregates() {
	}
}
