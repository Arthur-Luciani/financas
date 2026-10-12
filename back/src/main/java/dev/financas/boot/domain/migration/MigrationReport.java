package dev.financas.boot.domain.migration;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.financas.boot.domain.migration.NameMatcher.Reason;
import dev.financas.boot.domain.migration.NameMatcher.Unmatched;

/**
 * O relatório da migração do app antigo: o que entrou no Cofre, o que ficou de fora e por quê, o que
 * merece uma olhada e as transações do PDF que não casaram com o Pluggy (essas só deixam de ensinar
 * nomes: nenhuma decisão do PDF migra).
 */
public record MigrationReport(int categories, int reusedCategories, int archivedCategories, int payees,
		int reusedPayees, int learnedNames, int rules, int ignoredRecurring, List<String> leftOut, List<String> toCheck,
		List<Unmatched> withoutPluggy) {

	private static final Locale PT_BR = Locale.of("pt", "BR");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

	public MigrationReport {
		leftOut = List.copyOf(leftOut);
		toCheck = List.copyOf(toCheck);
		withoutPluggy = List.copyOf(withoutPluggy);
	}

	public static Builder builder() {
		return new Builder();
	}

	/** O texto do relatório, feito em {@code at} (a hora local). */
	public String render(LocalDateTime at) {
		StringBuilder text = new StringBuilder();
		text.append("Migração do app antigo\n");
		text.append("======================\n");
		text.append("Feita em ").append(DATE_TIME.format(at))
			.append(". Tudo entrou num lote só: dá para desfazer na Atividade.\n");
		text.append("Nenhuma decisão das transações do PDF foi migrada: o Cofre as classifica de novo com as regras e ")
			.append("os favorecidos abaixo.\n\n");
		text.append("Migrado\n");
		text.append("- Categorias: ")
			.append(count(categories, "criada", "criadas"))
			.append(", ")
			.append(count(reusedCategories, "reaproveitada", "reaproveitadas"))
			.append(", ")
			.append(count(archivedCategories, "arquivada", "arquivadas"))
			.append('\n');
		text.append("- Favorecidos: ")
			.append(count(payees, "criado", "criados"))
			.append(", ")
			.append(count(reusedPayees, "reaproveitado", "reaproveitados"))
			.append(", com ")
			.append(count(learnedNames, "nome do Pluggy aprendido", "nomes do Pluggy aprendidos"))
			.append('\n');
		text.append("- Regras: ").append(rules).append('\n');
		text.append("- Recorrentes ignorados: ").append(ignoredRecurring).append("\n\n");
		section(text, "Ficou de fora (" + leftOut.size() + ")", leftOut);
		text.append('\n');
		section(text, "Para conferir (" + toCheck.size() + ")", toCheck);
		text.append('\n');
		List<String> unmatched = withoutPluggy.stream().map(MigrationReport::line).toList();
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
		DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(PT_BR));
		return format.format(amount);
	}

	private static String count(int n, String singular, String plural) {
		return n + " " + (n == 1 ? singular : plural);
	}

	/** Junta o relatório ao longo da migração. */
	public static final class Builder {

		private int categories;

		private int reusedCategories;

		private int archivedCategories;

		private int payees;

		private int reusedPayees;

		private int learnedNames;

		private int rules;

		private int ignoredRecurring;

		private final List<String> leftOut = new ArrayList<>();

		private final List<String> toCheck = new ArrayList<>();

		private final List<Unmatched> withoutPluggy = new ArrayList<>();

		private Builder() {
		}

		public Builder categories(int created, int reused, int archived) {
			categories = created;
			reusedCategories = reused;
			archivedCategories = archived;
			return this;
		}

		public Builder payees(int created, int reused) {
			payees = created;
			reusedPayees = reused;
			return this;
		}

		public Builder learnedNames(int learned) {
			learnedNames = learned;
			return this;
		}

		public Builder rules(int migrated) {
			rules = migrated;
			return this;
		}

		public Builder ignoredRecurring(int migrated) {
			ignoredRecurring = migrated;
			return this;
		}

		public Builder leftOut(String line) {
			leftOut.add(line);
			return this;
		}

		public Builder toCheck(String line) {
			toCheck.add(line);
			return this;
		}

		public Builder withoutPluggy(List<Unmatched> unmatched) {
			withoutPluggy.addAll(unmatched);
			return this;
		}

		public MigrationReport build() {
			return new MigrationReport(categories, reusedCategories, archivedCategories, payees, reusedPayees,
					learnedNames, rules, ignoredRecurring, leftOut, toCheck, withoutPluggy);
		}
	}
}
