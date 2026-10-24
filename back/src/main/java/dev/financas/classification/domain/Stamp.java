package dev.financas.classification.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Quando um item do cadastro (regra, favorecido) foi criado e mudado pela última vez (ADR-0033, item 3): só
 * para mostrar e conferir; quem decide o que uma mudança alcança é o estado da transação, não a data.
 *
 * @param createdAt quando foi criado; nulo se antes das datas (mudado depois delas)
 * @param updatedAt quando o que ele decide mudou pela última vez; na criação, o mesmo instante
 */
public record Stamp(Instant createdAt, Instant updatedAt) {

	public Stamp {
		Objects.requireNonNull(updatedAt, "updatedAt must not be null");
		if (createdAt != null && updatedAt.isBefore(createdAt)) {
			throw new IllegalArgumentException("A mudança não pode ser antes da criação");
		}
	}

	/** O carimbo de quem nasce agora. */
	public static Stamp createdAt(Instant now) {
		return new Stamp(now, now);
	}

	/** O mesmo, mudado agora; sem carimbo (de antes das datas), só a mudança. */
	public static Stamp changed(Stamp stamp, Instant now) {
		Instant created = stamp == null ? null : stamp.createdAt;
		return new Stamp(created, created != null && now.isBefore(created) ? created : now);
	}
}
