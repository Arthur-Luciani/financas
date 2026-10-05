package dev.financas.application.rule;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.DerivedState;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/**
 * Aplica o cadastro (regras e padrao dos favorecidos, ADR-0012) as transacoes. Mexe so nas
 * pendentes e nas que ja seguiam o cadastro ({@code RULE}); as escolhidas pelo usuario
 * ({@code MANUAL}) e as do sistema ({@code AUTO}) ficam como estao.
 *
 * <ul>
 * <li>o cadastro da uma categoria -> a transacao vai para ela como {@code RULE}, e o
 * extraordinario e o que as regras dizem;</li>
 * <li>nao da mais (regra excluida, categoria arquivada, chave separada) -> uma {@code RULE}
 * volta a ficar pendente: o motivo da categoria sumiu.</li>
 * </ul>
 *
 * Uma regra pode alcancar transacoes de qualquer favorecido, entao a reaplicacao passa por
 * todas as que seguem o cadastro (o volume de um usuario e pequeno).
 *
 * Tambem grava, em todas as transacoes, o que o cadastro resolve para elas (nome,
 * favorecido, regras; {@link Resolution}): ao fim de cada lote, como {@link DerivedState}.
 */
@Component
public class Reclassifier implements DerivedState {

	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final RuleRepository ruleRepository;
	private final CategoryRepository categoryRepository;

	public Reclassifier(TransactionRepository transactionRepository, PayeeRepository payeeRepository,
			RuleRepository ruleRepository, CategoryRepository categoryRepository) {
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.ruleRepository = ruleRepository;
		this.categoryRepository = categoryRepository;
	}

	/** O retrato do cadastro agora: favorecidos e regras. */
	public Classifier classifier() {
		return Classifier.of(payeeRepository.book(), ruleRepository.findAll());
	}

	/**
	 * Reaplica o cadastro em todas as transacoes que ele alcanca.
	 *
	 * @return as transacoes que mudaram
	 */
	@Transactional
	public List<Transaction> reapply() {
		Suggester suggester = suggester();
		List<Transaction> changed = new ArrayList<>();
		for (Transaction t : followers()) {
			Transaction next = suggester.apply(t);
			if (next != t) {
				changed.add(transactionRepository.save(next));
			}
		}
		return changed;
	}

	/**
	 * Grava a resolucao de cada transacao que mudou: nome, favorecido e regras. Roda ao fim
	 * de cada lote (e na subida, que preenche as transacoes de antes da V16).
	 */
	@Override
	@Transactional
	public void refresh() {
		Classifier classifier = classifier();
		for (Transaction t : transactionRepository.findAll()) {
			Resolution resolution = classifier.resolve(t);
			if (!resolution.equals(t.resolution())) {
				transactionRepository.save(t.withResolution(resolution));
			}
		}
	}

	/** Transacoes que o cadastro alcanca: pendentes ou {@code RULE}. */
	public List<Transaction> followers() {
		return transactionRepository.findAll()
			.stream()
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
		return new Suggester(classifier(), notSpending, archived);
	}

	/**
	 * O que o cadastro da a uma transacao. Categoria arquivada fica suspensa: a regra seguinte
	 * vale, ou a transacao vai para a revisao.
	 */
	public record Suggester(Classifier classifier, long notSpendingId, Set<Long> archived) {

		public Long categoryFor(Transaction transaction) {
			return classifier.categoryFor(transaction, notSpendingId, archived);
		}

		/**
		 * A transacao (pendente ou {@code RULE}) como o cadastro a deixa; a mesma instancia se
		 * nada muda.
		 */
		public Transaction apply(Transaction t) {
			Long category = categoryFor(t);
			if (category != null) {
				boolean extraordinary = classifier.extraordinary(t);
				if (category.equals(t.categoryId()) && t.categorySource() == CategorySource.RULE
						&& t.extraordinary() == extraordinary) {
					return t;
				}
				return t.categorize(category, CategorySource.RULE).withExtraordinary(extraordinary);
			}
			if (t.categorySource() == CategorySource.RULE) {
				return t.uncategorize().withExtraordinary(false);
			}
			return t;
		}
	}
}
