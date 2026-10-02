package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.payee.PayeeRule;
import dev.financas.domain.transaction.Counterparty;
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
 * @param name              o nome para a tela: o dado pelo usuario, o da regra do
 *                          favorecido que casou, o apelido ou o que o extrato diz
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
 * @param matchedRule       a regra com condicao do favorecido que esta transacao segue
 *                          (a sidebar abre ela para editar); nula se nenhuma casa
 */
public record TransactionResponse(long id, LocalDate date, LocalDate purchaseDate, String kind, String description,
		String counterparty, BigDecimal amount, Long categoryId, String categorySource, boolean extraordinary,
		String counterpartyKey, boolean rememberByDefault, String note, String title, String name,
		String payeeName, String originalName, String nameSource, Long payeeId, boolean genericPayee,
		String rawText, MatchedRule matchedRule) {

	/** A condicao e o resultado da regra que casou. */
	public record MatchedRule(PayeeRule.Direction direction, BigDecimal amountMin, BigDecimal amountMax,
			String description, String title, Long categoryId) {

		static MatchedRule of(PayeeRule r) {
			return new MatchedRule(r.direction(), r.amountMin(), r.amountMax(), r.description(), r.title(),
					r.categoryId());
		}
	}

	public static TransactionResponse from(Transaction transaction, PayeeBook book) {
		PayeeBook.Name name = book.nameOf(transaction);
		String key = transaction.counterpartyKey();
		return new TransactionResponse(transaction.id(), transaction.date(), transaction.purchaseDate(),
				transaction.kind().name(), transaction.description(), transaction.counterparty(),
				transaction.amount(), transaction.categoryId(),
				transaction.categorySource() == null ? null : transaction.categorySource().name(),
				transaction.extraordinary(), key, transaction.remembersByDefault(), transaction.note(),
				transaction.title(), name.name(), name.payeeName(), transaction.originalName(), name.source().name(),
				book.of(transaction).map(Payee::id).orElse(null),
				book.of(transaction).map(Payee::isGeneric).orElse(Counterparty.isGeneric(key)), transaction.rawText(),
				book.of(transaction).flatMap(p -> p.ruleFor(transaction)).map(MatchedRule::of).orElse(null));
	}
}
