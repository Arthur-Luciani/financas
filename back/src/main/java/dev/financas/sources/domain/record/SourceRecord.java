package dev.financas.sources.domain.record;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Registro de origem (ADR-0014, item 8): o dado bruto como chegou da fonte (o JSON do Pluggy), com
 * o id externo e o vínculo com o lançamento de fato que ele gerou ou revisou. Imutável: a versão
 * nova de uma transação é um registro novo, e o mesmo conteúdo outra vez não é versão nova.
 *
 * @param id         nulo enquanto não gravado
 * @param providerId o id na instituição, quando a fonte informa
 * @param digest     SHA-256 do payload: o que diz se é a mesma versão
 * @param entryId    o lançamento de fato; nulo numa conta e antes do vínculo
 */
public record SourceRecord(Long id, long connectionId, RecordKind kind, String externalId, String providerId,
		String payload, String digest, Instant receivedAt, Long entryId) {

	public SourceRecord {
		Objects.requireNonNull(kind, "kind must not be null");
		Objects.requireNonNull(externalId, "externalId must not be null");
		if (payload == null || payload.isBlank()) {
			throw new IllegalArgumentException("O registro de origem guarda o dado como chegou");
		}
		Objects.requireNonNull(digest, "digest must not be null");
		Objects.requireNonNull(receivedAt, "receivedAt must not be null");
		if (entryId != null && kind != RecordKind.TRANSACTION) {
			throw new IllegalStateException("Só o registro de uma transação se vincula a um lançamento");
		}
	}

	/** O que acabou de chegar da fonte, ainda sem vínculo. */
	public static SourceRecord received(long connectionId, RecordKind kind, String externalId, String providerId,
			String payload, Instant receivedAt) {
		String digest = payload == null ? "" : digestOf(payload);
		return new SourceRecord(null, connectionId, kind, externalId, providerId, payload, digest, receivedAt, null);
	}

	/** O mesmo dado da mesma coisa, da mesma conexão: não é versão nova. */
	public boolean sameVersionAs(SourceRecord other) {
		return connectionId == other.connectionId && kind == other.kind && externalId.equals(other.externalId)
				&& digest.equals(other.digest);
	}

	public SourceRecord linkedTo(long newEntryId) {
		return new SourceRecord(id, connectionId, kind, externalId, providerId, payload, digest, receivedAt, newEntryId);
	}

	public SourceRecord withId(Long newId) {
		return new SourceRecord(newId, connectionId, kind, externalId, providerId, payload, digest, receivedAt, entryId);
	}

	private static String digestOf(String payload) {
		try {
			MessageDigest sha = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(sha.digest(payload.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 indisponível na JVM", e);
		}
	}
}
