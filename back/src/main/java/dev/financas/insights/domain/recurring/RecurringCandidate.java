package dev.financas.insights.domain.recurring;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;

import dev.financas.insights.domain.month.Spending;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Uma saída que pode ser recorrente (ADR-0007, item 2).
 *
 * @param date     a data da operação (ADR-0014, item 11)
 * @param amount   o gasto da transação (positivo)
 * @param groupKey a identidade do que se repete: a regra que dá nome, o favorecido ou o nome
 *                 informado ({@code rule:7}, {@code payee:3}, {@code key:…})
 * @param name     o nome mostrado
 * @param channel    o meio do lançamento de fato; nulo se não há (lançado à mão)
 * @param categoryId a categoria do gasto (a da maior parte, se dividido); nula se pendente
 */
public record RecurringCandidate(Long transactionId, LocalDate date, BigDecimal amount, String groupKey,
		String name, Channel channel, Long categoryId) {

	/**
	 * A transação como candidata: saída do dia a dia (gasto classificado ou pendente), sem
	 * extraordinário, e sem favorecido genérico (PIX Marketplace), salvo uma regra que dê nome a ela.
	 * Transferência, estorno, receita e reembolso não gastam e ficam de fora.
	 *
	 * @param groupKey    a chave de grupo da classificação ({@code Classifier.groupKeyOf}); nulo, a transação fica de fora
	 * @param generic     o favorecido (ou o nome informado) é genérico
	 * @param namedByRule uma regra dá nome à transação
	 */
	public static Optional<RecurringCandidate> of(Transaction tx, String groupKey, boolean generic,
			boolean namedByRule, String name) {
		BigDecimal spent = Spending.of(tx);
		if (groupKey == null || tx.extraordinary() || spent.signum() <= 0) {
			return Optional.empty();
		}
		if (generic && !namedByRule) {
			return Optional.empty();
		}
		Channel channel = tx.facts().isEmpty() ? null : tx.facts().getFirst().channel();
		Long categoryId = tx.counters()
			.stream()
			.filter(counter -> counter.status() != EntryStatus.REMOVED)
			.filter(counter -> counter.account().klass() == AccountClass.EXPENSE)
			.max(Comparator.comparing(Entry::amount))
			.map(counter -> counter.account().id())
			.orElse(null);
		return Optional.of(new RecurringCandidate(tx.id(), tx.date(), spent, groupKey, name, channel, categoryId));
	}
}
