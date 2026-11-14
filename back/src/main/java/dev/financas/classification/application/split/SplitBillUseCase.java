package dev.financas.classification.application.split;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.account.ReceivableAccounts;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: o racha de uma saída (ADR-0048, itens 3 e 5). A parte do usuário vai numa categoria de despesa e
 * cada devedor ganha a dele na conta "A receber" dele; para cada favorecido cadastrado ligado ao devedor nasce a
 * regra "favorecido, entrada → conta do devedor". Tudo numa alteração só.
 */
@Component
public class SplitBillUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final ReceivableAccounts receivables;

	private final PayeeRepository payees;

	private final RuleRepository rules;

	private final Reclassifier reclassifier;

	private final ChangeRecorder recorder;

	public SplitBillUseCase(TransactionRepository transactions, AccountRepository accounts,
			ReceivableAccounts receivables, PayeeRepository payees, RuleRepository rules, Reclassifier reclassifier,
			ChangeRecorder recorder) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.receivables = receivables;
		this.payees = payees;
		this.rules = rules;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
	}

	/**
	 * Um devedor: a conta existente ({@code accountId}) ou um nome (a conta é criada ou reaproveitada).
	 *
	 * @param payeeIds os favorecidos cadastrados que pagam por ele
	 */
	public record Debtor(Long accountId, String name, BigDecimal amount, Set<Long> payeeIds) {

		public Debtor {
			payeeIds = payeeIds == null ? Set.of() : Set.copyOf(payeeIds);
		}
	}

	/**
	 * O pedido do racha.
	 *
	 * @param categoryId a categoria de despesa da parte do usuário
	 * @param mine       a parte do usuário, no sinal do livro (positiva)
	 */
	public record Command(long transactionId, Long categoryId, BigDecimal mine, List<Debtor> debtors) {

		public Command {
			debtors = debtors == null ? List.of() : List.copyOf(debtors);
		}
	}

	@Transactional
	public Recorded<Transaction> execute(Command command) {
		Objects.requireNonNull(command.categoryId(), "Informe a categoria da sua parte");
		Objects.requireNonNull(command.mine(), "Informe a sua parte");
		if (command.debtors().isEmpty()) {
			throw new IllegalArgumentException("Informe quem deve");
		}
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Transaction tx = transactions.findExisting(command.transactionId());
			transactions.requireNotOpeningBalance(tx.id());
			Entry fact = Classifier.theFact(tx)
				.orElseThrow(() -> new IllegalArgumentException("Uma transação juntada não se divide em um racha"));
			if (Direction.of(fact) != Direction.OUT) {
				throw new IllegalArgumentException("Só uma saída pode ser dividida com quem te deve");
			}
			Account category = accounts.findExisting(command.categoryId());
			if (!category.isCategory() || category.klass() != AccountClass.EXPENSE) {
				throw new IllegalArgumentException("\"" + category.name() + "\" não é uma categoria de despesa");
			}
			requirePositive(command.mine(), "A sua parte deve ser maior que zero");
			List<Allocation> allocations = new ArrayList<>();
			allocations.add(new Allocation(category, command.mine()));
			List<Account> debtorAccounts = new ArrayList<>();
			for (Debtor debtor : command.debtors()) {
				requirePositive(debtor.amount(), "O valor de cada devedor deve ser maior que zero");
				Account account = debtorAccount(debtor);
				debtorAccounts.add(account);
				allocations.add(new Allocation(account, debtor.amount()));
			}
			String name = reclassifier.classifierFor(List.of(tx)).resolve(tx).name();
			Transaction saved = transactions.save(tx.split(allocations, ClassificationSource.MANUAL));
			for (int i = 0; i < debtorAccounts.size(); i++) {
				for (long payeeId : command.debtors().get(i).payeeIds()) {
					ruleFor(payeeId, debtorAccounts.get(i));
				}
			}
			recorder.describe("Racha: " + name + " — " + IntStream.range(0, debtorAccounts.size())
				.mapToObj(i -> debtorAccounts.get(i).name() + " " + command.debtors().get(i).amount().toPlainString())
				.collect(Collectors.joining(", ")));
			return saved;
		});
	}

	private Account debtorAccount(Debtor debtor) {
		if (debtor.accountId() == null) {
			if (debtor.name() == null || debtor.name().isBlank()) {
				throw new IllegalArgumentException("Informe quem deve: o nome ou a conta");
			}
			return receivables.ensureFor(debtor.name());
		}
		Account account = accounts.findExisting(debtor.accountId());
		if (account.type() != AccountType.RECEIVABLE || account.isTopLevel()) {
			throw new IllegalArgumentException("\"" + account.name() + "\" não é a conta de um devedor");
		}
		if (account.archived()) {
			throw new IllegalArgumentException("\"" + account.name() + "\" está arquivada");
		}
		return account;
	}

	/** A regra "favorecido, entrada → conta", no fim da ordem; nada muda se o favorecido já tem uma para a conta. */
	private void ruleFor(long payeeId, Account account) {
		Payee payee = payees.findExisting(payeeId);
		List<Rule> all = rules.findAll();
		Optional<Rule> existing = PayeeRules.of(all, payee.id())
			.stream()
			.filter(rule -> rule.when().direction() == Direction.IN
					&& Objects.equals(rule.then().counterAccountId(), account.id()))
			.findFirst();
		if (existing.isPresent()) {
			return;
		}
		int next = all.stream().mapToInt(Rule::priority).max().orElse(0) + 1;
		rules.save(PayeeRules.rule(payee.id(), Direction.IN, account.id()).withPriority(next));
	}

	private static void requirePositive(BigDecimal value, String message) {
		if (value.signum() <= 0) {
			throw new IllegalArgumentException(message);
		}
	}
}
