package dev.financas.classification.infra.order;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * O esqueleto mascarado de um email (ADR-0042): o molde do {@code <body>} sem o que identifica a pessoa. Todo nó de
 * texto tem as letras trocadas por {@code a}/{@code A} (acento conta como letra) e os dígitos por {@code 9}, mantendo
 * pontuação e espaços; só ficam como estão os rótulos que o tradutor declara. De atributo, ficam apenas
 * {@code class}, {@code colspan} e {@code rowspan} (a assinatura usa as classes); {@code href}, {@code src},
 * {@code alt}, {@code title}, {@code data-*} e o resto saem. Comentários, {@code script}, {@code style} e o
 * {@code <head>} saem. A assinatura do esqueleto é a do original.
 */
final class LayoutSkeleton {

	/** As tags que o esqueleto e a assinatura ignoram. */
	static final Set<String> DROPPED = Set.of("script", "style", "noscript");

	private static final Set<String> KEPT_ATTRIBUTES = Set.of("class", "colspan", "rowspan");

	private LayoutSkeleton() {
	}

	static String of(String html, List<String> labels) {
		Document doc = Jsoup.parse(html);
		doc.head().empty();
		dropComments(doc);
		Pattern keep = labelPattern(labels);
		mask(doc.body(), keep);
		doc.outputSettings().prettyPrint(false);
		return doc.outerHtml();
	}

	private static void dropComments(Node node) {
		for (Node child : List.copyOf(node.childNodes())) {
			if (child instanceof Comment) {
				child.remove();
			}
			else {
				dropComments(child);
			}
		}
	}

	private static void mask(Element element, Pattern keep) {
		element.attributes().asList().stream().map(Attribute::getKey).filter(key -> !KEPT_ATTRIBUTES.contains(key))
			.toList().forEach(element::removeAttr);
		for (Node child : List.copyOf(element.childNodes())) {
			if (child instanceof Comment || child instanceof DataNode) {
				child.remove();
			}
			else if (child instanceof TextNode text) {
				text.text(mask(text.getWholeText(), keep));
			}
			else if (child instanceof Element nested) {
				if (DROPPED.contains(nested.normalName())) {
					nested.remove();
				}
				else {
					mask(nested, keep);
				}
			}
		}
	}

	/** Troca letras e dígitos do texto, menos os rótulos declarados. */
	static String mask(String text, List<String> labels) {
		return mask(text, labelPattern(labels));
	}

	private static String mask(String text, Pattern keep) {
		StringBuilder out = new StringBuilder();
		int from = 0;
		if (keep != null) {
			Matcher matcher = keep.matcher(text);
			while (matcher.find()) {
				out.append(blur(text.substring(from, matcher.start()))).append(matcher.group());
				from = matcher.end();
			}
		}
		return out.append(blur(text.substring(from))).toString();
	}

	private static String blur(String text) {
		StringBuilder out = new StringBuilder();
		text.codePoints().forEach(cp -> {
			if (Character.isLetter(cp)) {
				out.append(Character.isUpperCase(cp) ? 'A' : 'a');
			}
			else if (Character.isDigit(cp)) {
				out.append('9');
			}
			else {
				out.appendCodePoint(cp);
			}
		});
		return out.toString();
	}

	/** Os rótulos, os maiores primeiro, com fronteira de palavra onde o rótulo começa ou termina em letra ou dígito. */
	private static Pattern labelPattern(List<String> labels) {
		if (labels.isEmpty()) {
			return null;
		}
		String alternatives = labels.stream()
			.filter(label -> !label.isEmpty())
			.sorted(Comparator.comparingInt(String::length).reversed())
			.map(label -> {
				String before = Character.isLetterOrDigit(label.codePointAt(0)) ? "(?<![\\p{L}\\p{N}])" : "";
				String after = Character.isLetterOrDigit(label.codePointBefore(label.length())) ? "(?![\\p{L}\\p{N}])"
						: "";
				return before + Pattern.quote(label) + after;
			})
			.collect(Collectors.joining("|"));
		return alternatives.isEmpty() ? null : Pattern.compile(alternatives);
	}
}
