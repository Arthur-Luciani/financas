package dev.financas.insights.application.search;

import java.math.BigDecimal;
import java.util.List;

import dev.financas.ledger.domain.account.AccountRef;

/**
 * Port da busca sem período (ADR-0052, item 6): o filtro de favorecido ou de contrapartida vai para o banco, que
 * devolve uma página dos ids, o total e o que entra no gasto, sem ler as transações que ficam fora da página.
 */
public interface SearchRepository {

	/**
	 * O filtro que o banco aplica. Ausente (nulo) não filtra.
	 *
	 * @param payeeId       o favorecido da resolução gravada
	 * @param categoryId    a contrapartida (não removida), com as subcategorias dela
	 * @param pending       pendente de classificação (ou não)
	 * @param extraordinary marcada como extraordinária (ou não)
	 */
	record Scope(Long payeeId, Long categoryId, Boolean pending, Boolean extraordinary) {
	}

	/** Uma contrapartida não removida das transações do filtro, para o gasto. */
	record Counter(AccountRef account, BigDecimal amount) {
	}

	/** Os ids das transações do filtro, por data e id, a partir de {@code offset}, até {@code limit}. */
	List<Long> findIds(Scope scope, int offset, int limit);

	/** Quantas transações passam no filtro. */
	int count(Scope scope);

	/** As contrapartidas não removidas das transações do filtro que podem entrar no gasto (em despesa ou em "A classificar"). */
	List<Counter> spendingCounters(Scope scope);
}
