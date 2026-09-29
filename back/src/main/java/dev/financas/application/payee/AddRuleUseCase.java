package dev.financas.application.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeRule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: o escopo "sempre que for R$ X para Fulano" da gaveta (ADR-0008, item 5).
 * Cria uma regra com condicao a partir de uma transacao - a direcao e a dela; o valor
 * (exato ou faixa) e a descricao vem da tela - e a poe na frente das outras regras do
 * favorecido (cadastrado agora, se preciso).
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

	public AddRuleUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			PayeeRepository payeeRepository, PayeeReclassifier payeeReclassifier) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.payeeRepository = payeeRepository;
		this.payeeReclassifier = payeeReclassifier;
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
		Transaction transaction = find(command.transactionId());
		String key = transaction.counterpartyKey();
		PayeeRule rule = ruleFrom(transaction, command);
		if (command.categoryId() != null) {
			categoryRepository.findActive(command.categoryId());
		}

		Instant now = Instant.now();
		Payee payee = payeeRepository.save(
				payeeRepository.findByKey(key).orElseGet(() -> Payee.createFor(key, now)).withRuleFirst(rule, now));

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
