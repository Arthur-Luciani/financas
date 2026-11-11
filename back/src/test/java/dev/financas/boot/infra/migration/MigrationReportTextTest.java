package dev.financas.boot.infra.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.migration.MigrationReport;
import dev.financas.boot.domain.migration.NameMatcher.Reason;
import dev.financas.boot.domain.migration.NameMatcher.Unmatched;
import dev.financas.boot.domain.migration.V0Transaction;

class MigrationReportTextTest {

	@Test
	void theReportTellsWhatWasMigratedWhatWasLeftOutAndWhatToCheck() {
		MigrationReport report = MigrationReport.builder()
			.categories(9, 1, 2)
			.payees(6, 1)
			.learnedNames(3)
			.rules(5)
			.ignoredRecurring(2)
			.leftOut("Regra 5 (TARIFA): só dava a categoria \"Não é gasto\", que não existe mais, a uma saída")
			.toCheck("Regra 7 (Xyz): perdeu a categoria \"Não é gasto\" (só vale para entradas)")
			.unmatched(List.of(
					new Unmatched(transaction(6, LocalDate.of(2026, 9, 25), "-149.37", "ALGUEM"), Reason.NO_CANDIDATE),
					new Unmatched(transaction(7, LocalDate.of(2026, 9, 2), "4100.00", "EMPRESA"), Reason.AMBIGUOUS)))
			.build();

		assertThat(MigrationReportText.render(report, LocalDateTime.of(2026, 10, 11, 9, 5))).isEqualTo("""
				Migração do app antigo
				======================
				Feita em 11/10/2026 09:05. Tudo entrou numa alteração só: dá para desfazer na Atividade.
				Nenhuma decisão das transações do PDF foi migrada: o Cofre as classifica de novo com as regras e \
				os favorecidos abaixo.

				Migrado
				- Categorias: 9 criadas, 1 reaproveitada, 2 arquivadas
				- Favorecidos: 6 criados, 1 reaproveitado, com 3 nomes do Pluggy aprendidos
				- Regras: 5
				- Recorrentes ignorados: 2

				Ficou de fora (1)
				- Regra 5 (TARIFA): só dava a categoria "Não é gasto", que não existe mais, a uma saída

				Para conferir (1)
				- Regra 7 (Xyz): perdeu a categoria "Não é gasto" (só vale para entradas)

				Transações do PDF sem par no Pluggy (2, só informativo: os nomes delas não foram aprendidos)
				- 25/09/2026  -149,37  ALGUEM: nenhum lançamento com esse valor até 3 dias de distância
				- 02/09/2026  4.100,00  EMPRESA: mais de um lançamento possível
				""");
	}

	@Test
	void emptySectionsSayNothing() {
		MigrationReport report = MigrationReport.builder().build();

		assertThat(MigrationReportText.render(report, LocalDateTime.of(2026, 10, 11, 9, 5))).contains("""
				Ficou de fora (0)
				- nada

				Para conferir (0)
				- nada
				""");
	}

	private static V0Transaction transaction(long id, LocalDate day, String amount, String counterparty) {
		return new V0Transaction(id, "00.123456-7", day, new BigDecimal(amount), counterparty, null);
	}
}
