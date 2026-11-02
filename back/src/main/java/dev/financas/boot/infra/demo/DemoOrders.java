package dev.financas.boot.infra.demo;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.Mailbox;
import dev.financas.classification.application.order.OrderReader;
import dev.financas.classification.application.order.OrderSettings;
import dev.financas.classification.domain.order.Order;
import dev.financas.classification.domain.order.ReadOrder;
import dev.financas.sources.infra.pluggy.PluggyTranslator;

/**
 * Os pedidos da demonstração (ADR-0042): no lugar do Gmail, uma caixa fictícia com o pedido de dois gastos da
 * {@link DemoLife}, para a demonstração mostrar o nome que o email dá. É a caixa, o leitor e a configuração ao mesmo
 * tempo; o {@code Message-ID} diz qual pedido é.
 */
@Component
@Primary
@Profile(DemoEnvironment.PROFILE)
public class DemoOrders implements Mailbox, OrderReader, OrderSettings {

	private record Spec(String amount, String store, List<String> items) {
	}

	private static final List<Spec> SPECS = List.of(
			new Spec("340.00", "Casa dos Presentes Ouro", List.of("Kit de taças de cristal", "Cartão de presente")),
			new Spec("1480.00", "Viagens Horizonte", List.of("Passagem São Paulo – Salvador (ida e volta)")));

	private final List<Entry> entries = new ArrayList<>();

	private final LocalDate today;

	private record Entry(LocalDate date, BigDecimal value, Order order, String messageId) {
	}

	public DemoOrders(Clock clock) {
		this.today = LocalDate.now(clock.withZone(PluggyTranslator.ZONE));
		DemoLife life = DemoLife.generate(DemoGateway.SEED, today);
		for (Spec spec : SPECS) {
			BigDecimal value = new BigDecimal(spec.amount());
			life.facts()
				.stream()
				.filter(fact -> fact.amount().negate().compareTo(value) == 0)
				.findFirst()
				.ifPresent(fact -> entries.add(new Entry(fact.date(), value,
						new Order(spec.store(), null, fact.date(), value, null, spec.items()),
						"<demo-pedido-" + (entries.size() + 1) + "@demo>")));
		}
	}

	@Override
	public Result search(BigDecimal value, LocalDate from, LocalDate to) {
		return new Result.Messages(entries.stream()
			.filter(entry -> entry.value().compareTo(value) == 0 && !entry.date().isBefore(from)
					&& !entry.date().isAfter(to))
			.map(entry -> new MailMessage("pedidos@demo.invalid", "Seu pedido", entry.date(), entry.messageId(), ""))
			.toList());
	}

	@Override
	public Reading read(MailMessage message) {
		return entries.stream()
			.filter(entry -> entry.messageId().equals(message.messageId()))
			.findFirst()
			.<Reading>map(entry -> new Reading.Read(new ReadOrder(entry.order(), "demo", entry.messageId())))
			.orElseGet(Reading.NotMine::new);
	}

	@Override
	public Optional<Search> current() {
		return Optional.of(new Search(today.minusYears(2), List.of()));
	}
}
