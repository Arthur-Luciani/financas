package dev.financas.infra.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.NameSource;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Registro de persistencia de {@link dev.financas.domain.transaction.Transaction}
 * (tabela {@code bank_transaction}). Nunca sai de {@code infra} - mapeado por
 * {@link TransactionMapper}.
 */
@Table("bank_transaction")
record TransactionEntity(@Id Long id, long statementId, int lineNumber, LocalDate postedOn, LocalDate purchasedOn,
		TransactionKind kind, String description, String counterparty, String documentNumber, BigDecimal amount,
		Long categoryId, CategorySource categorySource, boolean extraordinary, String note, String title,
		String rawText, Instant createdAt, Long payeeId, String payeeName, String name, NameSource nameSource,
		Long nameRuleId, Long categoryRuleId, Long extraordinaryRuleId) {
}
