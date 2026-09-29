package dev.financas.application.payee;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Aplica o cadastro dos favorecidos as transacoes (ADR-0008, item 4). Mexe so nas
 * pendentes e nas que ja seguiam o cadastro ({@code RULE}); as escolhidas pelo usuario
 * ({@code MANUAL}) e as do sistema ({@code AUTO}) ficam como estao.
 *
 * <ul>
 * <li>o cadastro da uma categoria (padrao, ou "Nao e gasto" para saida a "sou eu") ->
 * a transacao vai para ela como {@code RULE};</li>
 * <li>nao da mais (categoria removida, arquivada ou chave separada) -> uma {@code RULE}
 * volta a ficar pendente: o motivo da categoria sumiu.</li>
 * </ul>
 */
@Component
public class PayeeReclassifier {

	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final CategoryRepository categoryRepository;

	public PayeeReclassifier(TransactionRepository transactionRepository, PayeeRepository payeeRepository,
			CategoryRepository categoryRepository) {
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.categoryRepository = categoryRepository;
	}

	/**
	 * Reaplica o cadastro nas transacoes com estes nomes do extrato.
	 *
	 * @return as transacoes que mudaram
	 */
	@Transactional
	public List<Transaction> reapply(Collection<String> keys) {
		Suggester suggester = suggester();
		List<Transaction> changed = new ArrayList<>();
		for (Transaction t : followers(keys)) {
			Long category = suggester.categoryFor(t);
			if (category != null) {
				if (!category.equals(t.categoryId()) || t.categorySource() != CategorySource.RULE) {
					changed.add(transactionRepository.save(t.categorize(category, CategorySource.RULE)));
				}
			}
			else if (t.categorySource() == CategorySource.RULE) {
				changed.add(transactionRepository.save(t.uncategorize()));
			}
		}
		return changed;
	}

	/** Transacoes com estes nomes do extrato que o cadastro alcanca: pendentes ou {@code RULE}. */
	public List<Transaction> followers(Collection<String> keys) {
		Set<String> wanted = Set.copyOf(keys);
		return transactionRepository.findAll()
			.stream()
			.filter(t -> t.counterpartyKey() != null && wanted.contains(t.counterpartyKey()))
			.filter(t -> t.isPending() || t.categorySource() == CategorySource.RULE)
			.toList();
	}

	/** Retrato do cadastro para decidir a categoria de varias transacoes. */
	public Suggester suggester() {
		long notSpending = categoryRepository.findByCode(Category.NOT_SPENDING)
			.orElseThrow(() -> new IllegalStateException("Categoria " + Category.NOT_SPENDING + " nao existe"))
			.id();
		Set<Long> archived = new HashSet<>();
		categoryRepository.findAll().stream().filter(Category::archived).forEach(c -> archived.add(c.id()));
		return new Suggester(payeeRepository.book(), notSpending, archived);
	}

	/**
	 * A categoria que o cadastro da a uma transacao. Categoria arquivada fica suspensa: a
	 * transacao vai para a revisao.
	 */
	public record Suggester(PayeeBook book, long notSpendingId, Set<Long> archived) {

		public Long categoryFor(Transaction transaction) {
			return book.of(transaction)
				.map((Payee p) -> p.categoryFor(transaction, notSpendingId))
				.filter(Objects::nonNull)
				.filter(c -> !archived.contains(c))
				.orElse(null);
		}
	}
}
