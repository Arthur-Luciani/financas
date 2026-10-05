package dev.financas.infra.transaction;

import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/** Mapeamento domain.Transaction <-> TransactionEntity, so via construtor/factory. */
final class TransactionMapper {

	private TransactionMapper() {
	}

	static TransactionEntity toEntity(Transaction transaction) {
		Resolution r = transaction.resolution();
		return new TransactionEntity(transaction.id(), transaction.statementId(), transaction.sequence(),
				transaction.date(), transaction.purchaseDate(), transaction.kind(), transaction.description(),
				transaction.counterparty(), transaction.documentNumber(), transaction.amount(),
				transaction.categoryId(), transaction.categorySource(), transaction.extraordinary(),
				transaction.note(), transaction.title(), transaction.rawText(), transaction.createdAt(),
				r == null ? null : r.payeeId(), r == null ? null : r.payeeName(), r == null ? null : r.name(),
				r == null ? null : r.nameSource(), r == null ? null : r.nameRuleId(),
				r == null ? null : r.categoryRuleId(), r == null ? null : r.extraordinaryRuleId());
	}

	static Transaction toDomain(TransactionEntity entity) {
		return Transaction.reconstruct(entity.id(), entity.statementId(), entity.lineNumber(), entity.postedOn(),
				entity.purchasedOn(), entity.kind(), entity.description(), entity.counterparty(),
				entity.documentNumber(), entity.amount(), entity.categoryId(), entity.categorySource(),
				entity.extraordinary(), entity.note(), entity.title(), entity.rawText(), entity.createdAt(),
				resolution(entity));
	}

	/** Nula enquanto a transacao nao foi resolvida (nova no lote, ou antes da V16). */
	private static Resolution resolution(TransactionEntity entity) {
		if (entity.name() == null) {
			return null;
		}
		return new Resolution(entity.payeeId(), entity.payeeName(), entity.name(), entity.nameSource(),
				entity.nameRuleId(), entity.categoryRuleId(), entity.extraordinaryRuleId());
	}
}
