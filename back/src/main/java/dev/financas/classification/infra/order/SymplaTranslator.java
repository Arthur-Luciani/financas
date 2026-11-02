package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.domain.order.Order;

/**
 * O email "Seus ingressos" da Sympla: o evento (o {@code h2}) e o ingresso de "Quais são os ingressos?" são os
 * itens, o "Total R$ …" é o total e o "Número do pedido" é o número. O
 * lembrete "Está chegando!" e os outros emails do remetente não são recibo.
 */
@Component
class SymplaTranslator implements OrderTranslator {

	static final String NAME = "sympla";

	@Override
	public String store() {
		return "Sympla";
	}

	@Override
	public java.util.List<String> labels() {
		return java.util.List.of("Total", "Número do pedido", "Quais são os ingressos", "R$");
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public boolean handles(MailMessage message) {
		return message.sender().toLowerCase(Locale.ROOT).contains("sympla.com.br");
	}

	@Override
	public Optional<Order> translate(MailMessage message) {
		Document doc = Jsoup.parse(message.html());
		String text = ReceiptText.clean(doc.text());
		Element event = doc.selectFirst("h2");
		Optional<BigDecimal> total = ReceiptText.moneyAfter(text, "Total");
		if (event == null || ReceiptText.clean(event.text()).isEmpty() || total.isEmpty()) {
			return Optional.empty();
		}
		List<String> items = new ArrayList<>(List.of(ReceiptText.clean(event.text())));
		doc.select("p.q").stream().filter(q -> ReceiptText.clean(q.text()).startsWith("Quais são os ingressos"))
				.map(Element::nextElementSibling).filter(Objects::nonNull).map(a -> ReceiptText.clean(a.text()))
				.filter(t -> !t.isEmpty()).findFirst().ifPresent(items::add);
		return Optional.of(new Order("Sympla", ReceiptText.tokenAfter(text, "Número do pedido").orElse(null),
				message.sentOn(), total.get(), null, items));
	}
}
