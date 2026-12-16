package dev.financas.classification.domain.classifier;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.domain.payee.PayeeNames;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.RuleOrder;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Resolve o que o cadastro dá a uma transação (ADR-0012, item 2, com o ADR-0014): as regras em
 * ordem efetiva (especificidade, depois prioridade, ADR-0036), inclusive as do favorecido (a conta dele é
 * uma regra, {@code PayeeRules}), e o automático. Cada campo é resolvido
 * separadamente, pelo primeiro que o define.
 *
 * <p>
 * <b>Conta de contrapartida</b> ({@link #decide}): {@code MANUAL} fica; 1ª regra que casa e dá uma
 * conta que serve ({@code RULE}); entrada numa conta sua que nenhuma regra decidiu nem é devolução →
 * Rendimentos (meio rendimento) ou Receitas ({@code AUTO}); senão, pendente. O estorno pareado (juntar) é do {@link RefundPairs}.
 * <p>
 * <b>Nome</b> ({@link #resolve}): o manual, a 1ª regra que dá nome, o apelido, o informado.
 * <b>Extraordinário</b>: a 1ª regra que casa e marca.
 * <p>
 * O cadastro só olha transações com um lançamento de fato (as juntadas são decisão de juntar), e só
 * mexe nas que o seguem ({@link #follows}). Um retrato imutável, montado uma vez por operação.
 *
 * <p>
 * Heurística: a entrada automática em Receitas ou Rendimentos (docs/heuristicas.md).
 */
public final class Classifier {

	private final Payees payees;

	private final List<Rule> rules;

	private final Map<Long, Account> accounts;

	private final Map<String, String> companies;

	private Classifier(Payees payees, Collection<Rule> rules, Map<Long, Account> accounts,
			Map<String, String> companies) {
		this.payees = payees;
		this.rules = RuleOrder.sorted(rules);
		this.accounts = accounts;
		this.companies = companies;
	}

	/**
	 * Monta o classificador com o cadastro dado.
	 *
	 * @param accounts o plano de contas inteiro (inclusive as de sistema)
	 */
	public static Classifier of(Payees payees, Collection<Rule> rules, Collection<Account> accounts) {
		return of(payees, rules, accounts, Map.of());
	}

	/**
	 * Monta o classificador com o cadastro dado e os nomes de empresa (CNPJ completo → nome) que o nome do favorecido
	 * usa ({@link PayeeNames}).
	 */
	public static Classifier of(Payees payees, Collection<Rule> rules, Collection<Account> accounts,
			Map<String, String> companies) {
		return new Classifier(payees, rules,
				accounts.stream().collect(Collectors.toMap(Account::id, Function.identity())), Map.copyOf(companies));
	}

	/** O mesmo cadastro com outras regras (a prévia simula assim). */
	public Classifier withRules(Collection<Rule> newRules) {
		return new Classifier(payees, newRules, accounts, companies);
	}

	/** O mesmo cadastro com outros favorecidos. */
	public Classifier withPayees(Payees newPayees) {
		return new Classifier(newPayees, rules, accounts, companies);
	}

	public Payees payees() {
		return payees;
	}

	/** Todas as regras, em ordem efetiva ({@link RuleOrder#sorted}), inclusive as desligadas. */
	public List<Rule> rules() {
		return rules;
	}

	public Optional<Rule> rule(Long id) {
		return id == null ? Optional.empty() : rules.stream().filter(rule -> id.equals(rule.id())).findFirst();
	}

	public Optional<Account> account(Long id) {
		return Optional.ofNullable(id == null ? null : accounts.get(id));
	}

	public Account system(SystemAccount code) {
		return accounts.values()
			.stream()
			.filter(account -> account.isSystem(code))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("A conta \"" + code.label() + "\" não existe"));
	}

	/** O lançamento de fato que o cadastro olha: o único da transação. */
	public static Optional<Entry> theFact(Transaction tx) {
		List<Entry> facts = tx.facts();
		return facts.size() == 1 ? Optional.of(facts.getFirst()) : Optional.empty();
	}

	/**
	 * O favorecido tem uma regra para uma conta sua (ativo ou passivo)? Isso é transferência, e não categoria
	 * (ADR-0014; ADR-0036): quem olha só categorias pula o favorecido.
	 */
	public boolean hasRuleToOwnAccount(long payeeId) {
		return PayeeRules.of(rules, payeeId)
			.stream()
			.anyMatch(rule -> account(rule.then().counterAccountId()).map(account -> !account.isCategory()).orElse(false));
	}

	/** O favorecido da contraparte do (primeiro) lançamento de fato. */
	public Optional<Payee> payeeOf(Transaction tx) {
		return payeeOf(tx.facts().getFirst().counterparty());
	}

	/** O favorecido da contraparte informada; vazio sem cadastro (ou sem contraparte). */
	public Optional<Payee> payeeOf(ReportedCounterparty reported) {
		return payees.resolve(reported);
	}

	/** O nome mostrado do favorecido da transação (ADR-0046); vazio sem apelido, sem CNPJ com nome e sem nome informado. */
	public Optional<PayeeNames.Shown> payeeNameOf(Transaction tx) {
		return payeeNameOf(tx.facts().getFirst().counterparty());
	}

	/** O nome mostrado do favorecido da contraparte informada (ADR-0046), como em {@link #payeeNameOf(Transaction)}. */
	public Optional<PayeeNames.Shown> payeeNameOf(ReportedCounterparty reported) {
		return PayeeNames.of(payeeOf(reported).orElse(null), reported, companies);
	}

	/** O nome mostrado do favorecido sem transação (ADR-0046): apelido, nome do CNPJ ou o nome do cadastro escrito direito. */
	public String shownName(Payee payee) {
		return PayeeNames.of(payee, null, companies)
			.map(PayeeNames.Shown::name)
			.orElseGet(() -> DisplayNames.of(payee.label()));
	}

	/** As regras que casam com a transação, em ordem; nenhuma se ela tem mais de um fato. */
	public List<Rule> matching(Transaction tx) {
		return theFact(tx).map(fact -> {
			Long payeeId = payeeOf(tx).map(Payee::id).orElse(null);
			return rules.stream().filter(rule -> rule.matches(fact, payeeId)).toList();
		}).orElse(List.of());
	}

	/**
	 * A transação segue o cadastro (e o app pode mexer na classificação dela)? Tem um fato só e está
	 * pendente ou foi classificada pelo app; nunca a manual nem o saldo de abertura (que é da âncora).
	 */
	public boolean follows(Transaction tx) {
		if (theFact(tx).isEmpty() || tx.source() == ClassificationSource.MANUAL) {
			return false;
		}
		if (tx.isPending()) {
			return true;
		}
		return tx.source() != null
				&& tx.counters().stream().noneMatch(counter -> counter.account().isSystem(SystemAccount.OPENING_BALANCE));
	}

	/** O que o cadastro dá à transação; vazio = fica (ou volta a ficar) pendente. */
	public Optional<Decision> decide(Transaction tx) {
		Optional<Entry> single = theFact(tx);
		if (single.isEmpty()) {
			return Optional.empty();
		}
		Entry fact = single.get();
		List<Rule> matching = matching(tx);
		boolean extraordinary = matching.stream().anyMatch(rule -> rule.then().extraordinary());
		Optional<Decision> byRule = byRule(tx, fact, matching, extraordinary);
		if (byRule.isPresent()) {
			return byRule;
		}
		Direction direction = Direction.of(fact);
		if (direction == Direction.IN && fact.account().klass() == AccountClass.ASSET
				&& fact.channel() != Channel.REVERSAL) {
			Account income = system(fact.channel() == Channel.YIELD ? SystemAccount.YIELD : SystemAccount.INCOME);
			return Optional.of(new Decision(income, ClassificationSource.AUTO, extraordinary, null));
		}
		return Optional.empty();
	}

	/** A 1ª regra que casa e dá uma conta utilizável. */
	private Optional<Decision> byRule(Transaction tx, Entry fact, List<Rule> matching, boolean extraordinary) {
		for (Rule rule : matching) {
			Optional<Account> account = usable(rule.then().counterAccountId(), tx, fact);
			if (account.isPresent()) {
				return Optional.of(new Decision(account.get(), ClassificationSource.RULE, extraordinary, rule.id()));
			}
		}
		return Optional.empty();
	}

	/**
	 * A transação como o cadastro a deixa, se ela o segue ({@link #follows}): com a decisão, ou de
	 * volta a pendente se a classificação do app perdeu o motivo. A mesma instância se nada muda.
	 */
	public Transaction apply(Transaction tx) {
		if (!follows(tx)) {
			return tx;
		}
		Optional<Decision> decision = decide(tx);
		if (decision.isEmpty()) {
			return tx.isPending() ? tx : tx.unclassify(system(SystemAccount.SUSPENSE));
		}
		Decision d = decision.get();
		if (!tx.isPending() && tx.counters().size() == 1
				&& tx.counters().getFirst().account().id() == d.account().id() && tx.source() == d.source()
				&& tx.extraordinary() == d.extraordinary()) {
			return tx;
		}
		return tx.classify(d.account(), d.source()).withExtraordinary(d.extraordinary());
	}

	/**
	 * O que uma mudança no cadastro faz com a transação (ADR-0033, item 3): a pendente segue o cadastro
	 * ({@link #apply}); a já classificada fica como está, mesmo a que veio dele. A mesma instância se nada
	 * muda.
	 */
	public Transaction reapply(Transaction tx) {
		return tx.isPending() ? apply(tx) : tx;
	}

	/** Tudo o que o cadastro resolve para a transação, para gravar junto dela. */
	public Resolution resolve(Transaction tx) {
		List<Rule> matching = matching(tx);
		Optional<Rule> naming = matching.stream().filter(rule -> rule.then().title() != null).findFirst();
		Optional<Payee> payee = payeeOf(tx);
		Entry fact = tx.facts().getFirst();
		ReportedCounterparty reported = fact.counterparty();
		Optional<PayeeNames.Shown> shown = PayeeNames.of(payee.orElse(null), reported, companies);
		String payeeName = shown.map(PayeeNames.Shown::name).orElse(null);

		String name;
		NameSource source;
		if (tx.title() != null) {
			name = tx.title();
			source = NameSource.MANUAL;
		}
		else if (naming.isPresent()) {
			name = naming.get().then().title();
			source = NameSource.RULE;
		}
		else if (shown.isPresent() && shown.get().source() != PayeeNameSource.REPORTED) {
			name = shown.get().name();
			source = NameSource.NICKNAME;
		}
		else {
			name = PayeeNames.orDescription(payee.orElse(null), reported, fact.description(), companies).name();
			source = NameSource.REPORTED;
		}
		return new Resolution(payee.map(Payee::id).orElse(null), payeeName,
				shown.map(PayeeNames.Shown::source).orElse(null), name, source,
				naming.map(Rule::id).orElse(null), accountRule(tx, matching).map(Rule::id).orElse(null),
				matching.stream().filter(rule -> rule.then().extraordinary()).findFirst().map(Rule::id).orElse(null),
				keyOf(reported));
	}

	/** A chave do nome informado; nula sem contraparte ou sem nome. */
	private static String keyOf(ReportedCounterparty reported) {
		return reported == null ? null : CounterpartyNames.key(reported.name());
	}

	/**
	 * A regra da conta: a 1ª que casa e dá uma conta. A já classificada pelo app segue só a que dá a conta
	 * em que ela está: a regra mudada depois não a puxa (ADR-0033, item 3), e ela deixa de segui-la.
	 */
	private static Optional<Rule> accountRule(Transaction tx, List<Rule> matching) {
		boolean classifiedByTheApp = !tx.isPending() && tx.source() != null
				&& tx.source() != ClassificationSource.MANUAL;
		if (classifiedByTheApp && tx.counters().size() == 1) {
			long account = tx.counters().getFirst().account().id();
			return matching.stream()
				.filter(rule -> rule.then().counterAccountId() != null && rule.then().counterAccountId() == account)
				.findFirst();
		}
		return matching.stream().filter(rule -> rule.then().counterAccountId() != null).findFirst();
	}

	/**
	 * A regra que a transação "segue" na tela (a correção edita essa): a da conta (na já classificada pelo
	 * app, a que dá a conta em que ela está); senão a do nome; senão a que marca extraordinário.
	 */
	public Optional<Rule> followedRule(Transaction tx) {
		List<Rule> matching = matching(tx);
		return accountRule(tx, matching)
			.or(() -> matching.stream().filter(rule -> rule.then().title() != null).findFirst())
			.or(() -> matching.stream().filter(rule -> rule.then().extraordinary()).findFirst());
	}

	/**
	 * Identidade para agrupar o que se repete (recorrentes): a regra que dá nome ({@code rule:7}), o
	 * favorecido ({@code payee:3}) ou o nome informado ({@code key:ZAMP S A}). Assim o churrasco não
	 * entra no futebol. Nula sem nada disso.
	 */
	public String groupKeyOf(Transaction tx) {
		Optional<Rule> naming = matching(tx).stream().filter(rule -> rule.then().title() != null).findFirst();
		if (naming.isPresent()) {
			return "rule:" + naming.get().id();
		}
		return identityOf(tx);
	}

	/**
	 * Quem está do outro lado: o favorecido ({@code payee:3}), senão o nome informado normalizado
	 * ({@code key:ZAMP S A}); nulo sem nenhum dos dois.
	 */
	public String identityOf(Transaction tx) {
		return identityOf(tx.facts().getFirst().counterparty());
	}

	/** Quem está do outro lado da contraparte informada, como em {@link #identityOf(Transaction)}. */
	public String identityOf(ReportedCounterparty reported) {
		Optional<Payee> payee = payeeOf(reported);
		if (payee.isPresent()) {
			return "payee:" + payee.get().id();
		}
		String key = keyOf(reported);
		return key == null ? null : "key:" + key;
	}

	/** A conta serve de contrapartida para a transação de um fato só (veja {@link #usable}). */
	public boolean canCounter(Long accountId, Transaction tx) {
		return theFact(tx).flatMap(fact -> usable(accountId, tx, fact)).isPresent();
	}

	/**
	 * A conta serve de contrapartida para a transação: existe, não está encerrada antes da data, não é
	 * "A classificar" nem a conta do próprio fato, e não está arquivada — salvo se a transação já está
	 * nela (arquivar tira a conta das opções, mas o que já foi classificado continua no histórico).
	 */
	private Optional<Account> usable(Long accountId, Transaction tx, Entry fact) {
		return account(accountId).filter(account -> (!account.archived() || isIn(tx, account))
				&& account.acceptsEntryOn(tx.date()) && !account.isSystem(SystemAccount.SUSPENSE)
				&& account.id() != fact.account().id());
	}

	private static boolean isIn(Transaction tx, Account account) {
		return !tx.isPending() && tx.counters().size() == 1 && tx.counters().getFirst().account().id() == account.id();
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof Classifier that && payees.equals(that.payees) && rules.equals(that.rules)
				&& accounts.equals(that.accounts);
	}

	@Override
	public int hashCode() {
		return Objects.hash(payees, rules, accounts);
	}
}
