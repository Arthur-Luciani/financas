package dev.financas.domain.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import dev.financas.domain.statement.StatementLine;

/**
 * Uma movimentacao da conta (gasto ou entrada), originada de uma linha de extrato
 * importado. A categoria entra numa etapa seguinte (fila de revisao + regras aprendidas).
 *
 * Entidade de dominio pura: sem anotacoes de Spring/JDBC.
 */
public final class Transaction {

	private final Long id;
	private final long statementId;
	private final int sequence;
	private final LocalDate date;
	private final LocalDate purchaseDate;
	private final TransactionKind kind;
	private final String description;
	private final String counterparty;
	private final String documentNumber;
	private final BigDecimal amount;
	private final Instant createdAt;

	private Transaction(Long id, long statementId, int sequence, LocalDate date, LocalDate purchaseDate,
			TransactionKind kind, String description, String counterparty, String documentNumber, BigDecimal amount,
			Instant createdAt) {
		this.id = id;
		this.statementId = statementId;
		this.sequence = sequence;
		this.date = Objects.requireNonNull(date, "date must not be null");
		this.purchaseDate = purchaseDate;
		this.kind = Objects.requireNonNull(kind, "kind must not be null");
		this.description = Objects.requireNonNull(description, "description must not be null");
		this.counterparty = counterparty;
		this.documentNumber = documentNumber;
		this.amount = Objects.requireNonNull(amount, "amount must not be null");
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
	}

	/**
	 * Cria a transacao a partir da linha {@code sequence} (base 0, ordem do extrato) de um
	 * extrato ja persistido.
	 */
	public static Transaction fromStatementLine(long statementId, int sequence, StatementLine line, Instant now) {
		return new Transaction(null, statementId, sequence, line.postingDate(), line.purchaseDate(), line.kind(),
				line.description(), line.counterparty(), line.documentNumber(), line.amount(), now);
	}

	/** Reconstroi uma transacao ja existente (vinda da persistencia). */
	public static Transaction reconstruct(Long id, long statementId, int sequence, LocalDate date,
			LocalDate purchaseDate, TransactionKind kind, String description, String counterparty,
			String documentNumber, BigDecimal amount, Instant createdAt) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, createdAt);
	}

	public boolean isOutflow() {
		return amount.signum() < 0;
	}

	public Long id() {
		return id;
	}

	public long statementId() {
		return statementId;
	}

	public int sequence() {
		return sequence;
	}

	public LocalDate date() {
		return date;
	}

	public LocalDate purchaseDate() {
		return purchaseDate;
	}

	public TransactionKind kind() {
		return kind;
	}

	public String description() {
		return description;
	}

	public String counterparty() {
		return counterparty;
	}

	public String documentNumber() {
		return documentNumber;
	}

	public BigDecimal amount() {
		return amount;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
