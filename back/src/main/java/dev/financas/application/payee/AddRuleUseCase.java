package dev.financas.application.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeRule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: a regra com condicao da sidebar (ADR-0008, item 5). A partir de uma
 * transacao - a direcao e a dela; o valor (exato, faixa, ate, acima de) e a descricao vem
 * da tela -, edita a regra que ela ja segue (no mesmo lugar) ou cria uma na frente das
 * outras regras do favorecido (cadastrado agora, se preciso).
 *
 * A transacao passa a seguir a regra: perde o nome proprio (se a regra da nome) e fica
 * com a categoria dela como {@code RULE}. O cadastro e reaplicado nas outras.
 */
@Component
public class AddRuleUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final PayeeRepository payeeRepository;
	private final PayeeReclassifier payeeReclassifier;
	private final ChangeRecorder recorder;

	public AddRuleUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			PayeeRepository payeeRepository, PayeeReclassifier payeeReclassifier,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.payeeRepository = payeeRepository;
		this.payeeReclassifier = payeeReclassifier;
		this.recorder = recorder;
	}

	/**
	 * @param amountMin   piso do valor; nulo = sem piso
	 * @param amountMax   teto do valor; nulo = sem teto
	 * @param description so com esta descricao do extrato; nula = qualquer uma
	 * @param title       nome que a regra da; nulo ou igual ao do extrato = nenhum
	 * @param categoryId  categoria que a regra da; nula = nenhuma
	 */
	public record Command(long transactionId, BigDecimal amountMin, BigDecimal amountMax, String description,
			String title, Long categoryId, boolean extraordinary) {
	}

	/** @return quantas transacoes mudaram (esta inclusive) */
	@Transactional
	public int execute(Command command) {
		return recorder.within(ChangeCause.DRAWER, () -> executeRecorded(command));
	}

	private int executeRecorded(Command command) {
		Transaction transaction = find(command.transactionId());
		String key = transaction.counterpartyKey();
		PayeeRule rule = ruleFrom(transaction, command);
		if (command.categoryId() != null) {
			categoryRepository.findActive(command.categoryId());
		}

		Instant now = Instant.now();
		Payee current = payeeRepository.findByKey(key).orElseGet(() -> Payee.createFor(key, now));
		// a transacao ja segue uma regra: salvar edita essa regra (no mesmo lugar); senao, cria
		// uma na frente das outras
		Optional<PayeeRule> followed = current.ruleFor(transaction);
		Payee payee = payeeRepository.save(followed.map(old -> current.withRuleReplaced(old, rule, now))
			.orElseGet(() -> current.withRuleFirst(rule, now)));

		String result = rule.title() != null ? rule.title() : "";
		if (rule.categoryId() != null) {
			result += (result.isEmpty() ? "" : " · ") + Labels.category(categoryRepository, rule.categoryId());
		}
		recorder.describe((followed.isPresent() ? "Regra editada de " : "Regra de ") + Labels.payee(payee) + ": R$ "
				+ describe(rule) + " → " + result);
		Transaction following = rule.title() != null ? transaction.withTitle(null) : transaction;
		if (rule.categoryId() != null) {
			following = following.categorize(rule.categoryId(), CategorySource.RULE)
				.withExtraordinary(command.extraordinary());
		}
		transactionRepository.save(following);

		int changed = 1;
		for (Transaction other : payeeReclassifier.reapply(payee.aliases())) {
			if (!other.id().equals(transaction.id())) {
				changed++;
			}
		}
		return changed;
	}

	/**
	 * Quantas transacoes a regra alcancaria: esta mais as do favorecido que seguem o
	 * cadastro ou estao pendentes e casam com a condicao. E o numero que a gaveta mostra.
	 */
	public int scope(Command command) {
		Transaction transaction = find(command.transactionId());
		PayeeRule rule = ruleFrom(transaction, command);
		String key = transaction.counterpartyKey();
		Set<String> keys = payeeRepository.findByKey(key).map(Payee::aliases).map(Set::copyOf).orElse(Set.of(key));
		return 1 + (int) payeeReclassifier.followers(keys)
			.stream()
			.filter(t -> !t.id().equals(transaction.id()) && rule.matches(t))
			.count();
	}

	/** "55.00", "3500.00 a 4500.00", "a partir de 100.00" (para o resumo do historico). */
	private static String describe(PayeeRule rule) {
		if (rule.amountMin() != null && rule.amountMax() != null) {
			return rule.amountMin().compareTo(rule.amountMax()) == 0 ? rule.amountMin().toPlainString()
					: rule.amountMin().toPlainString() + " a " + rule.amountMax().toPlainString();
		}
		if (rule.amountMin() != null) {
			return "a partir de " + rule.amountMin().toPlainString();
		}
		return rule.amountMax() != null ? "até " + rule.amountMax().toPlainString() : "qualquer valor";
	}

	private static PayeeRule ruleFrom(Transaction transaction, Command command) {
		if (transaction.counterpartyKey() == null) {
			throw new IllegalArgumentException("Esta transação não tem favorecido para receber uma regra");
		}
		String title = command.title() == null || command.title().isBlank()
				|| command.title().strip().equals(transaction.originalName()) ? null : command.title();
		// sem nome e sem categoria, a regra "so" confirmaria o nome do extrato
		PayeeRule rule = new PayeeRule(PayeeRule.directionOf(transaction), command.amountMin(), command.amountMax(),
				command.description(), title, command.categoryId());
		if (!rule.matches(transaction)) {
			throw new IllegalArgumentException("A condição da regra não inclui esta transação");
		}
		return rule;
	}

	private Transaction find(long id) {
		return transactionRepository.findById(id)
			.orElseThrow(() -> new NoSuchElementException("Transação " + id + " não existe"));
	}
}
