package dev.financas.classification.infra.order;

import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

/**
 * O HTML do email como texto para o modelo (ADR-0044): blocos e {@code <br>} viram quebra de linha, os espaços se
 * normalizam (inclusive o não separável) e o texto é cortado em {@link #MAX_CHARS}. O conteúdo de um {@code <sup>}
 * de dois dígitos logo depois de um dígito ganha uma vírgula antes ("R$ 37<sup>48</sup>" vira "R$ 37,48"), que é como as lojas
 * escrevem os centavos.
 */
final class MailText {

	/** Teto do texto que vai ao modelo: o que passa disso não é o recibo. */
	static final int MAX_CHARS = 12_000;

	private static final String BREAK = "\u0001";

	private static final Pattern BLOCKS = Pattern.compile("p|div|tr|li|h[1-6]|table|ul|ol|section|article|blockquote|pre|hr");

	private MailText() {
	}

	static String of(String html) {
		Document doc = Jsoup.parse(html);
		doc.select("script, style, head, title").remove();
		for (Element sup : doc.select("sup")) {
			if (sup.text().matches("\\d{2}") && sup.previousSibling() instanceof TextNode before
					&& before.getWholeText().matches("(?s).*\\d")) {
				sup.before(",");
			}
		}
		doc.select("br").forEach(br -> br.after(BREAK));
		doc.select("*").stream().filter(el -> BLOCKS.matcher(el.normalName()).matches()).forEach(el -> {
			el.before(BREAK);
			el.after(BREAK);
		});
		for (Element pre : doc.select("pre")) {
			pre.textNodes().forEach(node -> node.text(node.getWholeText().replace("\n", BREAK)));
		}
		return clean(doc.text().replace(BREAK, "\n"));
	}

	/** O texto puro de um email sem HTML: entra como está, só normalizado. */
	static String ofPlain(String text) {
		return clean(text);
	}

	private static String clean(String text) {
		StringBuilder out = new StringBuilder();
		for (String line : text.replace(' ', ' ').replace('​', ' ').lines().toList()) {
			String normal = line.replaceAll("[ \\t]+", " ").strip();
			if (!normal.isEmpty()) {
				out.append(normal).append('\n');
			}
		}
		String result = out.toString().strip();
		return result.length() > MAX_CHARS ? result.substring(0, MAX_CHARS) : result;
	}
}
