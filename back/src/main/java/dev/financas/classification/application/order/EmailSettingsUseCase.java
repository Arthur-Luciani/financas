package dev.financas.classification.application.order;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.order.EmailSettingsStore.State;
import dev.financas.classification.application.order.EmailSettingsStore.Update;
import dev.financas.classification.domain.order.SearchWindow;

/** Ler, gravar e testar a configuração do email e do modelo local (ADR-0044). Quem recusa o inválido é este caso de uso. */
@Component
public class EmailSettingsUseCase {

	/** Os itens que a tela sabe testar. */
	public enum Item {
		GMAIL, OLLAMA, MODELO
	}

	private final EmailSettingsStore store;

	private final Mailbox mailbox;

	private final OrderModel model;

	private final SearchWindowRepository windows;

	public EmailSettingsUseCase(EmailSettingsStore store, Mailbox mailbox, OrderModel model,
			SearchWindowRepository windows) {
		this.store = store;
		this.mailbox = mailbox;
		this.model = model;
		this.windows = windows;
	}

	public State state() {
		return store.state();
	}

	/**
	 * Grava a configuração. Se o "desde" recuou, ou o email passou a estar configurado, a janela dispara
	 * {@code EmailSinceMovedBack} e as saídas do período que ficou de fora são buscadas (ADR-0045). O arquivo é gravado
	 * antes do commit: se o commit falhar depois, o "desde" muda sem evento, a tela mostra o erro e o período só é
	 * buscado se a pessoa recuar o "desde" de novo (salvar o mesmo valor não publica).
	 */
	@Transactional
	public State save(Update update) {
		store.ensureEditable();
		String since = update.since();
		if (since != null && !since.isBlank()) {
			try {
				LocalDate.parse(since.strip());
			}
			catch (DateTimeParseException e) {
				throw new IllegalArgumentException("O 'desde' deve ser uma data no formato aaaa-mm-dd");
			}
		}
		String ollama = update.ollama();
		if (ollama != null && !ollama.isBlank() && !OllamaAddress.isLocal(ollama)) {
			throw new IllegalArgumentException(
					"O endereço do Ollama deve ser da própria máquina (localhost, 127.0.0.1 ou ::1): o texto do email não sai do PC");
		}
		if (update.model() != null && update.model().isBlank()) {
			throw new IllegalArgumentException("Informe o nome do modelo");
		}
		SearchWindow before = windows.current();
		store.save(update);
		SearchWindow now = windows.current();
		if (now.since() != null) {
			windows.save(before.moveTo(now.since()));
		}
		return store.state();
	}

	public SettingsCheck test(Item item) {
		store.ensureEditable();
		return switch (item) {
			case GMAIL -> mailbox.check();
			case OLLAMA -> model.checkServer();
			case MODELO -> model.checkModel();
		};
	}
}
