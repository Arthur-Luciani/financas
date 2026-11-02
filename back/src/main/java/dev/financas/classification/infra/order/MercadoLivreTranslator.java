package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.ArrayList;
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
 * O recibo do Mercado Livre: "Você comprou {item}", "Você comprou de {vendedor}" (fora), "Você pagou R$ {inteiro}
 * <sup>{centavos}</sup>" e, no cartão parcelado, "Você pagou {n}x R$ …" com o "Total R$ …" (o gasto é a parcela). A
 * loja é "Mercado Livre"; o item é só o produto. O aviso de envio e os outros emails do remetente não são recibo.
 */
@Component
class MercadoLivreTranslator implements OrderTranslator {

	static final String NAME = "mercado-livre";

	private static final Pattern PAID = Pattern.compile("^Você pagou (?:(\\d+)x\\s*)?R\\$\\s*([\\d.]*\\d)(?:,(\\d{2}))?");

	private static final Pattern TOTAL = Pattern.compile("^Total\\s*R\\$\\s*([\\d.]*\\d)(?:,(\\d{2}))?");

	private static final Pattern PURCHASE_LINK = Pattern.compile("my_purchases/(\\d+)");

	private static final String BOUGHT = "Você comprou ";

	private static final String BOUGHT_FROM = "Você comprou de ";

	@Override
	public String store() {
		return "Mercado Livre";
	}

	@Override
	public java.util.List<String> labels() {
		return java.util.List.of("Você comprou de", "Você comprou", "Você pagou", "Total", "R$");
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public boolean handles(MailMessage message) {
		return message.sender().toLowerCase(Locale.ROOT).contains("mercadolivre.com");
	}

	@Override
	public Optional<Order> translate(MailMessage message) {
		Document doc = Jsoup.parse(message.html());
		// os centavos vêm em <sup>: sem a vírgula na frente, "R$" + "42" + "90" viraria "R$4290"
		for (Element cents : doc.select("sup")) {
			if (cents.text().matches("\\d{2}")) {
				cents.prependText(",");
			}
		}
		List<String> items = new ArrayList<>();
		BigDecimal paid = null;
		BigDecimal installment = null;
		BigDecimal total = null;
		for (Element block : doc.select("p, h1, h2, h3, li, td, div")) {
			if (hasBlockChild(block)) {
				continue;
			}
			String text = block.text().strip();
			if (text.startsWith(BOUGHT) && !text.startsWith(BOUGHT_FROM)) {
				String item = text.substring(BOUGHT.length()).strip();
				if (!item.isEmpty() && !items.contains(item)) {
					items.add(item);
				}
				continue;
			}
			Matcher payment = PAID.matcher(text);
			if (payment.find() && paid == null) {
				BigDecimal amount = money(payment.group(2), payment.group(3));
				if (payment.group(1) != null) {
					installment = amount;
				}
				else {
					paid = amount;
				}
				continue;
			}
			Matcher totalMatch = TOTAL.matcher(text);
			if (totalMatch.find() && total == null) {
				total = money(totalMatch.group(1), totalMatch.group(2));
			}
		}
		if (items.isEmpty()) {
			return Optional.empty();
		}
		BigDecimal orderTotal = installment != null ? total : paid;
		if (orderTotal == null) {
			return Optional.empty();
		}
		return Optional.of(new Order("Mercado Livre", number(doc), message.sentOn(), orderTotal, installment, items));
	}

	private static boolean hasBlockChild(Element block) {
		return !block.children().select("p, h1, h2, h3, li, td, div, table").isEmpty();
	}

	private static BigDecimal money(String integer, String cents) {
		return new BigDecimal(integer.replace(".", "") + "." + (cents == null ? "00" : cents));
	}

	private static @org.jspecify.annotations.Nullable String number(Document doc) {
		for (Element link : doc.select("a[href]")) {
			Matcher matcher = PURCHASE_LINK.matcher(link.attr("href"));
			if (matcher.find()) {
				return matcher.group(1);
			}
		}
		return null;
	}
}
