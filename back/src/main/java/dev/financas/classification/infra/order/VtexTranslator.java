package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;

/**
 * O email de pedido de qualquer loja sobre a VTEX (remetente em {@code vtex.com.br}): a loja é a do "Fornecido e
 * entregue por", os itens são a lista do pacote, o total é a linha "Total" do resumo e o número vem de "Pedido #".
 */
@Component
class VtexTranslator implements OrderTranslator {

	static final String NAME = "vtex";

	private static final Pattern SELLER = Pattern.compile("Fornecido e entregue por\\s+(.+)");

	@Override
	public String store() {
		return "VTEX";
	}

	@Override
	public java.util.List<String> labels() {
		return java.util.List.of("Total", "Pedido", "Fornecido e entregue por", "R$");
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public boolean handles(MailMessage message) {
		return ReceiptText.senderIn(message.sender(), "vtex.com.br");
	}

	@Override
	public Optional<Order> translate(MailMessage message) {
		Document doc = Jsoup.parse(message.html());
		String text = ReceiptText.clean(doc.text());
		Optional<BigDecimal> total = ReceiptText.moneyAfter(
				ReceiptText.clean(doc.select("table.totals").text()).isEmpty() ? text : ReceiptText.clean(doc.select("table.totals").text()),
				"Total");
		Matcher seller = SELLER.matcher(doc.select("p.seller").stream().map(e -> ReceiptText.clean(e.text()))
				.findFirst().orElse(""));
		List<String> items = doc.select(".item-name").stream().map(e -> ReceiptText.clean(e.text()))
				.filter(t -> !t.isEmpty()).toList();
		if (total.isEmpty() || !seller.find() || items.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Order(seller.group(1).strip(), ReceiptText.tokenAfter(text, "Pedido #").orElse(null),
				message.sentOn(), total.get(), null, items));
	}
}
