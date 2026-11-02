package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;

/**
 * O email "Sua compra foi concluída!" do ingresso.com: o título (o {@code h2} do bloco do evento) é o item, o "Valor
 * total" é o total e o número vem de "O número do seu pedido é". O cinema (o primeiro {@code p} do bloco do evento) é o segundo item. Os outros emails do
 * remetente (sem "Valor total") não são recibo.
 */
@Component
class IngressoTranslator implements OrderTranslator {

	static final String NAME = "ingresso-com";

	@Override
	public String store() {
		return "Ingresso.com";
	}

	@Override
	public java.util.List<String> labels() {
		return java.util.List.of("Valor total", "O número do seu pedido é", "R$");
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public boolean handles(MailMessage message) {
		return message.sender().toLowerCase(Locale.ROOT).contains("ingresso.com");
	}

	@Override
	public Optional<Order> translate(MailMessage message) {
		Document doc = Jsoup.parse(message.html());
		String text = ReceiptText.clean(doc.text());
		Element title = doc.selectFirst("h2");
		Optional<BigDecimal> total = ReceiptText.moneyAfter(text, "Valor total");
		if (title == null || ReceiptText.clean(title.text()).isEmpty() || total.isEmpty()) {
			return Optional.empty();
		}
		List<String> items = new ArrayList<>(List.of(ReceiptText.clean(title.text())));
		Element cinema = title.nextElementSibling();
		if (cinema != null && !ReceiptText.clean(cinema.text()).isEmpty()) {
			items.add(ReceiptText.clean(cinema.text()));
		}
		return Optional.of(new Order("Ingresso.com", ReceiptText.tokenAfter(text, "O número do seu pedido é").orElse(null),
				message.sentOn(), total.get(), null, items));
	}
}
