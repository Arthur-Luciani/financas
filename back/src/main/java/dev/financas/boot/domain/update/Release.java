package dev.financas.boot.domain.update;

import java.util.Objects;
import java.util.Set;

/**
 * Uma release publicada, como a lista de releases a mostra: a tag, se é rascunho ou pré-release, o
 * corpo (as notas) e os nomes dos arquivos anexados.
 */
public record Release(String tag, boolean draft, boolean prerelease, String body, Set<String> assets) {

	public Release {
		Objects.requireNonNull(tag, "tag");
		body = body == null ? "" : body;
		assets = Set.copyOf(assets);
	}
}
