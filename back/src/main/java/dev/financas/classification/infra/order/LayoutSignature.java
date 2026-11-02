package dev.financas.classification.infra.order;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/**
 * A assinatura do layout de um email (ADR-0042): a sequência de tags e classes do {@code <body>}, sem texto e sem
 * atributos além das classes, em SHA-256 (os 16 primeiros caracteres hexadecimais). {@code script} e {@code style}
 * não contam, porque o esqueleto mascarado ({@link LayoutSkeleton}) os tira e a assinatura do esqueleto tem de ser a
 * do original. Dois emails da mesma loja com o mesmo molde têm a mesma assinatura, seja qual for o texto.
 */
final class LayoutSignature {

	private static final int LENGTH = 16;

	private LayoutSignature() {
	}

	static String of(String html) {
		StringBuilder shape = new StringBuilder();
		append(Jsoup.parse(html).body(), shape);
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(shape.toString().getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest).substring(0, LENGTH);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void append(Element element, StringBuilder shape) {
		shape.append('<').append(element.normalName());
		for (String name : element.classNames()) {
			shape.append('.').append(name);
		}
		shape.append('>');
		for (Element child : element.children()) {
			if (!LayoutSkeleton.DROPPED.contains(child.normalName())) {
				append(child, shape);
			}
		}
		shape.append('/');
	}
}
