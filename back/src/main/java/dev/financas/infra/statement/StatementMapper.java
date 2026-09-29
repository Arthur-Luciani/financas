package dev.financas.infra.statement;

import dev.financas.domain.statement.Statement;

/** Mapeamento domain.Statement <-> StatementEntity, so via construtor/factory. */
final class StatementMapper {

	private StatementMapper() {
	}

	static StatementEntity toEntity(Statement statement) {
		return new StatementEntity(statement.id(), statement.account(), statement.period(),
				statement.openingBalance(), statement.closingBalance(), statement.fileHash(), statement.importedAt());
	}

	static Statement toDomain(StatementEntity entity) {
		return Statement.reconstruct(entity.id(), entity.account(), entity.period(), entity.openingBalance(),
				entity.closingBalance(), entity.fileHash(), entity.importedAt());
	}
}
