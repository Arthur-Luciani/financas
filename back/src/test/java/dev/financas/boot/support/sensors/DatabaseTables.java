package dev.financas.boot.support.sensors;

import java.util.Map;

/**
 * As tabelas do banco do Cofre para o sensor do plano (ADR-0052, item 1): as que crescem com o histórico, onde o
 * {@code SCAN} é achado, e os cadastros, que ficam do tamanho do que a pessoa cadastrou. Cada tabela leva o motivo.
 * Toda tabela do banco-modelo está em exatamente uma das duas listas: a tabela nova reprova o build até ser
 * classificada ({@code DatabaseTablesTest}).
 */
public final class DatabaseTables {

	/** Crescem com o histórico: a cada mês importado, sincronizado ou decidido. */
	public static final Map<String, String> GROWING = Map.ofEntries(
			Map.entry("ledger_transaction", "uma linha por transação do livro"),
			Map.entry("entry", "os lançamentos, dois ou mais por transação"),
			Map.entry("transaction_resolution", "a decisão tomada para cada transação"),
			Map.entry("review_mark", "a marca de revisão de cada transação revista"),
			Map.entry("source_record", "um registro por movimento vindo da fonte"),
			Map.entry("balance_assertion", "as âncoras de saldo, a cada sincronização"),
			Map.entry("aggregate_change", "o antes e o depois de cada alteração do histórico"),
			Map.entry("change_set", "uma linha por alteração do histórico"),
			Map.entry("event_publication", "um registro por evento de domínio publicado"),
			Map.entry("order_search", "uma busca por pedido no email, por transação"),
			Map.entry("company", "uma empresa por CNPJ visto nos extratos"));

	/** Cadastros: crescem com o que a pessoa cadastra ou dispensa, não com o tempo. */
	public static final Map<String, String> CATALOG = Map.ofEntries(
			Map.entry("account", "as contas e as categorias do plano de contas"),
			Map.entry("payee", "os favorecidos"),
			Map.entry("payee_identifier", "os identificadores de cada favorecido"),
			Map.entry("rule", "as regras de classificação"),
			Map.entry("source_account", "as contas de cada conexão com a fonte"),
			Map.entry("source_connection", "as conexões com a fonte"),
			Map.entry("payee_merge_dismissed", "as sugestões de juntar favorecidos dispensadas"),
			Map.entry("rule_suggestion_dismissed", "as sugestões de regra dispensadas"),
			Map.entry("join_suggestion_dismissed", "as sugestões de juntar transações dispensadas"),
			Map.entry("recurring_dismissed", "os recorrentes dispensados"),
			Map.entry("one_time_task", "as tarefas que rodam uma vez"));

	private DatabaseTables() {
	}

	/** A tabela cresce com o histórico ({@link #GROWING}). */
	public static boolean grows(String table) {
		return GROWING.containsKey(table);
	}

}
