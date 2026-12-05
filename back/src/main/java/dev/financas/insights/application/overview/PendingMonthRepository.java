package dev.financas.insights.application.overview;

import java.util.Collection;
import java.util.List;

import dev.financas.insights.domain.overview.PendingMonth;

/**
 * O "A revisar" da Visão geral agregado no banco (#558, etapa 3): uma linha por mês, não por transação.
 */
public interface PendingMonthRepository {

	/**
	 * Os meses com pendente entre as transações com lançamento nas contas, como {@code Overview.toReview} os conta: as
	 * que têm contrapartida não removida em "A classificar", quantas por mês e a saída delas; por mês.
	 */
	List<PendingMonth> pendingMonths(Collection<Long> accountIds);
}
