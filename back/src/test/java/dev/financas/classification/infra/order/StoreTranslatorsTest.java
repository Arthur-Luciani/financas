package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.Test;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.OrderReader;
import dev.financas.classification.domain.order.Order;

class StoreTranslatorsTest {

	private final GooglePlayTranslator googlePlay = new GooglePlayTranslator();

	private final SymplaTranslator sympla = new SymplaTranslator();

	private final IngressoTranslator ingresso = new IngressoTranslator();

	private final ShopifyTranslator shopify = new ShopifyTranslator();

	private final VtexTranslator vtex = new VtexTranslator();

	private static MailMessage load(String file) throws Exception {
		try (InputStream in = StoreTranslatorsTest.class.getResourceAsStream("/pedidos/" + file + ".eml")) {
			MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()), in);
			return new MailMessage(mime.getFrom()[0].toString(), mime.getSubject(), LocalDate.parse("2026-10-01"),
					mime.getHeader("Message-ID")[0], ImapMailbox.html(mime));
		}
	}

	@Test
	void googlePlayReadsTheProductAndTheMonthlyTotal() throws Exception {
		MailMessage message = load("google-play");

		assertThat(googlePlay.handles(message)).isTrue();
		Order order = googlePlay.translate(message).orElseThrow();

		assertThat(order.store()).isEqualTo("Google Play");
		assertThat(order.number()).isEqualTo("GPA.0000-0000-0000-00001");
		assertThat(order.items()).containsExactly("Exemplo Plus (Exemplo: aplicativo de notas)");
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("24.90"));
	}

	@Test
	void googlePlayCancellationIsFromTheSenderButIsNotAReceipt() throws Exception {
		MailMessage message = load("google-play-cancelamento");

		assertThat(googlePlay.handles(message)).isTrue();
		assertThat(googlePlay.translate(message)).isEmpty();
	}

	@Test
	void symplaReadsTheEventTheNumberAndTheTotal() throws Exception {
		MailMessage message = load("sympla");

		assertThat(sympla.handles(message)).isTrue();
		Order order = sympla.translate(message).orElseThrow();

		assertThat(order.store()).isEqualTo("Sympla");
		assertThat(order.number()).isEqualTo("00EXEMPLO01");
		assertThat(order.items()).containsExactly("Festival Exemplo 2026", "Inteira - Lote 2");
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("58.20"));
	}

	@Test
	void symplaReminderIsNotAReceipt() throws Exception {
		MailMessage message = load("sympla-lembrete");

		assertThat(sympla.handles(message)).isTrue();
		assertThat(sympla.translate(message)).isEmpty();
	}

	@Test
	void ingressoReadsTheTitleTheNumberAndTheTotal() throws Exception {
		MailMessage message = load("ingresso");

		assertThat(ingresso.handles(message)).isTrue();
		Order order = ingresso.translate(message).orElseThrow();

		assertThat(order.store()).isEqualTo("Ingresso.com");
		assertThat(order.number()).isEqualTo("0a0a00000000a000a0a00aa0");
		assertThat(order.items()).containsExactly("Filme Exemplo", "Cinema Exemplo Centro");
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("36.00"));
	}

	@Test
	void shopifyReadsTheStoreFromTheSenderAndTheTotalWithTheDiscount() throws Exception {
		MailMessage message = load("shopify");

		assertThat(shopify.handles(message)).isTrue();
		Order order = shopify.translate(message).orElseThrow();

		assertThat(order.store()).isEqualTo("Loja Exemplo");
		assertThat(order.number()).isEqualTo("12345");
		assertThat(order.items()).containsExactly("Camiseta Exemplo");
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("189.90"));
	}

	@Test
	void shopifyShippingUpdateIsNotAReceipt() throws Exception {
		MailMessage message = load("shopify-envio");

		assertThat(shopify.handles(message)).isTrue();
		assertThat(shopify.translate(message)).isEmpty();
	}

	@Test
	void vtexReadsTheSellerTheItemTheNumberAndTheThousandsTotal() throws Exception {
		MailMessage message = load("vtex");

		assertThat(vtex.handles(message)).isTrue();
		Order order = vtex.translate(message).orElseThrow();

		assertThat(order.store()).isEqualTo("lojaexemplo");
		assertThat(order.number()).isEqualTo("1600000000000-01");
		assertThat(order.items()).containsExactly("Tênis Exemplo 42");
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("1099.90"));
	}

	@Test
	void platformTranslatorsDoNotTakeOtherSenders() throws Exception {
		assertThat(shopify.handles(load("vtex"))).isFalse();
		assertThat(vtex.handles(load("shopify"))).isFalse();
		assertThat(vtex.handles(load("sympla"))).isFalse();
	}

	@Test
	void theReaderPicksTheTranslatorBySender() throws Exception {
		var reader = new TranslatingOrderReader(List.of(googlePlay, sympla, ingresso, shopify, vtex),
				new GenericOrderReader());

		assertThat(reader.read(load("sympla"))).isInstanceOf(OrderReader.Reading.Read.class);
		assertThat(reader.read(load("sympla-lembrete"))).isInstanceOf(OrderReader.Reading.Unreadable.class);
		assertThat(reader.read(load("shopify"))).isInstanceOf(OrderReader.Reading.Read.class);
		assertThat(reader.read(load("shopify-envio"))).isInstanceOf(OrderReader.Reading.Unreadable.class);
		assertThat(reader.read(load("generico"))).isInstanceOf(OrderReader.Reading.Read.class);
		assertThat(reader.read(load("generico-sem-total"))).isInstanceOf(OrderReader.Reading.Unreadable.class);
	}
}
