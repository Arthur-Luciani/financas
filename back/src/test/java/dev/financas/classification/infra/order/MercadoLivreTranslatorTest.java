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
import dev.financas.classification.domain.order.Order;

class MercadoLivreTranslatorTest {

	private final MercadoLivreTranslator translator = new MercadoLivreTranslator();

	private static MailMessage load(String file) throws Exception {
		try (InputStream in = MercadoLivreTranslatorTest.class.getResourceAsStream("/pedidos/" + file + ".eml")) {
			MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()), in);
			return new MailMessage(mime.getFrom()[0].toString(), mime.getSubject(), LocalDate.parse("2026-09-30"),
					mime.getHeader("Message-ID")[0], ImapMailbox.html(mime));
		}
	}

	@Test
	void readsTheItemWithoutTheSellerAndTheTotalWithTheCentsInSup() throws Exception {
		MailMessage message = load("mercado-livre");

		assertThat(translator.handles(message)).isTrue();
		Order order = translator.translate(message).orElseThrow();

		assertThat(order.store()).isEqualTo("Mercado Livre");
		assertThat(order.items()).containsExactly("Fone de ouvido com fio");
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("42.90"));
		assertThat(order.installment()).isNull();
		assertThat(order.number()).isEqualTo("2000000000000001");
		assertThat(order.date()).isEqualTo(LocalDate.parse("2026-09-30"));
	}

	@Test
	void theInstalmentVariantReadsTheInstalmentAndTheTotal() throws Exception {
		Order order = translator.translate(load("mercado-livre-parcelado")).orElseThrow();

		assertThat(order.items()).containsExactly("Cadeira de escritório");
		assertThat(order.installment()).isEqualByComparingTo(new BigDecimal("99.90"));
		assertThat(order.total()).isEqualByComparingTo(new BigDecimal("299.70"));
		assertThat(order.costs(new BigDecimal("99.90"))).isTrue();
		assertThat(order.costs(new BigDecimal("299.70"))).isTrue();
	}

	@Test
	void theShippingNoticeIsFromTheSenderButIsNotAReceipt() throws Exception {
		MailMessage message = load("mercado-livre-entrega");

		assertThat(translator.handles(message)).isTrue();
		assertThat(translator.translate(message)).isEmpty();
	}

	@Test
	void otherSendersAreNotHandled() throws Exception {
		assertThat(translator.handles(load("banco-aviso"))).isFalse();
		assertThat(new TranslatingOrderReader(List.of(translator), new GenericOrderReader()).read(load("generico-sem-total")))
			.isEqualTo(new dev.financas.classification.application.order.OrderReader.Reading.Unreadable("generic"));
	}
}
