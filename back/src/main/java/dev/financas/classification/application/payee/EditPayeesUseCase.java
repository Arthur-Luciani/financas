package dev.financas.classification.application.payee;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Casos de uso da tela Favorecidos (ADR-0008): cadastrar, editar o padrão (apelido, conta padrão, "sou
 * eu"), juntar e separar identificadores. O cadastro é reaplicado ao fim do lote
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
	 * O padrão do favorecido.
	 *
	 * @param defaultAccountId a conta padrão; em "sou eu", a conta sua das saídas (nula = "Contas
	 *                         próprias não acompanhadas")
	 */
	public record Changes(String nickname, Long defaultAccountId, boolean self) {
	}

	@Transactional
	public Recorded<Payee> update(long id, Changes changes) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			Payee current = payees.findExisting(id);
			Account account = changes.defaultAccountId() == null ? null : accounts.findExisting(changes.defaultAccountId());
			Payee next = current.withNickname(changes.nickname());
			next = changes.self() ? next.markSelf(account) : next.unmarkSelf().withDefaultAccount(account);
			recorder.describe("Favorecido: " + next.label());
			return save(next);
		});
	}

	/**
	 * Grava o favorecido e confere a conta padrão contra as transações que ele tem com o cadastro já
	 * gravado (juntar e acrescentar nome trazem transações novas). Precisa estar numa transação, que a
	 * recusa desfaz.
	 *
	 * @throws IllegalArgumentException se a conta padrão é a conta das transações dele
	 */
	public Payee save(Payee payee) {
		Payee before = payee.id() == null ? null : payees.findById(payee.id()).orElse(null);
		Payee saved = payees.save(payee);
		syncRules(before, saved);
		if (saved.defaultAccountId() == null) {
			return saved;
		}
		Account account = accounts.findExisting(saved.defaultAccountId());
		if (!account.isCategory() && factAccountIds(transactionsOf(saved)).contains(account.id())) {
			throw new IllegalArgumentException("\"" + account.name() + "\" é a conta das transações de " + saved.label()
					+ ": como categoria padrão, seria uma transferência para ela mesma");
		}
		return saved;
	}

	/**
	 * A categoria padrão e o "sou eu" do favorecido são regras (ADR-0036): quando um deles muda, a regra muda
	 * junto, no mesmo lote.
	 */
	private void syncRules(Payee before, Payee after) {
		long ownUntracked = accounts.findSystem(SystemAccount.OWN_UNTRACKED).id();
		PayeeRules.Plan plan = PayeeRules.sync(before, after, rules.findAll(), ownUntracked);
		plan.delete().forEach(rules::delete);
		plan.save().forEach(rules::save);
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

	private List<Transaction> transactionsOf(Payee payee) {
		Payees all = payees.payees();
		return transactions.findAll()
			.stream()
			.filter(tx -> all.resolve(tx.facts().getFirst().counterparty())
				.filter(p -> p.id().equals(payee.id()))
				.isPresent())
			.toList();
	}

	/** Junta o outro favorecido neste: os identificadores e as regras dele passam para este. */
	@Transactional
	public Recorded<Payee> merge(long id, long otherId) {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			if (id == otherId) {
				throw new IllegalArgumentException("Um favorecido não se junta com ele mesmo");
			}
			Payee payee = payees.findExisting(id);
			Payee other = payees.findExisting(otherId);
			recorder.describe("Juntar " + other.label() + " em " + payee.label());
			for (Rule rule : rules.findAll()) {
				if (!Objects.equals(rule.when().payeeId(), otherId)) {
					continue;
				}
				// a categoria padrão e o "sou eu" do absorvido já entram no favorecido que fica (merge) e viram a regra dele
				if (PayeeRules.kindOf(rule, otherId).isPresent()) {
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
