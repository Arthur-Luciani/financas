package dev.financas.boot.infra.demo;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * A demonstração semeada noutra data (#589): em 05/12/2026 o primeiro item da fila de novembro era uma ida à cafeteria,
 * que a semeadura troca à mão depois, e a anotação saía de "Sem categoria". As decisões à mão não podem cair umas sobre
 * as outras em data nenhuma.
 */
@TestPropertySource(properties = "demo.teste.agora=2026-12-05T15:00:00Z")
class DemoCalendarFlowTest extends DemoFlowBase {

	@Test
	void theAnnotatedOneOfLastMonthStaysUncategorizedAndExtraordinary() {
		theNoteStaysUncategorizedAndExtraordinary("2026-11");
	}
}
