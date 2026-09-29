package dev.financas.application.transaction;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.rule.RuleRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.rule.CategorizationRule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Categoriza sozinho tudo o que da para categorizar sem perguntar ao usuario, na ordem:
 *
 * <ol>
 * <li><b>Entradas</b> (salario, Pix/TED recebido, rendimento) -> "Nao e gasto".</li>
 * <li><b>Estorno</b>: Pix devolvido + o Pix enviado de mesmo valor e favorecido que ele
 * anula -> os dois em "Nao e gasto" (um cancela o outro).</li>
 * <li><b>Regras aprendidas</b>: favorecido com regra -> categoria da regra (se ela nao
 * estiver arquivada).</li>
 * </ol>
 *
 * Atua so sobre transacoes pendentes e e idempotente: roda depois de cada import e na
 * subida do app (para aplicar a extratos importados antes desta versao).
 */
@Component
public class AutoCategorizer {

	private static final Set<TransactionKind> INCOME = EnumSet.of(TransactionKind.TRANSFER_RECEIVED,
			TransactionKind.PIX_RECEIVED, TransactionKind.INVESTMENT_YIELD);

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final RuleRepository ruleRepository;

	public AutoCategorizer(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			RuleRepository ruleRepository) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.ruleRepository = ruleRepository;
	}

	/** @return quantas transacoes pendentes foram categorizadas */
	@Transactional
	public int categorizePending() {
		long notSpending = categoryRepository.findByCode(Category.NOT_SPENDING)
			.orElseThrow(() -> new IllegalStateException("Categoria " + Category.NOT_SPENDING + " nao existe"))
			.id();

		Map<Long, Transaction> changed = new LinkedHashMap<>();
		List<Transaction> pending = new ArrayList<>(transactionRepository.findPending());

		for (Transaction t : pending) {
			if (INCOME.contains(t.kind()) && t.amount().signum() > 0) {
				changed.put(t.id(), t.categorize(notSpending, CategorySource.AUTO));
			}
		}
		pairRefunds(pending, changed, notSpending);
		Set<Long> archived = new HashSet<>();
		categoryRepository.findAll().stream().filter(Category::archived).forEach(c -> archived.add(c.id()));
		for (Transaction t : pending) {
			if (changed.containsKey(t.id()) || t.counterpartyKey() == null) {
				continue;
			}
			// regra para categoria arquivada fica suspensa: a transacao vai para a revisao
			Optional<CategorizationRule> rule = ruleRepository.findByCounterpartyKey(t.counterpartyKey())
				.filter(r -> !archived.contains(r.categoryId()));
			rule.ifPresent(r -> changed.put(t.id(), t.categorize(r.categoryId(), CategorySource.RULE)));
		}

		transactionRepository.saveAll(List.copyOf(changed.values()));
		return changed.size();
	}

	/**
	 * Para cada Pix devolvido pendente, procura o Pix enviado pendente mais recente (ate a
	 * data da devolucao) com o mesmo favorecido e o mesmo valor, ainda nao pareado.
	 */
	private static void pairRefunds(List<Transaction> pending, Map<Long, Transaction> changed, long notSpending) {
		Set<Long> paired = new HashSet<>();
		for (Transaction refund : pending) {
			if (refund.kind() != TransactionKind.PIX_RETURNED || changed.containsKey(refund.id())
					|| refund.counterpartyKey() == null) {
				continue;
			}
			Transaction original = null;
			for (Transaction candidate : pending) {
				boolean matches = candidate.kind() == TransactionKind.PIX_SENT && !paired.contains(candidate.id())
						&& !changed.containsKey(candidate.id())
						&& refund.counterpartyKey().equals(candidate.counterpartyKey())
						&& candidate.amount().negate().compareTo(refund.amount()) == 0
						&& !candidate.date().isAfter(refund.date());
				if (matches && (original == null || !candidate.date().isBefore(original.date()))) {
					original = candidate;
				}
			}
			if (original != null) {
				paired.add(original.id());
				changed.put(refund.id(), refund.categorize(notSpending, CategorySource.AUTO));
				changed.put(original.id(), original.categorize(notSpending, CategorySource.AUTO));
			}
		}
	}
}
