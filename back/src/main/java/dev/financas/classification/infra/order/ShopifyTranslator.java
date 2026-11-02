package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;

/**
 * A confirmação de pedido de qualquer loja sobre a Shopify (remetente em {@code shopifyemail.com}): a loja é o nome
 * de exibição do remetente (ou o cabeçalho do email), os itens são as linhas "item × quantidade" do "Resumo do
 * pedido" e o total é o "Total R$ … BRL", já com o desconto. Os avisos de envio não têm total e não são lidos.
 */
@Component
class ShopifyTranslator implements OrderTranslator {

	static final String NAME = "shopify";

	private static final Pattern QUANTITY = Pattern.compile("\\s*×\\s*\\d+\\s*$");

	private static final Pattern NUMBER = Pattern.compile("Pedido\\s+(?:n[º°o]\\.?\\s*)?#?(\\d[\\w\\-]*)");

	@Override
	public String store() {
		return "Shopify";
	}

	@Override
	public java.util.List<String> labels() {
		return java.util.List.of("Total", "Pedido", "R$");
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public boolean handles(MailMessage message) {
		return ReceiptText.senderIn(message.sender(), "shopifyemail.com");
	}

	@Override
	public Optional<Order> translate(MailMessage message) {
		Document doc = Jsoup.parse(message.html());
		String text = ReceiptText.clean(doc.text());
		Optional<BigDecimal> total = ReceiptText.moneyAfter(text, "Total");
		String store = store(message.sender(), doc);
		List<String> items = doc.select(".order-list__item-title").stream()
				.map(e -> QUANTITY.matcher(ReceiptText.clean(e.text())).replaceFirst("").strip())
				.filter(t -> !t.isEmpty()).toList();
		if (total.isEmpty() || store.isEmpty() || items.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Order(store, number(doc), message.sentOn(), total.get(), null, items));
	}

	private static String store(String sender, Document doc) {
		try {
			InternetAddress[] parsed = InternetAddress.parse(sender);
			if (parsed.length > 0 && parsed[0].getPersonal() != null && !parsed[0].getPersonal().isBlank()) {
				return ReceiptText.clean(parsed[0].getPersonal());
			}
		}
		catch (AddressException e) {
			// sem nome de exibição legível: cai no cabeçalho do email
		}
		Element header = doc.selectFirst(".shop-name__text");
		return header == null ? "" : ReceiptText.clean(header.text());
	}

	private static String number(Document doc) {
		Element element = doc.selectFirst(".order-number__text");
		if (element == null) {
			return null;
		}
		Matcher matcher = NUMBER.matcher(ReceiptText.clean(element.text()));
		return matcher.find() ? matcher.group(1) : null;
	}
}
