package dev.financas.classification.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

import dev.financas.classification.domain.Stamp;

/** O carimbo nas colunas {@code created_at} e {@code updated_at} (ISO-8601, UTC); sem {@code updated_at}, sem carimbo. */
public final class StampColumns {

	private StampColumns() {
	}

	public static String createdAt(Stamp stamp) {
		return stamp == null || stamp.createdAt() == null ? null : stamp.createdAt().toString();
	}

	public static String updatedAt(Stamp stamp) {
		return stamp == null ? null : stamp.updatedAt().toString();
	}

	public static Stamp read(ResultSet rs) throws SQLException {
		String updated = rs.getString("updated_at");
		if (updated == null) {
			return null;
		}
		String created = rs.getString("created_at");
		return new Stamp(created == null ? null : Instant.parse(created), Instant.parse(updated));
	}
}
