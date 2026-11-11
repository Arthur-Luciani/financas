package dev.financas.boot.infra.migration;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import dev.financas.boot.domain.migration.MigrationReport;
import dev.financas.boot.domain.migration.NameMatcher;
import dev.financas.boot.domain.migration.NameMatcher.Reason;
import dev.financas.boot.domain.migration.NameMatcher.Unmatched;
import dev.financas.boot.domain.migration.V0Transaction;

/** O relatório da migração como o usuário lê, no vocabulário dele (o PDF do app antigo e o Pluggy). */
final class MigrationReportText {

	private static final Locale PT_BR = Locale.of("pt", "BR");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

	private MigrationReportText() {
	}

	/** O texto do relatório, feito em {@code at} (a hora local). */
	static String render(MigrationReport report, LocalDateTime at) {
		StringBuilder text = new StringBuilder();
		text.append("Migração do app antigo\n");
		text.append("======================\n");
		text.append("Feita em ").append(DATE_TIME.format(at))
			.append(". Tudo entrou numa alteração só: dá para desfazer na Atividade.\n");
		text.append("Nenhuma decisão das transações do PDF foi migrada: o Cofre as classifica de novo com as regras e ")
			.append("os favorecidos abaixo.\n\n");
		text.append("Migrado\n");
		text.append("- Categorias: ")
			.append(count(report.categories(), "criada", "criadas"))
			.append(", ")
			.append(count(report.reusedCategories(), "reaproveitada", "reaproveitadas"))
			.append(", ")
			.append(count(report.archivedCategories(), "arquivada", "arquivadas"))
			.append('\n');
		text.append("- Favorecidos: ")
			.append(count(report.payees(), "criado", "criados"))
			.append(", ")
			.append(count(report.reusedPayees(), "reaproveitado", "reaproveitados"))
			.append(", com ")
			.append(count(report.learnedNames(), "nome do Pluggy aprendido", "nomes do Pluggy aprendidos"))
			.append('\n');
		text.append("- Regras: ").append(report.rules()).append('\n');
		text.append("- Recorrentes ignorados: ").append(report.ignoredRecurring()).append("\n\n");
		section(text, "Ficou de fora (" + report.leftOut().size() + ")", report.leftOut());
		text.append('\n');
		section(text, "Para conferir (" + report.toCheck().size() + ")", report.toCheck());
		text.append('\n');
		List<String> unmatched = report.unmatched().stream().map(MigrationReportText::line).toList();
		section(text, "Transações do PDF sem par no Pluggy (" + unmatched.size()
				+ ", só informativo: os nomes delas não foram aprendidos)", unmatched);
		return text.toString();
	}

	private static void section(StringBuilder text, String title, List<String> lines) {
		text.append(title).append('\n');
		if (lines.isEmpty()) {
			text.append("- nada\n");
		}
		lines.forEach(line -> text.append("- ").append(line).append('\n'));
	}

	private static String line(Unmatched unmatched) {
		V0Transaction tx = unmatched.transaction();
		String why = unmatched.reason() == Reason.AMBIGUOUS ? "mais de um lançamento possível"
				: "nenhum lançamento com esse valor até " + NameMatcher.MAX_DAYS + " dias de distância";
		return DATE.format(tx.postedOn()) + "  " + money(tx.amount()) + "  "
				+ (tx.counterparty() == null ? "(sem contraparte)" : tx.counterparty()) + ": " + why;
	}

	private static String money(BigDecimal amount) {
		return new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(PT_BR)).format(amount);
	}

	private static String count(int n, String singular, String plural) {
		return n + " " + (n == 1 ? singular : plural);
	}
}
