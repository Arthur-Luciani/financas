package dev.financas.boot.domain.migration;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import java.util.ArrayList;
import java.util.List;

import dev.financas.boot.domain.migration.NameMatcher.Unmatched;

/**
 * O resultado da migração do app antigo: o que entrou no Cofre, o que ficou de fora e por quê, o que
 * merece uma olhada e as transações antigas sem par entre os lançamentos de fato (essas só deixam de
 * ensinar nomes: nenhuma decisão delas migra). O texto para o usuário é da infra.
 */
public record MigrationReport(int categories, int reusedCategories, int archivedCategories, int payees,
		int reusedPayees, int learnedNames, int rules, int ignoredRecurring, List<String> leftOut,
		List<String> toCheck, List<Unmatched> unmatched) {

	public MigrationReport {
		leftOut = List.copyOf(leftOut);
		toCheck = List.copyOf(toCheck);
		unmatched = List.copyOf(unmatched);
	}

	public static Builder builder() {
		return new Builder();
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

		private final List<Unmatched> unmatched = new ArrayList<>();

		private Builder() {
		}

		@CanIgnoreReturnValue
		public Builder categories(int created, int reused, int archived) {
			categories = created;
			reusedCategories = reused;
			archivedCategories = archived;
			return this;
		}

		@CanIgnoreReturnValue
		public Builder payees(int created, int reused) {
			payees = created;
			reusedPayees = reused;
			return this;
		}

		@CanIgnoreReturnValue
		public Builder learnedNames(int learned) {
			learnedNames = learned;
			return this;
		}

		@CanIgnoreReturnValue
		public Builder rules(int migrated) {
			rules = migrated;
			return this;
		}

		@CanIgnoreReturnValue
		public Builder ignoredRecurring(int migrated) {
			ignoredRecurring = migrated;
			return this;
		}

		@CanIgnoreReturnValue
		public Builder leftOut(String line) {
			leftOut.add(line);
			return this;
		}

		@CanIgnoreReturnValue
		public Builder toCheck(String line) {
			toCheck.add(line);
			return this;
		}

		@CanIgnoreReturnValue
		public Builder unmatched(List<Unmatched> transactions) {
			unmatched.addAll(transactions);
			return this;
		}

		public MigrationReport build() {
			return new MigrationReport(categories, reusedCategories, archivedCategories, payees, reusedPayees,
					learnedNames, rules, ignoredRecurring, leftOut, toCheck, unmatched);
		}
	}
}
