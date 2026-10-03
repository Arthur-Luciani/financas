package dev.financas.application.rule;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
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
 * a categoria dela como {@code RULE}. As manuais escolhidas na previa ({@code adopt})
 * tambem. O cadastro e reaplicado nas outras. Antes de salvar, {@link #preview} mostra o
 * que muda (ADR-0012, item 5).
 */
@Component
public class AddRuleUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final PayeeRepository payeeRepository;
	private final RuleRepository ruleRepository;
	private final Reclassifier reclassifier;
	private final RulePreviewer previewer;
	private final ChangeRecorder recorder;

	public AddRuleUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			PayeeRepository payeeRepository, RuleRepository ruleRepository, Reclassifier reclassifier,
			RulePreviewer previewer, ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.payeeRepository = payeeRepository;
		this.ruleRepository = ruleRepository;
		this.reclassifier = reclassifier;
		this.previewer = previewer;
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
	 * @param adopt            transacoes {@code MANUAL} que passam a seguir a regra (a previa
	 *                         as lista); nulo = nenhuma
	 * @param aboveRuleId      poe a regra logo acima desta (a previa mostra quem a esconde);
	 *                         nulo = no topo (nova) ou onde estava (edicao)
	 */
	public record Command(long transactionId, boolean byPayee, TextMatch.Op counterpartyOp, String counterpartyText,
			TextMatch.Op descriptionOp, String descriptionText, Set<TransactionKind> kinds, BigDecimal amountMin,
			BigDecimal amountMax, Integer dayMin, Integer dayMax, String title, Long categoryId,
			boolean extraordinary, Set<Long> adopt, Long aboveRuleId) {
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

		if (command.aboveRuleId() != null) {
			RuleOrder.placeAbove(ruleRepository, saved, command.aboveRuleId());
		}

		recorder.describe((followed.isPresent() ? "Regra editada: " : "Regra: ")
				+ Labels.rule(saved, payeeRepository, categoryRepository));
		transactionRepository.save(following(transaction, saved));
		Set<Long> touched = new HashSet<>(Set.of(transaction.id()));
		if (command.adopt() != null) {
			for (long id : command.adopt()) {
				Transaction manual = find(id);
				if (id != transaction.id() && manual.categorySource() == CategorySource.MANUAL
						&& saved.matches(manual, classifier.payees().of(manual).map(Payee::id).orElse(null))) {
					transactionRepository.save(following(manual, saved));
					touched.add(id);
				}
			}
		}

		for (Transaction other : reclassifier.reapply()) {
			touched.add(other.id());
		}
		int changed = touched.size();
		return changed;
	}

	/**
	 * O que salvar faria, sem gravar nada (nem o favorecido). Sem condicao alem do
	 * favorecido, e o padrao dele que muda (categoria padrao e apelido); senao, a regra que
	 * a transacao segue (editada no lugar) ou uma nova no topo.
	 */
	public RulePreviewer.Preview preview(Command command) {
		Transaction transaction = find(command.transactionId());
		Classifier classifier = reclassifier.classifier();
		Optional<Payee> payee = command.byPayee()
				? payeeRepository.findByKey(requireKey(transaction)) : Optional.empty();
		Long payeeId = payee.map(Payee::id).orElse(null);
		Rule asked = ruleFrom(transaction, command, payeeId);
		// favorecido ainda sem cadastro: o nome do extrato faz o papel dele
		Rule rule = command.byPayee() && payeeId == null
				? asked.withCounterparty(new TextMatch(TextMatch.Op.IS, transaction.counterpartyKey())) : asked;
		check(classifier, transaction, rule, payeeId);

		Optional<Rule> followed = classifier.followedRule(transaction);
		Rule draft = followed.map(old -> rule.withId(old.id()).withPriority(old.priority()))
			.orElseGet(() -> rule.withId(RulePreviewer.DRAFT_ID).withPriority(topPriority(classifier)));
		if (command.aboveRuleId() != null) {
			int above = classifier.rules()
				.stream()
				.filter(r -> r.id().equals(command.aboveRuleId()))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Regra " + command.aboveRuleId() + " não existe"))
				.priority();
			draft = draft.withPriority(above - 1);
		}
		List<Rule> rules = new ArrayList<>(classifier.rules());
		Long replaced = draft.id();
		rules.removeIf(r -> r.id().equals(replaced));
		rules.add(draft);
		Rule simulated = draft;
		return previewer.preview(Classifier.of(classifier.payees(), rules), draft, transaction.id(),
				t -> following(t, simulated));
	}

	/**
	 * A previa do padrao do favorecido ("Regra" sem condicao na sidebar): a categoria padrao
	 * e o apelido mudam, e a transacao passa a segui-los.
	 *
	 * @param nickname   apelido novo; nulo = nao mexe
	 * @param categoryId categoria padrao nova; nula = nao mexe
	 */
	public RulePreviewer.Preview previewPayee(long transactionId, String nickname, Long categoryId) {
		Transaction transaction = find(transactionId);
		String key = requireKey(transaction);
		Classifier classifier = reclassifier.classifier();
		Instant now = Instant.now();
		Payee payee = classifier.payees().byKey(key).orElseGet(() -> Payee.createFor(key, now));
		if (categoryId != null) {
			payee = payee.withDefaultCategory(categoryId, now);
		}
		if (nickname != null) {
			payee = payee.withNickname(nickname.strip().equals(transaction.originalName()) ? null : nickname, now);
		}
		List<Payee> payees = new ArrayList<>(classifier.payees().all());
		Payee changed = payee;
		payees.removeIf(p -> p.aliases().contains(key));
		payees.add(changed);
		UnaryOperator<Transaction> forced = t -> {
			Transaction next = nickname != null ? t.withTitle(null) : t;
			return categoryId != null ? next.categorize(categoryId, CategorySource.RULE) : next;
		};
		return previewer.preview(Classifier.of(PayeeBook.of(payees), classifier.rules()), null, transactionId,
				forced);
	}

	/** A transacao seguindo a regra: sem nome proprio se a regra da nome, com a categoria dela. */
	private static Transaction following(Transaction t, Rule rule) {
		Transaction next = rule.title() != null ? t.withTitle(null) : t;
		return rule.categoryId() != null ? next.categorize(rule.categoryId(), CategorySource.RULE) : next;
	}

	private static int topPriority(Classifier classifier) {
		return classifier.rules().stream().mapToInt(Rule::priority).min().orElse(1) - 1;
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
