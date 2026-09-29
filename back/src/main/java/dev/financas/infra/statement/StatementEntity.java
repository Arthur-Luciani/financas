package dev.financas.infra.statement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Registro de persistencia de {@link dev.financas.domain.statement.Statement} (tabela
 * {@code statement}). Nunca sai de {@code infra} - mapeado por {@link StatementMapper}.
 */
@Table("statement")
record StatementEntity(@Id Long id, String account, YearMonth period, BigDecimal openingBalance,
		BigDecimal closingBalance, String fileHash, Instant importedAt) {
}
