package dev.financas.application.history;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UndoBatchUseCaseTest {

	@Test
	void undoAndRedoSummariesDoNotChainPrefixes() {
		assertThat(UndoBatchUseCase.undoSummary("Correção: Aurora → Lazer")).isEqualTo("Desfazer: Correção: Aurora → Lazer");
		assertThat(UndoBatchUseCase.undoSummary("Desfazer: Correção: Aurora → Lazer"))
			.isEqualTo("Refazer: Correção: Aurora → Lazer");
		assertThat(UndoBatchUseCase.undoSummary("Refazer: Correção: Aurora → Lazer"))
			.isEqualTo("Desfazer: Correção: Aurora → Lazer");
	}
}
