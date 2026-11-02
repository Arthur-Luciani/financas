package dev.financas.classification.infra.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.MimeMessage;

import org.eclipse.angus.mail.gimap.GmailRawSearchTerm;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.MailMessage;
import dev.financas.classification.application.order.Mailbox;
import dev.financas.classification.application.order.SettingsCheck;

/**
 * O Gmail por IMAP com senha de app (ADR-0042): abre "Todos os e-mails" (a pasta de atributo {@code \All}) só para
 * leitura e busca com {@code X-GM-RAW}. Uma conexão por busca; a rodada é curta e a conexão presa não vale o cuidado.
 * Só o IMAP do Google é chamado.
 */
@Component
class ImapMailbox implements Mailbox {

	static final String HOST = "imap.gmail.com";

	static final int PORT = 993;

	/** Teto de emails lidos por busca: um valor que aparece em muitos emails não é um pedido. */
	static final int MAX_MESSAGES = 20;

	private final EmailSettings settings;

	ImapMailbox(EmailSettings settings) {
		this.settings = settings;
	}

	@Override
	public Result search(BigDecimal value, LocalDate from, LocalDate to) {
		Optional<EmailSettings.Credentials> credentials = settings.credentials();
		if (credentials.isEmpty()) {
			return new Result.Failed("o email.properties não tem usuário e senha de app");
		}
		try (Store store = session().getStore("gimaps")) {
			store.connect(HOST, PORT, credentials.get().user(), credentials.get().appPassword());
			Folder all = allMail(store);
			all.open(Folder.READ_ONLY);
			try {
				Message[] found = all.search(new GmailRawSearchTerm(GmailQuery.of(value, from, to)));
				List<MailMessage> messages = new ArrayList<>();
				// a busca devolve do mais antigo ao mais novo: o teto fica com os mais perto da data do gasto
				for (Message message : Arrays.copyOfRange(found, Math.max(0, found.length - MAX_MESSAGES), found.length)) {
					messages.add(toMessage((MimeMessage) message));
				}
				return new Result.Messages(messages);
			}
			finally {
				all.close(false);
			}
		}
		catch (MessagingException | java.io.IOException | RuntimeException e) {
			return new Result.Failed("o Gmail não respondeu: " + e.getMessage());
		}
	}

	@Override
	public SettingsCheck check() {
		Optional<EmailSettings.Credentials> credentials = settings.credentials();
		if (credentials.isEmpty()) {
			return SettingsCheck.failed("Informe o usuário e a senha de app do Gmail e grave antes de testar.");
		}
		try (Store store = session().getStore("gimaps")) {
			store.connect(HOST, PORT, credentials.get().user(), credentials.get().appPassword());
			allMail(store);
			return SettingsCheck.ok("O Gmail aceitou o login e a pasta \"Todos os e-mails\" existe.");
		}
		catch (AuthenticationFailedException e) {
			return SettingsCheck.failed("O Gmail recusou o usuário ou a senha de app. Confira se o IMAP está ligado e se a senha é de app.");
		}
		catch (MessagingException | RuntimeException e) {
			return SettingsCheck.failed("O Gmail não respondeu: " + e.getMessage());
		}
	}

	private static Session session() {
		Properties properties = new Properties();
		properties.put("mail.gimaps.ssl.enable", "true");
		properties.put("mail.gimaps.connectiontimeout", "15000");
		properties.put("mail.gimaps.timeout", "30000");
		return Session.getInstance(properties);
	}

	private static Folder allMail(Store store) throws MessagingException {
		for (Folder folder : store.getDefaultFolder().list("*")) {
			if (folder instanceof IMAPFolder imap && Arrays.asList(imap.getAttributes()).contains("\\All")) {
				return folder;
			}
		}
		throw new MessagingException("a pasta \"Todos os e-mails\" não foi encontrada");
	}

	private static MailMessage toMessage(MimeMessage message) throws MessagingException, java.io.IOException {
		Address[] from = message.getFrom();
		String sender = from == null || from.length == 0 ? "" : from[0].toString();
		String[] ids = message.getHeader("Message-ID");
		LocalDate sentOn = sentOn(message);
		String subject = message.getSubject() == null ? "" : message.getSubject();
		return new MailMessage(sender, subject, sentOn, ids == null || ids.length == 0 ? "" : ids[0].strip(),
				text(message));
	}

	@SuppressWarnings("JavaUtilDate") // a Jakarta Mail só devolve Date
	private static LocalDate sentOn(MimeMessage message) throws MessagingException {
		java.util.Date sent = message.getSentDate() != null ? message.getSentDate() : message.getReceivedDate();
		java.time.Instant instant = sent != null ? sent.toInstant() : java.time.Instant.now();
		return instant.atZone(ZoneId.systemDefault()).toLocalDate();
	}

	/** O texto do email: o HTML convertido por {@link MailText}, ou o texto simples, se não há HTML. */
	static String text(Part part) throws MessagingException, java.io.IOException {
		if (part.isMimeType("text/html")) {
			return MailText.of(String.valueOf(part.getContent()));
		}
		if (part.isMimeType("multipart/*")) {
			jakarta.mail.Multipart multipart = (jakarta.mail.Multipart) part.getContent();
			String plain = "";
			for (int i = 0; i < multipart.getCount(); i++) {
				Part child = multipart.getBodyPart(i);
				if (Part.ATTACHMENT.equalsIgnoreCase(child.getDisposition())) {
					continue;
				}
				if (child.isMimeType("text/html") || child.isMimeType("multipart/*")) {
					String text = text(child);
					if (!text.isEmpty()) {
						return text;
					}
				}
				else if (plain.isEmpty() && child.isMimeType("text/plain")) {
					plain = text(child);
				}
			}
			return plain;
		}
		if (part.isMimeType("text/plain")) {
			return MailText.ofPlain(String.valueOf(part.getContent()));
		}
		return "";
	}
}
