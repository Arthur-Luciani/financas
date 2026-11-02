package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.Mailbox;
import dev.financas.classification.application.order.SettingsCheck;

/**
 * A caixa de entrada falsa dos testes (ADR-0042): guarda as mensagens que o teste põe com {@link #add} e responde à
 * busca pela data de envio e por um valor que o texto cite (como o Gmail, que acha o valor no corpo). Teste nenhum
 * chama o Gmail.
 */
public class FakeMailbox implements Mailbox {

	public final AtomicInteger searches = new AtomicInteger();

	/** Quando verdadeiro, a caixa "não responde". */
	public volatile boolean failing;

	private final List<MailMessage> messages = new ArrayList<>();

	/** Põe um email na caixa. */
	public FakeMailbox add(String sender, String subject, String sentOn, String messageId, String text) {
		messages.add(new MailMessage(sender, subject, LocalDate.parse(sentOn), messageId, text));
		return this;
	}

	/** Quando verdadeiro, o Gmail "recusa o login" no teste da configuração. */
	public volatile boolean refusingLogin;

	@Override
	public SettingsCheck check() {
		return refusingLogin ? SettingsCheck.failed("O Gmail recusou o usuário ou a senha de app")
				: SettingsCheck.ok("O Gmail aceitou o login");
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
			.filter(m -> (m.subject() + " " + m.text()).replaceAll("\\D", "").contains(digits))
			.toList();
		return new Result.Messages(found);
	}
}
