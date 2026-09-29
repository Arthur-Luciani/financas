package dev.financas.domain.statement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Extrato mensal ja importado. E a "prova" de que um mes de uma conta esta completo: os
 * saldos inicial/final permitem conferir que nao ha buraco entre um mes e o seguinte
 * (ver {@link #continuesFrom}).
 *
 * Entidade de dominio pura: sem anotacoes de Spring/JDBC.
 */
public final class Statement {

	private final Long id;
	private final String account;
	private final YearMonth period;
	private final BigDecimal openingBalance;
	private final BigDecimal closingBalance;
	private final String fileHash;
	private final Instant importedAt;

	private Statement(Long id, String account, YearMonth period, BigDecimal openingBalance,
			BigDecimal closingBalance, String fileHash, Instant importedAt) {
		this.id = id;
		this.account = Objects.requireNonNull(account, "account must not be null");
		this.period = Objects.requireNonNull(period, "period must not be null");
		this.openingBalance = Objects.requireNonNull(openingBalance, "openingBalance must not be null");
		this.closingBalance = Objects.requireNonNull(closingBalance, "closingBalance must not be null");
		this.fileHash = Objects.requireNonNull(fileHash, "fileHash must not be null");
		this.importedAt = Objects.requireNonNull(importedAt, "importedAt must not be null");
	}

	/** Cria o registro de um extrato recem-lido (ainda sem id). */
	public static Statement createNew(ParsedStatement parsed, String fileHash, Instant now) {
		return new Statement(null, parsed.account(), parsed.period(), parsed.openingBalance(),
				parsed.closingBalance(), fileHash, now);
	}

	/** Reconstroi um extrato ja existente (vindo da persistencia). */
	public static Statement reconstruct(Long id, String account, YearMonth period, BigDecimal openingBalance,
			BigDecimal closingBalance, String fileHash, Instant importedAt) {
		return new Statement(id, account, period, openingBalance, closingBalance, fileHash, importedAt);
	}

	/**
	 * {@code true} se este extrato e o mes imediatamente seguinte a {@code previous} e o
	 * saldo inicial bate com o saldo final dele - ou seja, nao ha movimentacao perdida
	 * entre os dois.
	 */
	public boolean continuesFrom(Statement previous) {
		return previous.period.plusMonths(1).equals(period)
				&& previous.closingBalance.compareTo(openingBalance) == 0;
	}

	public Long id() {
		return id;
	}

	public String account() {
		return account;
	}

	public YearMonth period() {
		return period;
	}

	public BigDecimal openingBalance() {
		return openingBalance;
	}

	public BigDecimal closingBalance() {
		return closingBalance;
	}

	public String fileHash() {
		return fileHash;
	}

	public Instant importedAt() {
		return importedAt;
	}
}
