package dev.financas.application.history;

import java.time.Instant;
import java.util.List;

import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.Transaction;

/**
 * Um lote do historico: uma acao do usuario ou do app e tudo o que ela mudou (ADR-0010).
 *
 * @param summary texto para a tela ("Revisão: Futebol → Hobbies › Futebol")
 * @param undoes  o lote que este desfaz; nulo se nao e um desfazer
 */
public record ChangeBatch(Instant at, ChangeCause cause, String summary, Long undoes,
		List<TransactionChange> transactions, List<PayeeChange> payees, List<RuleChange> rules,
		List<FactChange> facts) {

	/** As decisoes de uma transacao antes e depois do lote. */
	public record TransactionChange(long transactionId, TransactionDecision before, TransactionDecision after) {
	}

	/**
	 * O cadastro de um favorecido antes e depois do lote.
	 *
	 * @param before nulo = foi criado no lote
	 * @param after  nulo = deixou de existir (juntado em outro ou apagado)
	 */
	public record PayeeChange(long payeeId, Payee before, Payee after) {
	}

	/**
	 * Uma regra antes e depois do lote (ADR-0012), com a prioridade.
	 *
	 * @param before nula = foi criada no lote
	 * @param after  nula = foi excluida
	 */
	public record RuleChange(long ruleId, Rule before, Rule after) {
	}

	/**
	 * Os fatos de uma transacao antes e depois do lote (reprocessar, ADR-0010), como
	 * fotografia completa (fatos e decisoes).
	 *
	 * @param before nulo = a linha entrou no lote
	 * @param after  nulo = a linha saiu no lote
	 */
	public record FactChange(long transactionId, Transaction before, Transaction after) {
	}
}
