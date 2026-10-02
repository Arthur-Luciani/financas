package dev.financas.infra.transaction;

import dev.financas.domain.transaction.Transaction;

/** Mapeamento domain.Transaction <-> TransactionEntity, so via construtor/factory. */
final class TransactionMapper {

	private TransactionMapper() {
	}

	static TransactionEntity toEntity(Transaction transaction) {
		return new TransactionEntity(transaction.id(), transaction.statementId(), transaction.sequence(),
				transaction.date(), transaction.purchaseDate(), transaction.kind(), transaction.description(),
				transaction.counterparty(), transaction.documentNumber(), transaction.amount(),
				transaction.categoryId(), transaction.categorySource(), transaction.extraordinary(),
				transaction.note(), transaction.title(), transaction.rawText(), transaction.createdAt());
	}

	static Transaction toDomain(TransactionEntity entity) {
		return Transaction.reconstruct(entity.id(), entity.statementId(), entity.lineNumber(), entity.postedOn(),
				entity.purchasedOn(), entity.kind(), entity.description(), entity.counterparty(),
				entity.documentNumber(), entity.amount(), entity.categoryId(), entity.categorySource(),
				entity.extraordinary(), entity.note(), entity.title(), entity.rawText(), entity.createdAt());
	}
}
