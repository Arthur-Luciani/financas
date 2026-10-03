package dev.financas.application.rule;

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
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.rule.TextMatch;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Caso de uso: a regra da sidebar (ADR-0012, item 4). A partir de uma transacao - a direcao
 * e a dela; o favorecido ("e Aurora" ou "nome contem AURORA"), o valor, a descricao, o tipo
 * e o dia vem da tela -, edita a regra que ela ja segue (no mesmo lugar) ou cria uma no
 * topo da prioridade. "E o favorecido" cadastra o favorecido agora, se preciso.
 *
 * A transacao passa a seguir a regra: perde o nome proprio (se a regra da nome) e fica com
 * a categoria dela como {@code RULE}. O cadastro e reaplicado nas outras.
 */
@Component
public class AddRuleUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final PayeeRepository payeeRepository;
	private final RuleRepository ruleRepository;
	private final Reclassifier reclassifier;
	private final ChangeRecorder recorder;

	public AddRuleUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			PayeeRepository payeeRepository, RuleRepository ruleRepository, Reclassifier reclassifier,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.payeeRepository = payeeRepository;
		this.ruleRepository = ruleRepository;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
	}

	/**
	 * @param byPayee          a condicao de favorecido e "e o favorecido desta transacao"
	 *                         (todos os nomes do extrato dele)
	 * @param counterpartyOp   sem {@code byPayee}: como comparar o nome do extrato; nulo =
	 *                         qualquer favorecido
	 * @param counterpartyText o texto do nome ("AURORA")
	 * @param descriptionOp    como comparar a descricao; nulo = qualquer
	 * @param kinds            tipos aceitos; nulo ou vazio = qualquer
	 * @param amountMin        piso do valor; nulo = sem piso
	 * @param amountMax        teto do valor; nulo = sem teto
	 * @param dayMin           dia do mes a partir do qual vale; nulo = sem limite
	 * @param title            nome que a regra da; nulo ou igual ao do extrato = nenhum
	 * @param categoryId       categoria que a regra da; nula = nenhuma
	 * @param extraordinary    a regra marca extraordinario
	 */
	public record Command(long transactionId, boolean byPayee, TextMatch.Op counterpartyOp, String counterpartyText,
			TextMatch.Op descriptionOp, String descriptionText, Set<TransactionKind> kinds, BigDecimal amountMin,
			BigDecimal amountMax, Integer dayMin, Integer dayMax, String title, Long categoryId,
			boolean extraordinary) {
	}

	/** @return quantas transacoes mudaram (esta inclusive) */
	@Transactional
	public int execute(Command command) {
		return recorder.within(ChangeCause.DRAWER, () -> executeRecorded(command));
	}

	private int executeRecorded(Command command) {
		Transaction transaction = find(command.transactionId());
		if (command.categoryId() != null) {
			categoryRepository.findActive(command.categoryId());
		}
		Long payeeId = null;
		if (command.byPayee()) {
			String key = requireKey(transaction);
			Instant now = Instant.now();
			payeeId = payeeRepository.findByKey(key)
				.orElseGet(() -> payeeRepository.save(Payee.createFor(key, now)))
				.id();
		}
		Classifier classifier = reclassifier.classifier();
		Rule rule = ruleFrom(transaction, command, payeeId);
		check(classifier, transaction, rule, payeeId);

		// a transacao ja segue uma regra: salvar edita essa regra (no mesmo lugar); senao, cria
		// uma no topo
		Optional<Rule> followed = classifier.followedRule(transaction);
		Rule saved = ruleRepository.save(followed.map(old -> rule.withId(old.id()).withPriority(old.priority()))
			.orElseGet(() -> rule.withPriority(ruleRepository.topPriority())));

		recorder.describe((followed.isPresent() ? "Regra editada: " : "Regra: ")
				+ Labels.rule(saved, payeeRepository, categoryRepository));
		Transaction following = saved.title() != null ? transaction.withTitle(null) : transaction;
		if (saved.categoryId() != null) {
			following = following.categorize(saved.categoryId(), CategorySource.RULE);
		}
		transactionRepository.save(following);

		int changed = 1;
		for (Transaction other : reclassifier.reapply()) {
			if (!other.id().equals(transaction.id())) {
				changed++;
			}
		}
		return changed;
	}

	/**
	 * Quantas transacoes a regra alcancaria: esta mais as pendentes ou que seguem o cadastro
	 * e casam com a condicao. E o numero que a sidebar mostra.
	 */
	public int scope(Command command) {
		Transaction transaction = find(command.transactionId());
		Rule rule;
		if (command.byPayee()) {
			String key = requireKey(transaction);
			Optional<Payee> payee = payeeRepository.findByKey(key);
			rule = payee.isPresent() ? ruleFrom(transaction, command, payee.get().id())
					// favorecido ainda sem cadastro: o nome do extrato faz o papel dele
					: ruleFrom(transaction, command, null).withCounterparty(new TextMatch(TextMatch.Op.IS, key));
		}
		else {
			rule = ruleFrom(transaction, command, null);
		}
		Classifier classifier = reclassifier.classifier();
		return 1 + (int) reclassifier.followers()
			.stream()
			.filter(t -> !t.id().equals(transaction.id()))
			.filter(t -> rule.matches(t, classifier.payees().of(t).map(Payee::id).orElse(null)))
			.count();
	}

	private static Rule ruleFrom(Transaction transaction, Command command, Long payeeId) {
		String title = command.title() == null || command.title().isBlank()
				|| command.title().strip().equals(transaction.originalName()) ? null : command.title();
		TextMatch counterparty = command.byPayee() ? null
				: TextMatch.of(command.counterpartyOp(), command.counterpartyText());
		return new Rule(null, 0, true, payeeId, counterparty,
				TextMatch.of(command.descriptionOp(), command.descriptionText()), command.kinds(),
				Rule.directionOf(transaction), command.amountMin(), command.amountMax(), command.dayMin(),
				command.dayMax(), title, command.categoryId(), command.extraordinary());
	}

	private static void check(Classifier classifier, Transaction transaction, Rule rule, Long payeeId) {
		if (!rule.matches(transaction, payeeId)) {
			throw new IllegalArgumentException("A condição da regra não inclui esta transação");
		}
		if (classifier.onlyIdentifiesGeneric(rule)) {
			throw new IllegalArgumentException(
					"Favorecido genérico agrega compras diferentes: acrescente uma condição (valor, descrição…)");
		}
	}

	private static String requireKey(Transaction transaction) {
		String key = transaction.counterpartyKey();
		if (key == null) {
			throw new IllegalArgumentException("Esta transação não tem favorecido para receber uma regra");
		}
		return key;
	}

	private Transaction find(long id) {
		return transactionRepository.findById(id)
			.orElseThrow(() -> new NoSuchElementException("Transação " + id + " não existe"));
	}
}
