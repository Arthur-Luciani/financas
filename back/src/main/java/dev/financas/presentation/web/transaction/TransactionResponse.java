package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import dev.financas.application.rule.RuleView;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/**
 * DTO de saida de uma transacao.
 *
 * @param counterpartyKey   favorecido normalizado (chave das regras); nulo sem favorecido
 * @param rememberByDefault falso para favorecido generico ou pessoa: a tela sugere
 *                          corrigir item a item em vez de mexer no cadastro
 * @param note              anotacao do usuario ("aula de bateria"); nula se nao ha
 * @param title             nome dado pelo usuario a esta transacao ("Churrasco"); nulo se
 *                          nao ha
 * @param name              o nome para a tela: o dado pelo usuario, o da regra que
 *                          casou, o apelido ou o que o extrato diz
 * @param payeeName         o nome do favorecido: o apelido ou o do extrato
 * @param originalName      o que o extrato diz: favorecido, a descricao se nao ha
 *                          favorecido, ou "Rendimento da aplicacao"
 * @param nameSource        de onde veio {@code name}: {@code MANUAL}, {@code RULE},
 *                          {@code NICKNAME} ou {@code ORIGINAL}
 * @param payeeId           favorecido cadastrado; nulo se a chave nao tem cadastro
 * @param genericPayee      favorecido generico (PIX Marketplace): nao pode ter categoria
 *                          padrao
 * @param rawText           as linhas do extrato desta movimentacao, como sairam do PDF;
 *                          nulo nos meses importados antes de guardar
 * @param matchedRule       a regra que esta transacao segue: a que da a categoria, senao a
 *                          do nome, senao a do extraordinario (a sidebar abre ela para
 *                          editar); nula se nenhuma casa
 * @param nameRuleId        a regra que da o nome, se nao e a mesma de {@code matchedRule}
 */
public record TransactionResponse(long id, LocalDate date, LocalDate purchaseDate, String kind, String description,
		String counterparty, BigDecimal amount, Long categoryId, String categorySource, boolean extraordinary,
		String counterpartyKey, boolean rememberByDefault, String note, String title, String name,
		String payeeName, String originalName, String nameSource, Long payeeId, boolean genericPayee,
		String rawText, RuleView matchedRule, Long nameRuleId) {

	/**
	 * Le o que esta gravado na transacao ({@link Resolution}); o cadastro so empresta a regra
	 * (para a prosa) e o favorecido. Uma transacao ainda sem resolucao (nova, no meio do lote
	 * que a criou) e resolvida aqui.
	 */
	public static TransactionResponse from(Transaction transaction, Classifier classifier) {
		Resolution r = transaction.resolution() != null ? transaction.resolution() : classifier.resolve(transaction);
		String key = transaction.counterpartyKey();
		Optional<Payee> payee = classifier.payees().byId(r.payeeId());
		Long followedId = r.followedRuleId();
		Long nameRuleId = r.nameRuleId() != null && !r.nameRuleId().equals(followedId) ? r.nameRuleId() : null;
		return new TransactionResponse(transaction.id(), transaction.date(), transaction.purchaseDate(),
				transaction.kind().name(), transaction.description(), transaction.counterparty(),
				transaction.amount(), transaction.categoryId(),
				transaction.categorySource() == null ? null : transaction.categorySource().name(),
				transaction.extraordinary(), key, transaction.remembersByDefault(), transaction.note(),
				transaction.title(), r.name(), r.payeeName(), transaction.originalName(), r.nameSource().name(),
				r.payeeId(), payee.map(Payee::isGeneric).orElse(Counterparty.isGeneric(key)), transaction.rawText(),
				classifier.rule(followedId).map(RuleView::of).orElse(null), nameRuleId);
	}
}
