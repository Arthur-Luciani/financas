package dev.financas.classification.infra.order;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.jsoup.Jsoup;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.Mailbox;

/**
 * A caixa de entrada falsa dos testes (ADR-0042): carrega os {@code .eml} de {@code pedidos/} e responde à busca pelo
 * valor (os dígitos do texto do email, que é como o Gmail acha os centavos em {@code <sup>}) e pela data do cabeçalho.
 * Teste nenhum chama o Gmail.
 */
public class FakeMailbox implements Mailbox {

	private static final List<String> FILES = List.of("banco-aviso", "generico-sem-total", "generico",
			"google-play-cancelamento", "google-play", "ingresso", "mercado-livre-entrega", "mercado-livre-parcelado",
			"mercado-livre", "shopify-envio", "shopify", "sympla-lembrete", "sympla", "vtex");

	public final AtomicInteger searches = new AtomicInteger();

	/** Quando verdadeiro, a caixa "não responde". */
	public volatile boolean failing;

	private final List<MailMessage> messages = new ArrayList<>();

	public FakeMailbox() {
		for (String file : FILES) {
			try (InputStream in = FakeMailbox.class.getResourceAsStream("/pedidos/" + file + ".eml")) {
				MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()), in);
				messages.add(new MailMessage(mime.getFrom()[0].toString(), mime.getSubject(),
						mime.getSentDate().toInstant().atZone(ZoneId.of("America/Sao_Paulo")).toLocalDate(),
						mime.getHeader("Message-ID")[0], ImapMailbox.html(mime)));
			}
			catch (Exception e) {
				throw new IllegalStateException("Fixture " + file + " ilegível", e);
			}
		}
	}

	@Override
	public Result search(BigDecimal value, LocalDate from, LocalDate to) {
		searches.incrementAndGet();
		if (failing) {
			return new Result.Failed("a caixa não respondeu");
		}
		String digits = value.movePointRight(2).toBigInteger().toString();
		List<MailMessage> found = messages.stream()
			.filter(m -> !m.sentOn().isBefore(from) && !m.sentOn().isAfter(to))
			.filter(m -> Jsoup.parse(m.html()).text().replaceAll("\\D", "").contains(digits))
			.toList();
		return new Result.Messages(found);
	}
}
