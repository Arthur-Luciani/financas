package dev.financas.application.transaction;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import dev.financas.domain.category.Category;
import dev.financas.domain.transaction.Transaction;

/**
 * "Para onde foi" o dinheiro no mes.
 *
 * @param spent                     total gasto (positivo), com extraordinarios
 * @param spentWithoutExtraordinary total gasto do "dia a dia", sem extraordinarios
 * @param income                    total de entradas (salario, rendimento, Pix recebido)
 * @param pendingCount              transacoes do mes ainda sem categoria
 * @param categories                gasto por categoria de topo, do maior para o menor (com
 *                                  extraordinarios); as pendentes ficam num grupo com
 *                                  {@code category == null}
 * @param incomes                   as transacoes de entrada
 */
public record MonthSummary(YearMonth period, BigDecimal spent, BigDecimal spentWithoutExtraordinary,
		BigDecimal income, int pendingCount, List<CategorySpending> categories, List<Transaction> incomes) {

	/** Saldo do mes: entradas menos o gasto total (com extraordinarios). */
	public BigDecimal balance() {
		return income.subtract(spent);
	}

	/**
	 * Gasto de uma categoria de topo. O total e a soma das partes: cada transacao esta em
	 * exatamente uma {@link Part}.
	 *
	 * @param category nula para o grupo "Sem categoria"
	 * @param parts    uma por subcategoria usada no mes, mais uma com {@code category ==
	 *                 null} para o que foi categorizado so na categoria de topo ("geral");
	 *                 do maior para o menor
	 */
	public record CategorySpending(Category category, Totals totals, List<Part> parts) {
	}

	/** @param subcategory nula para a parte "geral" da categoria de topo */
	public record Part(Category subcategory, Totals totals, List<Transaction> transactions) {
	}

	/**
	 * @param total                     gasto (positivo), com extraordinarios
	 * @param totalWithoutExtraordinary idem, sem extraordinarios
	 */
	public record Totals(BigDecimal total, BigDecimal totalWithoutExtraordinary) {

		public static final Totals ZERO = new Totals(BigDecimal.ZERO, BigDecimal.ZERO);

		public static Totals of(List<Transaction> transactions) {
			BigDecimal total = BigDecimal.ZERO;
			BigDecimal withoutExtraordinary = BigDecimal.ZERO;
			for (Transaction t : transactions) {
				BigDecimal spent = t.amount().negate();
				total = total.add(spent);
				if (!t.extraordinary()) {
					withoutExtraordinary = withoutExtraordinary.add(spent);
				}
			}
			return new Totals(total, withoutExtraordinary);
		}

		public Totals plus(Totals other) {
			return new Totals(total.add(other.total), totalWithoutExtraordinary.add(other.totalWithoutExtraordinary));
		}
	}
}
