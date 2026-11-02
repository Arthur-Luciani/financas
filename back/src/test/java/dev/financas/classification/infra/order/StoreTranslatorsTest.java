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
	void theReaderPicksTheTranslatorBySender() throws Exception {
		var reader = new TranslatingOrderReader(List.of(googlePlay, sympla, ingresso));

		assertThat(reader.read(load("sympla"))).isInstanceOf(OrderReader.Reading.Read.class);
		assertThat(reader.read(load("sympla-lembrete"))).isInstanceOf(OrderReader.Reading.Unreadable.class);
		assertThat(reader.read(load("banco-aviso"))).isInstanceOf(OrderReader.Reading.NotMine.class);
	}
}
