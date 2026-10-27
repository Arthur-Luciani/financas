package dev.financas.classification.application.payee;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Casos de uso da tela Favorecidos (ADR-0008): cadastrar, editar o padrão (apelido e a conta, que é a regra
 * do favorecido, ADR-0036), juntar e separar identificadores. O cadastro é reaplicado ao fim do lote
 * ({@code ClassifyOnBatchClose}).
 */
@Component
public class EditPayeesUseCase {

	private final PayeeRepository payees;

	private final RuleRepository rules;

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final ChangeRecorder recorder;

	public EditPayeesUseCase(PayeeRepository payees, RuleRepository rules, AccountRepository accounts,
			TransactionRepository transactions, ChangeRecorder recorder) {
		this.payees = payees;
		this.rules = rules;
		this.accounts = accounts;
		this.transactions = transactions;
		this.recorder = recorder;
	}

	/**
	 * O favorecido da contraparte da transação, cadastrado agora se preciso, com os identificadores
	 * dela que estão livres (idempotente).
	 */
	@Transactional
	public Recorded<Payee> createFor(long transactionId) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee payee = ensureFor(transactions.findExisting(transactionId));
			recorder.describe("Favorecido: " + payee.label());
			return payee;
		});
	}

	/** Cadastra um nome (idempotente: devolve o favorecido que já o tem). */
	@Transactional
	public Recorded<Payee> createForName(String name) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			PayeeIdentifier identifier = PayeeIdentifier.name(name);
			Payee payee = payees.payees()
				.owner(identifier)
				.orElseGet(() -> payees.save(Payee.createFor(identifier).withNickname(standardized(name))));
			recorder.describe("Favorecido: " + payee.label());
			return payee;
		});
	}

	/**
	 * O padrão do favorecido: o apelido e a conta mostrada dele.
	 *
	 * @param defaultAccountId a conta para onde vão as transações dele (a regra do favorecido sem direção); nula
	 *                         tira a regra
	 */
	public record Changes(String nickname, Long defaultAccountId) {
	}

	@Transactional
	public Recorded<Payee> update(long id, Changes changes) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee next = payees.findExisting(id).withNickname(changes.nickname());
			recorder.describe("Favorecido: " + next.label());
			Payee saved = payees.save(next);
			route(saved, changes.defaultAccountId());
			return saved;
		});
	}

	/**
	 * Grava o favorecido e confere as regras dele contra as transações que ele tem com o cadastro já gravado
	 * (juntar e acrescentar nome trazem transações novas). Precisa estar numa transação, que a recusa desfaz.
	 *
	 * @throws IllegalArgumentException se uma regra dele leva para a conta das transações dele
	 */
	public Payee save(Payee payee) {
		Payee saved = payees.save(payee);
		requireRulesServe(saved);
		return saved;
	}

	/** "Contas próprias não acompanhadas": a conta de quem manda o dinheiro para uma conta sua fora do Cofre. */
	public long ownUntrackedId() {
		return accounts.findSystem(SystemAccount.OWN_UNTRACKED).id();
	}

	/** Quando o que o favorecido decide mudou pela última vez: ele mesmo ou a regra dele; nulo se nunca. */
	public Instant updatedAt(Payee payee) {
		return later(payee, PayeeRules.lastChange(rules.findAll(), payee.id()).orElse(null));
	}

	/** O mais recente entre a mudança do favorecido e a de {@code ruleChange}. */
	public static Instant later(Payee payee, Instant ruleChange) {
		Instant own = payee.stamp() == null ? null : payee.stamp().updatedAt();
		return own == null || (ruleChange != null && ruleChange.isAfter(own)) ? ruleChange : own;
	}

	/** A conta mostrada do favorecido (a das regras dele); nula se não tem. */
	public Long shownAccount(Payee payee) {
		return PayeeRules.shownAccount(rules.findAll(), payee.id()).orElse(null);
	}

	/**
	 * Faz da conta a conta mostrada do favorecido ({@link PayeeRules#shownAccount}): cria, edita ou apaga a
	 * regra dele sem direção. Sem regra sem direção, as regras de direção do favorecido se trocam pela nova. Nada muda se a conta já é a mostrada. Num lote.
	 *
	 * @param accountId nula tira a regra
	 */
	public void route(Payee payee, Long accountId) {
		List<Rule> all = rules.findAll();
		Optional<Long> shown = PayeeRules.shownAccount(all, payee.id());
		if (Optional.ofNullable(accountId).equals(shown)) {
			return;
		}
		List<Rule> mine = PayeeRules.of(all, payee.id());
		Optional<Rule> any = mine.stream().filter(rule -> rule.when().direction() == null).findFirst();
		if (accountId == null) {
			shownRules(mine, any).forEach(rule -> rules.delete(rule.id()));
			return;
		}
		requireServes(payee, accounts.findExisting(accountId));
		if (any.isPresent()) {
			rules.save(any.get().withActions(new Rule.Actions(null, accountId, false)));
			return;
		}
		// a nova, sem direção, vale pelas duas: as regras de direção, que a venceriam, saem (mesmo as de contas
		// diferentes, que nenhuma conta mostrada resume)
		mine.forEach(rule -> rules.delete(rule.id()));
		rules.save(PayeeRules.rule(payee.id(), null, accountId).withPriority(nextPriority(all)));
	}

	/** As regras de onde vem a conta mostrada: a sem direção ou, sem ela, as duas de direção. */
	private static List<Rule> shownRules(List<Rule> mine, Optional<Rule> any) {
		if (any.isPresent()) {
			return List.of(any.get());
		}
		Optional<Rule> out = mine.stream().filter(rule -> rule.when().direction() == Direction.OUT).findFirst();
		Optional<Rule> in = mine.stream().filter(rule -> rule.when().direction() == Direction.IN).findFirst();
		boolean same = out.isPresent() && in.isPresent()
				&& out.get().then().counterAccountId().equals(in.get().then().counterAccountId());
		return same ? List.of(out.get(), in.get()) : List.of();
	}

	/**
	 * "Sempre para": a regra do favorecido que decide a transação passa a dar a conta; sem ela, cria uma sem
	 * direção, abaixo das existentes. Nada muda se a regra já dá a conta. Num lote.
	 *
	 * @param deciding a regra do favorecido que decide a transação; vazio sem ela
	 * @return a regra, com id
	 * @throws IllegalArgumentException se a conta não classifica, ou é a conta das transações dele
	 */
	public Rule alwaysTo(Payee payee, Optional<Rule> deciding, long accountId) {
		requireServes(payee, accounts.findExisting(accountId));
		if (deciding.isEmpty()) {
			return rules.save(PayeeRules.rule(payee.id(), null, accountId).withPriority(nextPriority(rules.findAll())));
		}
		Rule rule = deciding.get();
		return rule.then().counterAccountId() == accountId ? rule
				: rules.save(rule.withActions(new Rule.Actions(null, accountId, false)));
	}

	/** Abaixo de todas as regras (a nova entra no fim do desempate manual). */
	private static int nextPriority(Collection<Rule> all) {
		return all.stream().mapToInt(Rule::priority).max().orElse(0) + 1;
	}

	/**
	 * A conta serve de destino do favorecido: classifica (não é patrimônio), não está arquivada e, se é uma conta
	 * sua, não é a das transações dele (seria uma transferência para ela mesma).
	 */
	public void requireServes(Payee payee, Account account) {
		if (account.klass() == AccountClass.EQUITY) {
			throw new IllegalArgumentException("\"" + account.name() + "\" não é uma classificação");
		}
		if (account.archived()) {
			throw new IllegalStateException("\"" + account.name() + "\" está arquivada");
		}
		if (!account.isCategory() && factAccountIds(transactionsOf(payee)).contains(account.id())) {
			throw new IllegalArgumentException("\"" + account.name() + "\" é a conta das transações de " + payee.label()
					+ ": como categoria padrão, seria uma transferência para ela mesma");
		}
	}

	private void requireRulesServe(Payee payee) {
		List<Rule> mine = PayeeRules.of(rules.findAll(), payee.id());
		if (mine.isEmpty()) {
			return;
		}
		List<Long> facts = factAccountIds(transactionsOf(payee));
		for (Rule rule : mine) {
			Account account = accounts.findExisting(rule.then().counterAccountId());
			if (!account.isCategory() && facts.contains(account.id())) {
				throw new IllegalArgumentException("\"" + account.name() + "\" é a conta das transações de " + payee.label()
						+ ": como categoria padrão, seria uma transferência para ela mesma");
			}
		}
	}

	/**
	 * As contas onde estão os fatos das transações do favorecido (as de um fato só, que são as que a
	 * conta padrão classifica): nenhuma delas serve de conta padrão.
	 */
	static List<Long> factAccountIds(Collection<Transaction> ofThePayee) {
		return ofThePayee.stream()
			.flatMap(tx -> Classifier.theFact(tx).stream())
			.map(fact -> fact.account().id())
			.distinct()
			.sorted()
			.toList();
	}

	/** As transações do favorecido, cadastrado ou ainda um rascunho (pelos identificadores). */
	private List<Transaction> transactionsOf(Payee payee) {
		Payees all = payees.payees();
		return transactions.findAll()
			.stream()
			.filter(tx -> all.resolveOrDraft(tx.facts().getFirst().counterparty())
				.filter(p -> p.identifiers().equals(payee.identifiers()))
				.isPresent())
			.toList();
	}

	/** Junta o outro favorecido neste: os identificadores e as regras dele passam para este (a regra do favorecido
	 * que o que fica já cobre não passa). */
	@Transactional
	public Recorded<Payee> merge(long id, long otherId) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			if (id == otherId) {
				throw new IllegalArgumentException("Um favorecido não se junta com ele mesmo");
			}
			Payee payee = payees.findExisting(id);
			Payee other = payees.findExisting(otherId);
			recorder.describe("Juntar " + other.label() + " em " + payee.label());
			List<Rule> kept = PayeeRules.of(rules.findAll(), id);
			for (Rule rule : rules.findAll()) {
				if (!Objects.equals(rule.when().payeeId(), otherId)) {
					continue;
				}
				// a regra do favorecido do absorvido sai se o que fica já tem uma que cobre a mesma direção
				if (PayeeRules.isOf(rule, otherId) && covers(kept, rule.when().direction())) {
					rules.delete(rule.id());
				}
				else {
					rules.save(rule.withConditions(rule.when().withPayee(id)));
				}
			}
			payees.delete(otherId);
			return save(payee.merge(other));
		});
	}

	/** Uma das regras do favorecido que fica cobre a direção (a sem direção cobre as duas)? */
	private static boolean covers(List<Rule> kept, Direction direction) {
		return kept.stream().anyMatch(rule -> rule.when().direction() == null || rule.when().direction() == direction);
	}

	/** Acrescenta um nome sem favorecido a este. */
	@Transactional
	public Recorded<Payee> addName(long id, String name) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee payee = payees.findExisting(id);
			PayeeIdentifier identifier = PayeeIdentifier.name(name);
			payees.payees().requireAvailable(identifier, id);
			recorder.describe("Juntar " + identifier.value() + " em " + payee.label());
			return save(payee.withIdentifier(identifier));
		});
	}

	/** Separa um identificador, que volta a não ter favorecido. */
	@Transactional
	public Recorded<Payee> separate(long id, PayeeIdentifier identifier) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee payee = payees.findExisting(id);
			recorder.describe("Separar " + identifier.value() + " de " + payee.label());
			return payees.save(payee.withoutIdentifier(identifier));
		});
	}

	/**
	 * O favorecido da transação, cadastrado com os identificadores livres da contraparte se ainda não
	 * existe. Precisa estar num lote.
	 *
	 * @throws IllegalArgumentException se a transação não tem contraparte
	 */
	public Payee ensureFor(Transaction tx) {
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		Payee payee = payees.payees()
			.resolveOrDraft(reported)
			.orElseThrow(() -> new IllegalArgumentException("Esta transação não tem contraparte para virar favorecido"));
		return payee.id() != null ? payee : payees.save(payee.withNickname(standardized(reported.name())));
	}

	/**
	 * O nome da fonte escrito como o Cofre mostra, se ele vem todo em maiúsculas; nulo se já está bom ou
	 * se o apelido não caberia (passa de {@value Payee#MAX_NICKNAME_LENGTH} caracteres).
	 */
	static String standardized(String reportedName) {
		String name = reportedName == null ? null : reportedName.strip();
		if (!DisplayNames.changes(name)) {
			return null;
		}
		String nickname = DisplayNames.of(name);
		return nickname.length() > Payee.MAX_NICKNAME_LENGTH ? null : nickname;
	}
}
