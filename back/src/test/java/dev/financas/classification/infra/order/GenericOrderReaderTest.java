package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Properties;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.Test;

import dev.financas.classification.application.order.MailMessage;

class GenericOrderReaderTest {

	private final GenericOrderReader reader = new GenericOrderReader();

	private static MailMessage load(String file) throws Exception {
		try (InputStream in = GenericOrderReaderTest.class.getResourceAsStream("/pedidos/" + file + ".eml")) {
			MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()), in);
			return new MailMessage(mime.getFrom()[0].toString(), mime.getSubject(), LocalDate.parse("2026-10-15"),
					mime.getHeader("Message-ID")[0], ImapMailbox.html(mime));
		}
	}

	private static MailMessage mail(String sender, String subject, String body) {
		return new MailMessage(sender, subject, LocalDate.parse("2026-10-15"), "<x@y>",
				"<html><body>" + body + "</body></html>");
	}

	@Test
	void readsTheTotalNextToTheLabelAndTheStoreFromTheSender() throws Exception {
		var read = reader.read(load("generico")).orElseThrow();

		assertThat(read.translator()).isEqualTo("generic");
		assertThat(read.order().total()).isEqualByComparingTo(new BigDecimal("77.50"));
		assertThat(read.order().store()).isEqualTo("Papelaria Exemplo");
		assertThat(read.order().items()).containsExactly("Papelaria Exemplo");
	}

	@Test
	void doesNotReadANewsletterWithTheValueFarFromAnyTotalLabel() throws Exception {
		assertThat(reader.read(load("generico-sem-total"))).isEmpty();
	}

	@Test
	void theValueInTheNextBlockAfterTheLabelCounts() {
		var read = reader.read(mail("Loja <a@loja.example>", "Obrigado", "<td>Total</td><td>R$ 1.234,56</td>"));

		assertThat(read.orElseThrow().order().total()).isEqualByComparingTo(new BigDecimal("1234.56"));
	}

	@Test
	void subtotalIsNotATotalAndTheStrongerLabelWins() {
		var read = reader.read(mail("Loja <a@loja.example>", "Obrigado",
				"<p>Subtotal: R$ 10,00</p><p>Valor: R$ 99,00</p><p>Total pago R$ 12,00</p>"));

		assertThat(read.orElseThrow().order().total()).isEqualByComparingTo(new BigDecimal("12.00"));
		assertThat(reader.read(mail("Loja <a@loja.example>", "Obrigado", "<p>Subtotal: R$ 10,00</p>"))).isEmpty();
	}

	@Test
	void aLabelWithADigitBeforeTheValueStillCounts() {
		var read = reader.read(mail("Loja <a@loja.example>", "x", "<p>Total (3 itens): R$ 150,00</p><p>Valor: R$ 20,00</p>"));

		assertThat(read.orElseThrow().order().total()).isEqualByComparingTo(new BigDecimal("150.00"));
	}

	@Test
	void labelAtTheEndOfABlockWithTheValueFarAwayDoesNotCount() {
		assertThat(reader.read(mail("Loja <a@loja.example>", "x",
				"<p>Total</p><p>Veja nossas ofertas imperdíveis desta semana, só hoje: R$ 9,90</p>"))).isEmpty();
	}

	@Test
	void theStoreWithoutDisplayNameIsTheDomainWithoutTechnicalPrefixes() {
		assertThat(GenericOrderReader.store("noreply@mail.loja.com.br")).isEqualTo("loja.com.br");
		assertThat(GenericOrderReader.store("a@email.t.loja.com.br")).isEqualTo("loja.com.br");
		assertThat(GenericOrderReader.store("\"noreply\" <a@loja.com.br>")).isEqualTo("loja.com.br");
		assertThat(GenericOrderReader.store("Loja X <a@loja.com.br>")).isEqualTo("Loja X");
	}

	@Test
	void theItemIsTheSubjectWithoutTheOrderNoise() {
		assertThat(GenericOrderReader.item("Seu pedido #5521 foi confirmado", "Loja")).isEqualTo("Loja");
		assertThat(GenericOrderReader.item("Pedido Nº 12345 confirmado - Fone de ouvido", "Loja")).isEqualTo("Fone de ouvido");
		assertThat(GenericOrderReader.item("Fone de ouvido", "Loja")).isEqualTo("Fone de ouvido");
		assertThat(GenericOrderReader.item("Compra aprovada", "Loja")).isEqualTo("Compra aprovada");
		assertThat(GenericOrderReader.item("10 camisetas", "Loja")).isEqualTo("10 camisetas");
		assertThat(GenericOrderReader.item(null, "Loja")).isEqualTo("Loja");
	}
}
