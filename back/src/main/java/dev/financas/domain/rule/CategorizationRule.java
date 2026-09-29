package dev.financas.domain.rule;

import java.time.Instant;
import java.util.Objects;

/**
 * Regra aprendida com a revisao: toda transacao com este favorecido (chave normalizada,
 * ver {@code domain.transaction.Counterparty}) vai para esta categoria.
 *
 * Entidade de dominio pura: sem anotacoes de Spring/JDBC.
 */
public final class CategorizationRule {

	private final Long id;
	private final String counterpartyKey;
	private final long categoryId;
	private final Instant createdAt;
	private final Instant updatedAt;

	private CategorizationRule(Long id, String counterpartyKey, long categoryId, Instant createdAt,
			Instant updatedAt) {
		this.id = id;
		this.counterpartyKey = Objects.requireNonNull(counterpartyKey, "counterpartyKey must not be null");
		this.categoryId = categoryId;
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
		this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
	}

	public static CategorizationRule createNew(String counterpartyKey, long categoryId, Instant now) {
		return new CategorizationRule(null, counterpartyKey, categoryId, now, now);
	}

	public static CategorizationRule reconstruct(Long id, String counterpartyKey, long categoryId, Instant createdAt,
			Instant updatedAt) {
		return new CategorizationRule(id, counterpartyKey, categoryId, createdAt, updatedAt);
	}

	/** A mesma regra apontando para outra categoria (correcao feita pelo usuario). */
	public CategorizationRule withCategory(long categoryId, Instant now) {
		return new CategorizationRule(id, counterpartyKey, categoryId, createdAt, now);
	}

	public Long id() {
		return id;
	}

	public String counterpartyKey() {
		return counterpartyKey;
	}

	public long categoryId() {
		return categoryId;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
