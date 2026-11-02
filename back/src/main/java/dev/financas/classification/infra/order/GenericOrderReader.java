package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeVisitor;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.ReadOrder;

/**
 * O fallback para o email de um remetente sem tradutor (ADR-0042, item 5): lê o total do pedido onde o texto do HTML
 * o põe ao lado de um rótulo de total, sem tradutor, sem LLM e sem schema.org.
 *
 * Heurística: o total de um email sem tradutor é o valor que aparece junto a um rótulo de total (docs/heuristicas.md).
 * Vale o valor em reais que vem depois de "total pago", "valor total", "total", "você pagou", "pagamento" ou
 * "valor" (sem diferença de caixa e acento) no mesmo trecho de texto ou no começo do seguinte; com mais de um, vale o
 * do rótulo mais forte, nessa ordem, e o primeiro dele. A loja é o nome de exibição do remetente ou, sem ele, o
 * domínio sem prefixos técnicos; o item é o assunto sem "Seu pedido", "Pedido #…" e "foi confirmado", ou a loja se
 * nada sobrar. Email sem valor perto de rótulo (newsletter, promoção) não é lido.
 */
@Component
class GenericOrderReader {

	static final String NAME = "generic";

	/** Os rótulos, do mais forte ao mais fraco; já sem acento e em minúsculas. */
	private static final List<String> LABELS = List.of("total pago", "valor total", "total", "voce pagou",
			"pagamento", "valor");

	private static final int GAP = 40;

	private static final Pattern MONEY = Pattern.compile(ReceiptText.MONEY, Pattern.CASE_INSENSITIVE);

	private static final List<String> TECHNICAL = List.of("noreply", "no-reply", "naoresponda", "nao-responder", "t",
			"mail", "email");

	private static final Pattern SUBJECT_SUFFIX = Pattern.compile(
			"(?i)[\\s:\\-–]*\\b(?:foi|est[aá]|ser[aá])\\s+(?:confirmad[oa]|aprovad[oa]|recebid[oa]|realizad[oa]|finalizad[oa]|a caminho).*$");

	private static final String NUMBER = "(?:\\s*(?:n[º°o]\\.?\\s*)?#?\\s*\\d[\\w\\-]*)";

	private static final Pattern SUBJECT_PREFIX = Pattern.compile("(?i)^\\s*(?:(?:re|fwd?|enc)\\s*:\\s*|"
			+ "(?:(?:seu|sua)\\s+(?:pedido|compra)\\b|(?:confirma[cç][aã]o|recibo)\\s+d[eoa]\\s+(?:pedido|compra)\\b)" + NUMBER + "?(?:\\s+confirmad[oa]\\b)?[\\s:\\-–]*|"
			+ "(?:pedido|compra)" + NUMBER + "(?:\\s+confirmad[oa]\\b)?[\\s:\\-–]*)");

	/** O pedido que o email diz, ou vazio quando nenhum valor aparece perto de um rótulo de total. */
	Optional<ReadOrder> read(MailMessage message) {
		Optional<BigDecimal> total = total(Jsoup.parse(message.html()));
		if (total.isEmpty()) {
			return Optional.empty();
		}
		String store = store(message.sender());
		if (store.isEmpty()) {
			return Optional.empty();
		}
		List<String> items = List.of(item(message.subject(), store));
		Order order = new Order(store, null, message.sentOn(), total.get(), null, items);
		return Optional.of(new ReadOrder(order, NAME, message.messageId()));
	}

	private static Optional<BigDecimal> total(Document doc) {
		List<String> blocks = blocks(doc);
		for (String label : LABELS) {
			Pattern labelPattern = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(label) + "(?![a-z0-9])");
			Pattern inBlock = Pattern.compile(
					"(?<![a-z0-9])" + Pattern.quote(label) + "(?![a-z0-9])[^$]{0," + GAP + "}?" + ReceiptText.MONEY,
					Pattern.CASE_INSENSITIVE);
			for (int i = 0; i < blocks.size(); i++) {
				Matcher same = inBlock.matcher(blocks.get(i));
				if (same.find()) {
					return Optional.of(ReceiptText.money(same.group(1), same.group(2)));
				}
				if (i + 1 < blocks.size() && endsWithLabel(blocks.get(i), labelPattern)) {
					Matcher next = MONEY.matcher(blocks.get(i + 1));
					if (next.find() && next.start() <= GAP) {
						return Optional.of(ReceiptText.money(next.group(1), next.group(2)));
					}
				}
			}
		}
		return Optional.empty();
	}

	/** O rótulo está no trecho e nenhum valor vem depois dele nele? */
	private static boolean endsWithLabel(String block, Pattern label) {
		Matcher matcher = label.matcher(block);
		int end = -1;
		while (matcher.find()) {
			end = matcher.end();
		}
		return end >= 0 && !MONEY.matcher(block.substring(end)).find();
	}

	/** Os trechos de texto do corpo, na ordem do documento, sem acento e em minúsculas. */
	private static List<String> blocks(Document doc) {
		List<String> blocks = new ArrayList<>();
		if (doc.body() == null) {
			return blocks;
		}
		doc.body().traverse(new NodeVisitor() {
			@Override
			public void head(Node node, int depth) {
				if (node instanceof TextNode text) {
					String clean = fold(ReceiptText.clean(text.text()));
					if (!clean.isEmpty()) {
						blocks.add(clean);
					}
				}
			}

			@Override
			public void tail(Node node, int depth) {
			}
		});
		return blocks;
	}

	private static String fold(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
	}

	static String store(String sender) {
		try {
			InternetAddress[] parsed = InternetAddress.parse(sender);
			if (parsed.length == 0) {
				return "";
			}
			String personal = parsed[0].getPersonal();
			if (personal != null && !personal.isBlank() && !TECHNICAL.contains(fold(personal.strip()))) {
				return ReceiptText.clean(personal);
			}
			String address = parsed[0].getAddress();
			int at = address == null ? -1 : address.lastIndexOf('@');
			if (at < 0) {
				return "";
			}
			List<String> labels = new ArrayList<>(List.of(address.substring(at + 1).toLowerCase(Locale.ROOT).split("\\.")));
			while (labels.size() > 2 && TECHNICAL.contains(labels.getFirst())) {
				labels.removeFirst();
			}
			return String.join(".", labels);
		}
		catch (AddressException e) {
			return "";
		}
	}

	static String item(String subject, String store) {
		String text = ReceiptText.clean(subject == null ? "" : subject);
		text = SUBJECT_SUFFIX.matcher(text).replaceFirst("");
		String previous;
		do {
			previous = text;
			text = SUBJECT_PREFIX.matcher(text).replaceFirst("");
		}
		while (!text.equals(previous));
		text = text.strip();
		return text.isEmpty() ? store : text;
	}
}
