package dev.financas.application.transaction;

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.rule.Reclassifier;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: corrigir a categoria (e/ou o "extraordinario") de uma transacao, a partir
 * da gaveta.
 *
 * <ul>
 * <li>{@code updateRule = false}: so esta transacao muda (fica {@code MANUAL}, e nenhuma
 * regra futura a sobrescreve).</li>
 * <li>{@code updateRule = true}: a categoria vira a categoria padrao do favorecido
 * (cadastrado agora, se preciso), e o cadastro e reaplicado: as transacoes que o seguiam
 * - de qualquer mes e com qualquer nome do extrato do favorecido - e as pendentes mudam
 * junto. As que o usuario ajustou a mao ({@code MANUAL}) sao preservadas. O padrao do
 * favorecido nao marca extraordinario: isso e de regra com condicao (ADR-0012).</li>
 * </ul>
 *
 * @return quantas transacoes mudaram
 */
@Component
public class RecategorizeUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final PayeeRepository payeeRepository;
	private final Reclassifier reclassifier;
	private final ChangeRecorder recorder;

	public RecategorizeUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			PayeeRepository payeeRepository, Reclassifier reclassifier,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.payeeRepository = payeeRepository;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
	}

	public record Command(long transactionId, long categoryId, boolean extraordinary, boolean updateRule) {
	}

	@Transactional
	public int execute(Command command) {
		return recorder.within(ChangeCause.DRAWER, () -> executeRecorded(command));
	}

	private int executeRecorded(Command command) {
		Transaction transaction = find(command.transactionId());
		categoryRepository.findActive(command.categoryId());

		String key = transaction.counterpartyKey();
		boolean followsPayee = command.updateRule() && key != null;
		if (followsPayee && command.extraordinary()) {
			throw new IllegalArgumentException(
					"O padrão do favorecido não marca extraordinário: use uma regra com condição ou \"Só esta\"");
		}
		transactionRepository.save(transaction
			.categorize(command.categoryId(), followsPayee ? CategorySource.RULE : CategorySource.MANUAL)
			.withExtraordinary(command.extraordinary()));
		String label = Labels.category(categoryRepository, command.categoryId());
		if (!followsPayee) {
			recorder.describe("Correção: " + reclassifier.classifier().nameOf(transaction).name() + " → " + label);
			return 1;
		}
		recorder.describe("Sempre para " + transaction.originalName() + ": " + label);

		Instant now = Instant.now();
		Payee payee = payeeRepository.save(payeeRepository.findByKey(key)
			.orElseGet(() -> Payee.createFor(key, now))
			.withDefaultCategory(command.categoryId(), now));
		int changed = 1;
		for (Transaction other : reclassifier.reapply()) {
			if (!other.id().equals(transaction.id())) {
				changed++;
			}
		}
		return changed;
	}

	/**
	 * Quantas transacoes o escopo "sempre para este favorecido" alcanca: esta mais as que
	 * seguem o cadastro e as pendentes, com qualquer nome do extrato do favorecido. E o
	 * numero que a tela mostra antes de salvar; 0 se a transacao nao tem favorecido.
	 */
	public int ruleScope(long transactionId) {
		Transaction transaction = find(transactionId);
		String key = transaction.counterpartyKey();
		if (key == null) {
			return 0;
		}
		Set<String> keys = payeeRepository.findByKey(key).map(Payee::aliases).map(Set::copyOf).orElse(Set.of(key));
		return 1 + (int) reclassifier.followers()
			.stream()
			.filter(t -> !t.id().equals(transaction.id()) && keys.contains(t.counterpartyKey()))
			.count();
	}

	private Transaction find(long id) {
		return transactionRepository.findById(id)
			.orElseThrow(() -> new NoSuchElementException("Transação " + id + " não existe"));
	}
}
