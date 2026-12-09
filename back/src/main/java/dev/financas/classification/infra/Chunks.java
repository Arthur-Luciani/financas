package dev.financas.classification.infra;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Em pedaços de tamanho fixo, para o {@code IN (…)} e a lista {@code VALUES} não passarem do teto do SQLite. */
public final class Chunks {

	/** Quantos valores (ids ou chaves) por consulta. */
	public static final int SIZE = 400;

	private Chunks() {
	}

	/** Os pedaços de {@code values}, na ordem, de até {@code size} cada; nenhum se não há valor. */
	public static <T> List<List<T>> of(Collection<T> values, int size) {
		List<T> all = List.copyOf(values);
		List<List<T>> chunks = new ArrayList<>();
		for (int from = 0; from < all.size(); from += size) {
			chunks.add(all.subList(from, Math.min(all.size(), from + size)));
		}
		return chunks;
	}

	public static <T> List<List<T>> of(Collection<T> values) {
		return of(values, SIZE);
	}
}
