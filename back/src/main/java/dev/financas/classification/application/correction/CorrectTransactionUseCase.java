package dev.financas.classification.application.correction;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Outcome;
import dev.financas.classification.application.Outcomes;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.resolution.GetResolutionUseCase;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.application.rule.PreviewReport;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.preview.RulePreview;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.RuleOrder;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: a correção de uma transação (a sidebar e a revisão; ADR-0008, item 5; ADR-0012, item
 * 4), numa ação só e numa alteração só.
 *
 * <ul>
 * <li>{@link Scope#ONLY_THIS}: a conta (como {@code MANUAL}), o nome, a anotação e o extraordinário
 * valem só para esta.</li>
 * <li>{@link Scope#PAYEE} ("Sempre para Fulano"): a conta é a da regra do favorecido que decide esta
 * transação, editada, ou, sem ela, uma regra nova sem direção abaixo das existentes (ADR-0036); o favorecido é
 * cadastrado agora, se preciso. Na sidebar, o nome digitado vira o apelido; na revisão, é o nome desta
 * transação (ADR-0033, item 2). O extraordinário vale só para esta, que fica como escolha manual na
 * conta.</li>
 * <li>{@link Scope#RULE}: a regra da sidebar, com as condições dadas; edita no lugar a regra que a
 * transação já segue, senão cria uma no topo.</li>
 * </ul>
 *
 * Nos dois últimos, a transação passa a seguir o cadastro, e o cadastro é reaplicado ao fim da alteração: as
 * pendentes que ele passa a alcançar saem da fila juntas. As já classificadas ficam (ADR-0033, item 3),
 * salvo as pedidas em {@code adopt} ("aplicar também"), que passam a seguir o cadastro junto.
 */
@Component
public class CorrectTransactionUseCase {

	/** O id de mentira do favorecido ainda sem cadastro na prévia. */
	private static final long PREVIEW_PAYEE_ID = Long.MAX_VALUE;

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final RuleRepository rules;

	private final EditPayeesUseCase editPayees;

	private final EditRulesUseCase editRules;

	private final Reclassifier reclassifier;

	private final ChangeRecorder recorder;

	private final Outcomes outcomes;

	private final GetResolutionUseCase resolutions;

	public CorrectTransactionUseCase(TransactionRepository transactions, AccountRepository accounts,
			RuleRepository rules, EditPayeesUseCase editPayees, EditRulesUseCase editRules, Reclassifier reclassifier,
			ChangeRecorder recorder, Outcomes outcomes, GetResolutionUseCase resolutions) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.rules = rules;
		this.editPayees = editPayees;
		this.editRules = editRules;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
		this.outcomes = outcomes;
		this.resolutions = resolutions;
	}

	public enum Scope {
		ONLY_THIS, PAYEE, RULE
	}

	/**
	 * As condições da regra, as mesmas de {@code /api/rules} (ADR-0038, item 1).
	 *
	 * @param payeeId            o favorecido cadastrado; nulo = qualquer
	 * @param payeeOfTransaction a condição de favorecido é "o favorecido desta transação" (cadastrado agora, se
	 *                           preciso); não vem junto com {@code payeeId}
	 * @param direction          nula = vale para entrada e saída
	 * @param accountId          a conta do lançamento de fato; nula = qualquer
	 */
	public record RuleDraft(Long payeeId, boolean payeeOfTransaction, TextMatch.Op counterpartyOp,
			String counterpartyText, TextMatch.Op descriptionOp, String descriptionText, Set<Channel> channels,
			Direction direction, BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax,
			Long accountId, String document) {
	}

	/**
	 * O pedido de correção de uma transação.
	 *
	 * @param accountId     a conta de contrapartida; nula = não mexe (em {@code ONLY_THIS})
	 * @param title         o nome digitado; nulo = não mexe; vazio tira
	 * @param note          a anotação; nula = não mexe; vazia tira (só em {@code ONLY_THIS})
	 * @param extraordinary nulo = não mexe
	 * @param rule          as condições, em {@code RULE}
	 * @param adopt         "aplicar também": as já classificadas que passam a seguir a mudança (a prévia as
	 *                      lista); em {@code RULE}, as que a regra casa, manuais ou não; em {@code PAYEE},
	 *                      as do favorecido classificadas pelo app
	 * @param aboveRuleId   põe a regra logo acima desta (a prévia diz quem a esconde)
	 */
	public record Command(long transactionId, Scope scope, Long accountId, String title, String note,
			Boolean extraordinary, RuleDraft rule, Set<Long> adopt, Long aboveRuleId) {

		public Command {
			Objects.requireNonNull(scope, "scope must not be null");
			adopt = adopt == null ? Set.of() : Set.copyOf(adopt);
		}
	}

	/**
	 * A transação como ficou e o que a correção gravou (para o aviso).
	 *
	 * @param resolution o que a tela de resolução mostra dela depois da correção, lido na mesma transação do banco
	 *                   (ADR-0053: sem reler o que a correção já leu)
	 * @param outcome    o que foi gravado, com a contagem da alteração
	 */
	public record Corrected(Transaction transaction, GetResolutionUseCase.View resolution, Outcome outcome) {
	}

	/** A correção da sidebar numa alteração da causa do escopo: transação, favorecidos ou regras. */
	@Transactional
	public Recorded<Corrected> correct(Command command) {
		ChangeCause cause = switch (command.scope()) {
			case ONLY_THIS -> ChangeCause.TRANSACTION;
			case PAYEE -> ChangeCause.PAYEES;
			case RULE -> ChangeCause.RULES;
		};
		Recorded<Outcome> recorded = recorder.recorded(cause, () -> apply(command, false));
		Outcome outcome = recorded.value().withAlong(outcomes.along(recorded.changeSetId(), command.transactionId()));
		GetResolutionUseCase.View view = resolutions.of(command.transactionId());
		return new Recorded<>(new Corrected(view.transaction(), view, outcome), recorded.changeSetId());
	}

	/**
	 * A decisão da revisão, dentro da alteração de revisão de quem chama: só esta, sempre para o favorecido ou uma regra
	 * criada ali (o diálogo de regra); o nome digitado é sempre desta transação (ADR-0033, item 2). Devolve o que foi
	 * gravado, sem a contagem da alteração: quem abriu a alteração a conta quando ela fecha.
	 */
	@Transactional
	public Outcome review(Command command) {
		return recorder.within(ChangeCause.REVIEW, () -> apply(command, true));
	}

	/** O que salvar faria (só nos escopos que mexem no cadastro), sem gravar nada. */
	@Transactional(readOnly = true)
	public PreviewReport preview(Command command) {
		return preview(command, Reclassifier.BATCH);
	}

	/**
	 * A prévia passando pelo histórico em lotes de {@code batch} (#558, etapa 5): cada lote com o classificador das
	 * transações dele e da origem, e a mudança simulada sobre ele; o relatório é o mesmo para qualquer tamanho.
	 */
	@Transactional(readOnly = true)
	public PreviewReport preview(Command command, int batch) {
		Transaction tx = transactions.findExisting(command.transactionId());
		if (command.scope() == Scope.ONLY_THIS) {
			throw new IllegalArgumentException("A prévia é de uma mudança no cadastro");
		}
		Also cited = cited(command);
		Account suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		PreviewReport.Combined combined = new PreviewReport.Combined(null);
		Reclassifier.inBatches(transactions::findBatch, batch, lot -> {
			List<Transaction> classified = new ArrayList<>(lot);
			if (lot.stream().noneMatch(other -> other.id().equals(tx.id()))) {
				classified.add(tx);
			}
			Classifier now = reclassifier.classifierFor(classified, cited);
			Simulation simulated = simulate(command, tx, now, suspense);
			combined.add(RulePreview.of(lot, now, simulated.after(), simulated.draft(), tx.id(), simulated.forced()), now,
					simulated.after());
		});
		return combined.report();
	}

	/**
	 * A mudança simulada sobre o cadastro de agora (o classificador de um lote, que sempre tem a origem): o cadastro
	 * depois, a regra criada ou editada (nula se só o favorecido muda) e o que acontece com a origem antes de reaplicar.
	 */
	private record Simulation(Classifier after, @Nullable Rule draft, UnaryOperator<Transaction> forced) {
	}

	private Simulation simulate(Command command, Transaction tx, Classifier now, Account suspense) {
		return switch (command.scope()) {
			case ONLY_THIS -> throw new IllegalArgumentException("A prévia é de uma mudança no cadastro");
			case PAYEE -> {
				Payee payee = now.payees()
					.resolveOrDraft(counterparty(tx))
					.orElseThrow(() -> new IllegalArgumentException("Esta transação não tem contraparte para virar favorecido"));
				Optional<Entry> fact = Classifier.theFact(tx);
				Payee asked = nicknamed(tx, command, payee, command.title() != null);
				asked = asked.id() == null ? asked.withId(PREVIEW_PAYEE_ID) : asked;
				List<Rule> rulesAfter = new ArrayList<>(now.rules());
				Rule draft = null;
				if (command.accountId() != null) {
					requireSingleFact(fact);
					editPayees.requireServes(payee, accounts.findExisting(command.accountId()));
					Optional<Rule> deciding = payee.id() == null ? Optional.empty()
							: PayeeRules.deciding(now.rules(), payee.id(), fact.get());
					draft = deciding
						.map(rule -> rule.withActions(new Rule.Actions(null, command.accountId(), false)))
						.orElseGet(() -> PayeeRules.rule(payee.id() == null ? PREVIEW_PAYEE_ID : payee.id(), null, command.accountId())
							.withId(RulePreview.DRAFT_ID)
							.withPriority(rulesAfter.stream().mapToInt(Rule::priority).max().orElse(0) + 1));
					long replaced = draft.id();
					rulesAfter.removeIf(rule -> rule.id() == replaced);
					rulesAfter.add(draft);
				}
				yield new Simulation(now.withPayees(now.payees().with(asked)).withRules(rulesAfter), draft,
						following(command.title() != null, suspense));
			}
			case RULE -> {
				Optional<Payee> payee = now.payees().resolve(counterparty(tx));
				Optional<Rule> followed = now.followedRule(tx);
				Long txPayeeId = payee.map(Payee::id).orElse(null);
				Rule asked = ruleFrom(tx, command, command.rule().payeeOfTransaction() ? txPayeeId : null,
						followed.map(Rule::then).orElse(null));
				// favorecido ainda sem cadastro: o nome informado faz o papel dele
				Rule rule = needsPayee(command) && payee.isEmpty()
						? asked.withConditions(asked.when().withPayee(null)
							.withCounterparty(new TextMatch(TextMatch.Op.IS, counterparty(tx).name())))
						: asked;
				requireMatches(tx, rule, txPayeeId);
				EditRulesUseCase.check(rule, now);
				Rule draft = followed.map(old -> rule.withId(old.id()).withPriority(old.priority()))
					.orElseGet(() -> rule.withId(RulePreview.DRAFT_ID).withPriority(EditRulesUseCase.topPriority(now)));
				List<Rule> after = new ArrayList<>(now.rules());
				if (command.aboveRuleId() != null) {
					if (followed.isPresent() && command.aboveRuleId().equals(followed.get().id())) {
						throw new IllegalArgumentException("A regra não fica acima dela mesma");
					}
					// a mesma renumeração da gravação, para a prévia e a gravação concordarem num empate
					after = new ArrayList<>(RuleOrder.above(now.rules(), draft, command.aboveRuleId()));
					long placed = draft.id();
					draft = after.stream().filter(r -> r.id() == placed).findFirst().orElseThrow();
				}
				else {
					long replaced = draft.id();
					after.removeIf(r -> r.id() == replaced);
					after.add(draft);
				}
				yield new Simulation(now.withRules(after), draft, following(rule.then().title() != null, suspense));
			}
		};
	}

	// Cada caso é um bloco longo que termina em return; como switch de expressão, todos virariam yield.
	@SuppressWarnings("RefactorSwitch")
	private Outcome apply(Command command, boolean review) {
		// a transação e as que ela leva junto (só "Sempre para" e regra levam), numa leitura só (#565): o classificador
		// é delas (#558)
		long txId = command.transactionId();
		Set<Long> adopt = command.scope() == Scope.ONLY_THIS ? Set.of() : command.adopt();
		Map<Long, Transaction> read = new HashMap<>();
		transactions.findByIds(Stream.concat(Stream.of(txId), adopt.stream()).toList())
			.forEach(found -> read.put(found.id(), found));
		Transaction tx = read.containsKey(txId) ? read.get(txId) : transactions.findExisting(txId);
		transactions.requireNotOpeningBalance(tx.id());
		Map<Long, Transaction> adopted = new LinkedHashMap<>();
		for (long id : adopt) {
			if (id != tx.id()) {
				adopted.put(id, read.containsKey(id) ? read.get(id) : transactions.findExisting(id));
			}
		}
		List<Transaction> demand = new ArrayList<>(adopted.values());
		demand.add(tx);
		Also cited = cited(command);
		Classifier classifier = reclassifier.classifierFor(demand, cited);
		Account suspense = accounts.findSystem(SystemAccount.SUSPENSE);
		String name = classifier.resolve(tx).name();
		switch (command.scope()) {
			case ONLY_THIS -> {
				Transaction next = tx;
				String rulePayee = "";
				if (command.accountId() != null) {
					Account target = accounts.findExisting(command.accountId());
					next = next.classify(target, ClassificationSource.MANUAL);
					rulePayee = receivablePix(tx, target, classifier);
				}
				if (command.extraordinary() != null && command.extraordinary() != next.extraordinary()) {
					if (next.isPending() && command.extraordinary()) {
						// a pendente vai ser classificada pelo cadastro, que decidiria o extraordinário
						throw new IllegalArgumentException("Escolha a categoria para marcar como fora da rotina");
					}
					// o extraordinário de quem segue o cadastro é do cadastro: mudar à mão é decidir só esta
					next = next.isPending() || !classifier.follows(next)
							? next.withExtraordinary(command.extraordinary())
							: next.classify(accountOf(next), ClassificationSource.MANUAL)
								.withExtraordinary(command.extraordinary());
				}
				if (command.title() != null) {
					next = titled(next, command.title(), classifier);
				}
				if (command.note() != null) {
					next = next.withNote(command.note());
				}
				recorder.describe("Correção: " + name + describeAccount(classifier, command.accountId()) + rulePayee);
				transactions.save(next);
				return Outcome.onlyThis(previousAccount(tx, command.accountId()), command.accountId(),
						Boolean.TRUE.equals(command.extraordinary()) && !tx.extraordinary());
			}
			case PAYEE -> {
				boolean outOfRoutine = Boolean.TRUE.equals(command.extraordinary());
				// na revisão, o nome é desta transação: o favorecido só lembra a categoria
				boolean nickname = !review && command.title() != null;
				Optional<Entry> fact = Classifier.theFact(tx);
				Payee ensured = editPayees.ensureFor(tx);
				Payee payee = nickname ? editPayees.save(nicknamed(tx, command, ensured, true)) : ensured;
				List<Rule> current = classifier.rules();
				Optional<Rule> deciding = fact.flatMap(single -> PayeeRules.deciding(current, payee.id(), single));
				Long account = command.accountId() != null ? command.accountId()
						: deciding.map(rule -> rule.then().counterAccountId()).orElse(null);
				if (outOfRoutine && account == null) {
					throw new IllegalArgumentException("Escolha a categoria para marcar como fora da rotina");
				}
				if (command.accountId() != null) {
					requireSingleFact(fact);
					editPayees.alwaysTo(payee, deciding, command.accountId());
				}
				Classifier withPayee = reclassifier.classifierFor(demand, cited);
				UnaryOperator<Transaction> follow = followed(nickname, suspense, withPayee);
				Transaction next = follow.apply(tx);
				if (review && command.title() != null) {
					next = titled(next, command.title(), withPayee);
				}
				if (outOfRoutine) {
					// o favorecido lembra a categoria; o fora da rotina é só desta, que vira escolha manual
					next = next.classify(accounts.findExisting(account), ClassificationSource.MANUAL)
						.withExtraordinary(true);
				}
				recorder.describe("Sempre para " + payee.label() + describeAccount(classifier, command.accountId())
						+ (outOfRoutine ? " · esta fora da rotina" : ""));
				transactions.save(next);
				for (Transaction classified : adopted.values()) {
					if (withPayee.follows(classified) && !classified.isPending()
							&& withPayee.payeeOf(classified).map(Payee::id).equals(Optional.of(payee.id()))) {
						transactions.save(follow.apply(classified));
					}
				}
				return Outcome.payee(Outcomes.payeeName(withPayee, tx), command.accountId(),
						nickname ? payee.nickname() : null);
			}
			case RULE -> {
				Optional<Rule> followed = classifier.followedRule(tx);
				Long ensuredId = needsPayee(command) ? editPayees.ensureFor(tx).id() : null;
				Rule rule = ruleFrom(tx, command, ensuredId, followed.map(Rule::then).orElse(null));
				classifier = reclassifier.classifierFor(demand, cited);
				Long payeeId = ensuredId != null ? ensuredId
						: classifier.payeeOf(tx).map(Payee::id).orElse(null);
				requireMatches(tx, rule, payeeId);
				EditRulesUseCase.check(rule, classifier);
				Rule saved = followed.isPresent()
						? rules.save(rule.withId(followed.get().id()).withPriority(followed.get().priority()))
						: editRules.saveOnTop(rule);
				if (command.aboveRuleId() != null) {
					if (command.aboveRuleId().equals(saved.id())) {
						throw new IllegalArgumentException("A regra não fica acima dela mesma");
					}
					Rule above = rules.findById(command.aboveRuleId())
						.orElseThrow(() -> new IllegalArgumentException("A regra " + command.aboveRuleId() + " não existe"));
					editRules.putAbove(saved, above);
				}
				Classifier withRule = reclassifier.classifierFor(demand, cited);
				recorder.describe((followed.isPresent() ? "Regra editada: " : "Regra: ") + Labels.rule(saved, withRule));
				UnaryOperator<Transaction> follow = followed(saved.then().title() != null, suspense, withRule);
				transactions.save(follow.apply(tx));
				for (Transaction classified : adopted.values()) {
					Optional<Entry> fact = Classifier.theFact(classified);
					boolean adoptable = classified.source() == ClassificationSource.MANUAL || withRule.follows(classified);
					if (!classified.isPending() && adoptable && fact.isPresent()
							&& saved.matches(fact.get(), withRule.payeeOf(classified).map(Payee::id).orElse(null))) {
						transactions.save(follow.apply(classified));
					}
				}
				return Outcomes.rule(saved, withRule, tx);
			}
		}
		throw new IllegalStateException("Escopo desconhecido: " + command.scope());
	}

	/**
	 * O Pix de quem deve, mandado à mão para a conta dele (ADR-0048, item 5): a entrada de um fato só, com contraparte
	 * identificável, cadastra o favorecido e a regra "favorecido, entrada → conta". Devolve o trecho da descrição do
	 * alteração (vazia se nada foi cadastrado).
	 */
	private String receivablePix(Transaction tx, Account target, Classifier classifier) {
		if (target.type() != AccountType.RECEIVABLE || target.isTopLevel()) {
			return "";
		}
		Optional<Entry> fact = Classifier.theFact(tx);
		if (fact.isEmpty() || Direction.of(fact.get()) != Direction.IN) {
			return "";
		}
		if (classifier.payees().resolveOrDraft(fact.get().counterparty()).isEmpty()) {
			return "";
		}
		Payee payee = editPayees.ensureFor(tx);
		editPayees.alwaysIn(payee, target.id());
		return " e a regra de " + payee.label();
	}

	/**
	 * A categoria desta transação antes de a correção dar {@code accountId}; nula se ela estava pendente, se é
	 * juntada (sem uma categoria só) ou se a categoria não muda.
	 */
	private static Long previousAccount(Transaction tx, Long accountId) {
		if (accountId == null || tx.isPending() || tx.counters().size() != 1) {
			return null;
		}
		long before = tx.counters().getFirst().account().id();
		return before == accountId ? null : before;
	}

	/** A transação passando a seguir o cadastro: devolvida ao app e, se o cadastro dá nome, sem o próprio. */
	private static UnaryOperator<Transaction> following(boolean dropsTitle, Account suspense) {
		return tx -> (dropsTitle ? tx.withTitle(null) : tx).release(suspense);
	}

	/**
	 * A transação devolvida ao app ({@link #following}) e já classificada pelo cadastro mudado: não espera
	 * a reaplicação do fim da alteração, que nem roda quando o cadastro ficou igual (só o "aplicar também").
	 */
	private static UnaryOperator<Transaction> followed(boolean dropsTitle, Account suspense, Classifier cadastro) {
		UnaryOperator<Transaction> release = following(dropsTitle, suspense);
		return tx -> cadastro.apply(release.apply(tx));
	}

	/** O nome digitado como título desta transação; igual ao nome que ela teria sem título, tira o título. */
	private static Transaction titled(Transaction tx, String title, Classifier classifier) {
		String withoutTitle = classifier.resolve(tx.withTitle(null)).name();
		String typed = title.strip();
		return tx.withTitle(typed.equals(withoutTitle) ? null : typed);
	}

	/** O favorecido com, se {@code nickname}, o apelido digitado (nome igual ao informado tira o apelido). */
	private Payee nicknamed(Transaction tx, Command command, Payee payee, boolean nickname) {
		if (!nickname) {
			return payee;
		}
		String typed = command.title().strip();
		ReportedCounterparty reported = counterparty(tx);
		return payee.withNickname(reported != null && isReportedName(typed, reported.name()) ? null : typed);
	}

	/** O nome digitado é o da fonte, como veio ou como o Cofre o mostra ("Mercado" para "MERCADO")? */
	private static boolean isReportedName(String typed, String reported) {
		String name = reported.strip();
		return typed.equals(name) || typed.equals(DisplayNames.of(name));
	}

	/**
	 * A regra pedida; {@code ensuredId} é o favorecido desta transação (nulo se ainda sem cadastro), usado com
	 * {@code payeeOfTransaction}. Na edição da regra seguida ({@code kept}), o que a correção não traz (nulo) fica
	 * como estava nela.
	 */
	private Rule ruleFrom(Transaction tx, Command command, Long ensuredId, Rule.Actions kept) {
		Entry fact = Classifier.theFact(tx)
			.orElseThrow(() -> new IllegalArgumentException("Uma transação juntada não recebe regra"));
		String reported = fact.counterparty() == null ? null : fact.counterparty().name();
		String title;
		if (command.title() == null) {
			title = kept == null ? null : kept.title();
		}
		else {
			String typed = command.title().strip();
			title = typed.isEmpty() || (reported != null && isReportedName(typed, reported)) ? null : typed;
		}
		Long account = command.accountId() != null ? command.accountId() : kept == null ? null : kept.counterAccountId();
		boolean extraordinary = command.extraordinary() != null ? command.extraordinary()
				: kept != null && kept.extraordinary();
		Rule.Actions then = new Rule.Actions(title, account, extraordinary);
		RuleDraft d = Objects.requireNonNull(command.rule(), "Informe as condições da regra");
		Rule.Conditions when = Rule.Conditions.builder()
			.payee(d.payeeOfTransaction() ? ensuredId : d.payeeId())
			.counterparty(TextMatch.of(d.counterpartyOp(), d.counterpartyText()))
			.description(TextMatch.of(d.descriptionOp(), d.descriptionText()))
			.channels(d.channels())
			.direction(d.direction())
			.amount(d.amountMin(), d.amountMax())
			.days(d.dayMin(), d.dayMax())
			.account(d.accountId())
			.document(d.document())
			.build();
		return Rule.of(when, then);
	}

	/** O que o pedido cita além das transações: a conta escolhida, a regra de cima e o que o rascunho da regra cita. */
	private static Also cited(Command command) {
		Also cited = Also.accounts(command.accountId()).and(Also.ruleIds(command.aboveRuleId()));
		RuleDraft draft = command.rule();
		if (draft != null) {
			cited = cited.and(Also.accounts(draft.accountId()))
				.and(Also.payees(draft.payeeId() == null ? List.of() : List.of(draft.payeeId())));
		}
		return cited;
	}

	private static void requireSingleFact(Optional<Entry> fact) {
		if (fact.isEmpty()) {
			throw new IllegalArgumentException("Uma transação juntada não recebe regra");
		}
	}

	private static boolean needsPayee(Command command) {
		return command.rule() != null && command.rule().payeeOfTransaction();
	}

	private static void requireMatches(Transaction tx, Rule rule, Long payeeId) {
		Entry fact = Classifier.theFact(tx)
			.orElseThrow(() -> new IllegalArgumentException("Uma transação juntada não recebe regra"));
		if (!rule.matches(fact, payeeId)) {
			throw new IllegalArgumentException("A condição da regra não inclui esta transação");
		}
	}

	private static ReportedCounterparty counterparty(Transaction tx) {
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		if (reported == null || CounterpartyNames.key(reported.name()) == null) {
			throw new IllegalArgumentException("Esta transação não tem contraparte para receber uma regra");
		}
		return reported;
	}

	private Account accountOf(Transaction tx) {
		return accounts.findExisting(tx.counters().getFirst().account().id());
	}

	private static String describeAccount(Classifier classifier, Long accountId) {
		return accountId == null ? "" : " → " + Labels.account(classifier, accountId);
	}
}
