package dev.financas.application.history;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UndoBatchUseCaseTest {

	@Test
	void undoAndRedoSummariesDoNotChainPrefixes() {
		assertThat(UndoBatchUseCase.undoSummary("Correção: Norden → Lazer")).isEqualTo("Desfazer: Correção: Norden → Lazer");
		assertThat(UndoBatchUseCase.undoSummary("Desfazer: Correção: Norden → Lazer"))
			.isEqualTo("Refazer: Correção: Norden → Lazer");
		assertThat(UndoBatchUseCase.undoSummary("Refazer: Correção: Norden → Lazer"))
			.isEqualTo("Desfazer: Correção: Norden → Lazer");
	}
}
