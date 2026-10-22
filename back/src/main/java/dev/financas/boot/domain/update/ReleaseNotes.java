package dev.financas.boot.domain.update;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * As notas de uma release, do corpo que o release-please escreve: as seções ({@code ### Features})
 * com os itens ({@code * ...}), sem o cabeçalho com a data, os links do PR e do commit e a
 * formatação. As seções conhecidas ganham o nome em português.
 */
public final class ReleaseNotes {

	private static final Map<String, String> TITLES = Map.of("Features", "Novidades", "Bug Fixes", "Correções",
			"Performance Improvements", "Desempenho", "Reverts", "Desfeito");

	/** {@code ([#19](...))} e {@code ([933dc32](...))}: o PR e o commit no fim do item. */
	private static final Pattern REFERENCE = Pattern
		.compile("\\s*\\(\\[(#\\d+|[0-9a-f]{7,40})\\]\\([^)]*\\)\\)");

	private static final Pattern LINE_BREAK = Pattern.compile("\\R");

	private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");

	private ReleaseNotes() {
	}

	public record Section(String title, List<String> items) {

		public Section {
			items = List.copyOf(items);
		}
	}

	public static List<Section> parse(String body) {
		if (body == null) {
			return List.of();
		}
		List<Section> sections = new ArrayList<>();
		String title = "";
		List<String> items = new ArrayList<>();
		for (String raw : LINE_BREAK.splitAsStream(body).toList()) {
			String line = raw.strip();
			if (line.startsWith("### ")) {
				close(sections, title, items);
				String heading = line.substring(4).strip();
				title = TITLES.getOrDefault(heading, heading);
				items = new ArrayList<>();
			}
			else if (line.startsWith("* ") || line.startsWith("- ")) {
				String item = clean(line.substring(2));
				if (!item.isEmpty()) {
					items.add(item);
				}
			}
		}
		close(sections, title, items);
		return List.copyOf(sections);
	}

	private static void close(List<Section> sections, String title, List<String> items) {
		if (!items.isEmpty()) {
			sections.add(new Section(title, items));
		}
	}

	private static String clean(String item) {
		String text = REFERENCE.matcher(item).replaceAll("");
		text = LINK.matcher(text).replaceAll("$1");
		return text.replace("**", "").strip();
	}
}
