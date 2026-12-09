package dev.financas.classification.application.payee;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.tally.CounterpartyTally;
import dev.financas.classification.application.tally.TallyRepository;
import dev.financas.classification.application.rule.RuleRepository;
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
 * Casos de uso da tela Favorecidos (ADR-0008): cadastrar, editar o apelido (a conta do favorecido é a regra
 * do favorecido, ADR-0036), juntar e separar identificadores. O cadastro é reaplicado ao fim da alteração
 * ({@code ClassifyOnChangeSetClose}).
 */
@Component
public class EditPayeesUseCase {

	private final PayeeRepository payees;

	private final RuleRepository rules;

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final ChangeRecorder recorder;

	private final TallyRepository tallies;

	private final CompanyNames companyNames;

	public EditPayeesUseCase(PayeeRepository payees, RuleRepository rules, AccountRepository accounts,
			TransactionRepository transactions, ChangeRecorder recorder, TallyRepository tallies,
			CompanyNames companyNames) {
		this.companyNames = companyNames;
		this.payees = payees;
		this.rules = rules;
		this.accounts = accounts;
		this.transactions = transactions;
		this.recorder = recorder;
		this.tallies = tallies;
	}

	/**
	 * O favorecido editado e o que a tela mostra dele: quando o que ele decide mudou e os nomes dos CNPJs dele.
	 *
	 * @param updatedAt nulo se nunca mudou
	 */
	public record Shown(Recorded<Payee> recorded, @Nullable Instant updatedAt, Map<String, String> companies) {
	}

	/**
	 * Faz a edição ({@code edit}, um dos casos de uso desta classe chamado pelo proxy, que entra nesta transação) e lê
	 * o que a tela mostra do favorecido na mesma transação do banco: as regras e as empresas que o fechamento da
	 * alteração já leu não se releem (ADR-0053).
	 */
	@Transactional
	public Shown shown(Supplier<Recorded<Payee>> edit) {
		Recorded<Payee> recorded = edit.get();
		return new Shown(recorded, updatedAt(recorded.value()), companyNames.of(recorded.value()));
	}

	/**
	 * O favorecido da contraparte da transação, cadastrado agora se preciso, com os identificadores
	 * dela que estão livres (idempotente).
	 */
	@Transactional
	public Recorded<Payee> createFor(long transactionId) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee payee = ensureFor(transactions.findExisting(transactionId));
			recorder.describe("Favorecido: " + DisplayNames.of(payee.label()));
			return payee;
		});
	}

	/** Cadastra um nome, sem apelido (idempotente: devolve o favorecido que já o tem). */
	@Transactional
	public Recorded<Payee> createForName(String name) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			PayeeIdentifier identifier = PayeeIdentifier.name(name);
			Payee payee = payees.owning(List.of(identifier))
				.owner(identifier)
				.orElseGet(() -> payees.save(Payee.createFor(identifier)));
			recorder.describe("Favorecido: " + payee.label());
			return payee;
		});
	}

	/** O apelido do favorecido (a conta dele é a das regras, ADR-0036). */
	@Transactional
	public Recorded<Payee> update(long id, String nickname) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee next = payees.findExisting(id).withNickname(nickname);
			recorder.describe("Favorecido: " + next.label());
			return payees.save(next);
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
		return later(payee, PayeeRules.lastChange(rules.findByPayee(payee.id()), payee.id()).orElse(null));
	}

	/** O mais recente entre a mudança do favorecido e a de {@code ruleChange}. */
	public static Instant later(Payee payee, Instant ruleChange) {
		Instant own = payee.stamp() == null ? null : payee.stamp().updatedAt();
		return own == null || (ruleChange != null && ruleChange.isAfter(own)) ? ruleChange : own;
	}

	/**
	 * "Sempre para": a regra do favorecido que decide a transação passa a dar a conta; sem ela, cria uma sem
	 * direção, abaixo das existentes. Nada muda se a regra já dá a conta. Numa alteração.
	 *
	 * @param deciding a regra do favorecido que decide a transação; vazio sem ela
	 * @return a regra, com id
	 * @throws IllegalArgumentException se a conta não classifica, ou é a conta das transações dele
	 */
	public Rule alwaysTo(Payee payee, Optional<Rule> deciding, long accountId) {
		requireServes(payee, accounts.findExisting(accountId));
		if (deciding.isEmpty()) {
			return rules.save(PayeeRules.rule(payee.id(), null, accountId).withPriority(nextPriority()));
		}
		Rule rule = deciding.get();
		return rule.then().counterAccountId() == accountId ? rule
				: rules.save(rule.withActions(new Rule.Actions(null, accountId, false)));
	}

	/**
	 * A regra "favorecido, entrada → conta", no fim da ordem; nada muda se o favorecido já tem uma para a conta
	 * (a do racha, ADR-0048, item 5).
	 */
	public void alwaysIn(Payee payee, long accountId) {
		requireServes(payee, accounts.findExisting(accountId));
		boolean has = PayeeRules.of(rules.findByPayee(payee.id()), payee.id())
			.stream()
			.anyMatch(rule -> rule.when().direction() == Direction.IN
					&& Objects.equals(rule.then().counterAccountId(), accountId));
		if (!has) {
			rules.save(PayeeRules.rule(payee.id(), Direction.IN, accountId).withPriority(nextPriority()));
		}
	}

	/** Abaixo de todas as regras (a nova entra no fim do desempate manual). */
	private int nextPriority() {
		return rules.maxPriority().orElse(0) + 1;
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
		if (!account.isCategory() && factAccountIdsOf(payee).contains(account.id())) {
			throw new IllegalArgumentException("\"" + account.name() + "\" é a conta das transações de " + payee.label()
					+ ": uma regra do favorecido para ela seria uma transferência para ela mesma");
		}
	}

	private void requireRulesServe(Payee payee) {
		List<Rule> mine = PayeeRules.of(rules.findByPayee(payee.id()), payee.id());
		if (mine.isEmpty()) {
			return;
		}
		List<Long> facts = factAccountIdsOf(payee);
		// as contas das regras numa leitura só (#565, etapa 7), na ordem das regras
		Map<Long, Account> byId = accounts.findByIds(mine.stream().map(rule -> rule.then().counterAccountId()).toList())
			.stream()
			.collect(Collectors.toMap(Account::id, Function.identity()));
		for (Rule rule : mine) {
			Account account = byId.get(rule.then().counterAccountId());
			if (account == null) {
				throw new NoSuchElementException("A conta " + rule.then().counterAccountId() + " não existe");
			}
			if (!account.isCategory() && facts.contains(account.id())) {
				throw new IllegalArgumentException("\"" + account.name() + "\" é a conta das transações de " + payee.label()
						+ ": uma regra do favorecido para ela seria uma transferência para ela mesma");
			}
		}
	}

	/**
	 * As contas onde estão os fatos das transações do favorecido (as de um fato só, que são as que a
	 * conta de um favorecido classifica): nenhuma delas serve de destino dele. Cadastrado ou ainda um rascunho (pelos
	 * identificadores), pelos grupos da contraparte agregados no banco (#558, etapa 3): o favorecido de cada grupo sai
	 * da contraparte dele, a mesma em todas as transações do grupo.
	 */
	private List<Long> factAccountIdsOf(Payee payee) {
		List<CounterpartyTally> groups = tallies.byCounterparty();
		Payees all = payees.owning(groups.stream().flatMap(tally -> PayeeIdentifier.of(tally.counterparty()).stream()).toList());
		return CounterpartyTally.factAccountIds(groups
			.stream()
			.filter(tally -> all.resolveOrDraft(tally.counterparty())
				.filter(p -> p.identifiers().equals(payee.identifiers()))
				.isPresent())
			.toList());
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
			List<Rule> kept = PayeeRules.of(rules.findByPayee(id), id);
			for (Rule rule : rules.findByPayee(otherId)) {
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
			payees.owning(List.of(identifier)).requireAvailable(identifier, id);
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
	 * existe, sem apelido: o nome do banco já aparece escrito direito e o do CNPJ vale sobre ele (ADR-0046); gravar o
	 * nome do banco é com o "Padronizar nomes". Precisa estar numa alteração.
	 *
	 * @throws IllegalArgumentException se a transação não tem contraparte
	 */
	public Payee ensureFor(Transaction tx) {
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		Payee payee = payees.owning(PayeeIdentifier.of(reported))
			.resolveOrDraft(reported)
			.orElseThrow(() -> new IllegalArgumentException("Esta transação não tem contraparte para virar favorecido"));
		return payee.id() != null ? payee : payees.save(payee);
	}

	/**
	 * O nome da fonte escrito como o Cofre mostra, se ele vem todo em maiúsculas (a proposta do "Padronizar nomes");
	 * nulo se já está bom ou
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
