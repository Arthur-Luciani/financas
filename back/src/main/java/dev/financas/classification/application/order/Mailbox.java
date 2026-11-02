package dev.financas.classification.application.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** A caixa de entrada (port): procura os emails que citam um valor numa janela de datas. A de verdade é o IMAP do Gmail. */
public interface Mailbox {

	/** Os emails com o valor, enviados de {@code from} a {@code to} (inclusive). */
	Result search(BigDecimal value, LocalDate from, LocalDate to);

	/** Testa o acesso com o que está configurado: o login e a pasta "Todos os e-mails" (a tela de configuração). */
	SettingsCheck check();

	sealed interface Result {

		record Messages(List<MailMessage> messages) implements Result {
		}

		/** Não deu para saber agora (rede, login). */
		record Failed(String reason) implements Result {
		}
	}
}
