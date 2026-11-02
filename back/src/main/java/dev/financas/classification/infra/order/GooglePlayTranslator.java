package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;

/**
 * O recibo do Google Play: a linha "Item / Preço" (o produto como o recibo escreve, sem o "Assinatura com renovação")
 * e o "Total: R$ …", que pode vir com o sufixo "/mês". O aviso de cancelamento e os outros emails do remetente não
 * são recibo.
 */
@Component
class GooglePlayTranslator implements OrderTranslator {

	static final String NAME = "google-play";

	private static final Pattern PRICE_ONLY = Pattern.compile("^" + ReceiptText.MONEY + "(?:\\s*/\\s*\\S+)?$");

	@Override
	public String store() {
		return "Google Play";
	}

	@Override
	public java.util.List<String> labels() {
		return java.util.List.of("Total", "Número do pedido", "R$");
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public boolean handles(MailMessage message) {
		return message.sender().toLowerCase(Locale.ROOT).contains("googleplay-noreply@google.com");
	}

	@Override
	public Optional<Order> translate(MailMessage message) {
		Document doc = Jsoup.parse(message.html());
		String text = ReceiptText.clean(doc.text());
		Matcher total = Pattern.compile("(?<![\\p{L}\\d])Total\\s*:\\s*" + ReceiptText.MONEY).matcher(text);
		if (!total.find()) {
			return Optional.empty();
		}
		String item = null;
		for (Element row : doc.select("tr")) {
			Element price = row.children().size() == 2 ? row.child(1) : null;
			Element name = row.children().size() == 2 ? row.child(0) : null;
			if (price != null && name != null && PRICE_ONLY.matcher(ReceiptText.clean(price.text())).matches()
					&& !ReceiptText.clean(name.text()).isEmpty()
					&& !ReceiptText.clean(name.text()).startsWith("Total")) {
				item = ReceiptText.clean(name.text());
				break;
			}
		}
		if (item == null) {
			return Optional.empty();
		}
		BigDecimal amount = ReceiptText.money(total.group(1), total.group(2));
		return Optional.of(new Order("Google Play", ReceiptText.tokenAfter(text, "Número do pedido").orElse(null),
				message.sentOn(), amount, null, List.of(item)));
	}
}
