package dev.financas.application.transaction;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;

/**
 * Caso de uso: a correcao da gaveta numa acao so - nome e categoria juntos -, para virar um
 * lote so no historico e um "Desfazer" so (ADR-0010).
 */
@Component
public class CorrectTransactionUseCase {

	private final RenameUseCase renameUseCase;
	private final RecategorizeUseCase recategorizeUseCase;
	private final ChangeRecorder recorder;

	public CorrectTransactionUseCase(RenameUseCase renameUseCase, RecategorizeUseCase recategorizeUseCase,
			ChangeRecorder recorder) {
		this.renameUseCase = renameUseCase;
		this.recategorizeUseCase = recategorizeUseCase;
		this.recorder = recorder;
	}

	/**
	 * @param name       novo nome; nulo = nao mexe no nome
	 * @param nameScope  onde vale o nome (so esta ou apelido do favorecido)
	 * @param categoryId nova categoria; nula = nao mexe na categoria
	 * @param updateRule a categoria vale "sempre para o favorecido"
	 */
	public record Command(long transactionId, String name, RenameUseCase.Scope nameScope, Long categoryId,
			boolean extraordinary, boolean updateRule) {
	}

	/** @return quantas transacoes mudaram de categoria (0 se so o nome mudou) */
	@Transactional
	public int execute(Command command) {
		return recorder.within(ChangeCause.DRAWER, () -> {
			if (command.name() != null) {
				renameUseCase.execute(command.transactionId(), command.name(),
						command.nameScope() == null ? RenameUseCase.Scope.ONLY_THIS : command.nameScope());
			}
			if (command.categoryId() == null) {
				return 0;
			}
			// o resumo da categoria (que ja usa o nome novo) vale para o lote
			return recategorizeUseCase.execute(new RecategorizeUseCase.Command(command.transactionId(),
					command.categoryId(), command.extraordinary(), command.updateRule()));
		});
	}
}
