package dev.financas.boot.application.migration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.boot.domain.migration.CategoryOrder;
import dev.financas.boot.domain.migration.GroupKeys;
import dev.financas.boot.domain.migration.MigrationReport;
import dev.financas.boot.domain.migration.NameMatcher.Candidate;
import dev.financas.boot.domain.migration.NameMatcher;
import dev.financas.boot.domain.migration.PayeePlan.Create;
import dev.financas.boot.domain.migration.PayeePlan.Reuse;
import dev.financas.boot.domain.migration.PayeePlan.Skip;
import dev.financas.boot.domain.migration.PayeePlan;
import dev.financas.boot.domain.migration.RuleTranslator.Skipped;
import dev.financas.boot.domain.migration.RuleTranslator.Translated;
import dev.financas.boot.domain.migration.RuleTranslator;
import dev.financas.boot.domain.migration.V0Accounts;
import dev.financas.boot.domain.migration.V0Category;
import dev.financas.boot.domain.migration.V0Data;
import dev.financas.boot.domain.migration.V0Payee;
import dev.financas.boot.domain.migration.V0Rule;
import dev.financas.boot.domain.migration.V0Transaction;
import dev.financas.classification.application.Also;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeHistory.ChangeSetSummary;
import dev.financas.history.application.ChangeHistory;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.insights.application.recurring.GetRecurringUseCase;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.account.UpdateAccountUseCase;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Migra o cadastro do app antigo para o Cofre (R7, ADR-0022): categorias, favorecidos, regras e
 * recorrentes ignorados. Nenhuma decisão das transações antigas migra; elas só servem para ensinar ao
 * favorecido migrado o nome que a fonte usa ({@link NameMatcher}).
 *
 * Tudo entra numa alteração só ({@link ChangeCause#MIGRATION}), pelos casos de uso de sempre: o histórico
 * guarda o antes e o depois, o fim da alteração reclassifica as transações com o cadastro novo, e a alteração
 * se desfaz inteiro. Qualquer recusa no meio desfaz tudo (nada é gravado). A migração roda uma vez:
 * com uma alteração de migração em vigor, recusa.
 */
@Service
public class MigrateFromV0UseCase {

	private final V0Database v0;

	private final ChangeRecorder recorder;

	private final ChangeHistory history;

	private final AccountRepository accounts;

	private final CreateAccountUseCase createAccount;

	private final UpdateAccountUseCase updateAccount;

	private final PayeeRepository payees;

	private final EditPayeesUseCase editPayees;

	private final EditRulesUseCase editRules;

	private final TransactionRepository transactions;

	private final GetRecurringUseCase recurring;

	private final Reclassifier reclassifier;

	public MigrateFromV0UseCase(V0Database v0, ChangeRecorder recorder, ChangeHistory history,
			AccountRepository accounts, CreateAccountUseCase createAccount, UpdateAccountUseCase updateAccount,
			PayeeRepository payees, EditPayeesUseCase editPayees, EditRulesUseCase editRules,
			TransactionRepository transactions, GetRecurringUseCase recurring, Reclassifier reclassifier) {
		this.v0 = v0;
		this.recorder = recorder;
		this.history = history;
		this.accounts = accounts;
		this.createAccount = createAccount;
		this.updateAccount = updateAccount;
		this.payees = payees;
		this.editPayees = editPayees;
		this.editRules = editRules;
		this.transactions = transactions;
		this.recurring = recurring;
		this.reclassifier = reclassifier;
	}

	/** A alteração gravada (para o "Desfazer") e o relatório. */
	public record Result(Long changeSetId, MigrationReport report) {
	}

	@Transactional
	public Result migrate(Path file) {
		V0Data data = v0.read(file);
		requireNotMigrated();
		Map<String, Account> tracked = trackedAccounts(data.transactions());
		MigrationReport.Builder report = MigrationReport.builder();
		Recorded<Void> recorded = recorder.recorded(ChangeCause.MIGRATION, () -> {
			Map<Long, Long> categories = categories(data.categories(), report);
			Map<Long, Long> payeeIds = payees(data, categories, report);
			learnNames(data, tracked, payeeIds, report);
			Map<Long, Long> ruleIds = rules(data, categories, payeeIds, report);
			archive(data.categories(), categories);
			ignoredRecurring(data.ignoredRecurring(), payeeIds, ruleIds, report);
			// o cadastro chega inteiro depois das transações do Pluggy: alcança também as já classificadas
			reclassifier.reapplyAll();
			recorder.describe(ChangeCause.MIGRATION.label());
			return null;
		});
		return new Result(recorded.changeSetId(), report.build());
	}

	/** Uma alteração de migração que não foi desfeita (ou foi refeita) quer dizer que ela já rodou. */
	private void requireNotMigrated() {
		Map<Long, ChangeSetSummary> changeSets = history.recent(Integer.MAX_VALUE)
			.stream()
			.collect(Collectors.toMap(ChangeSetSummary::id, changeSet -> changeSet));
		boolean migrated = changeSets.values()
			.stream()
			.anyMatch(changeSet -> changeSet.cause() == ChangeCause.MIGRATION && inEffect(changeSet, changeSets));
		if (migrated) {
			throw new IllegalStateException(
					"O app antigo já foi migrado. Para migrar de novo, desfaça a migração na Atividade.");
		}
	}

	private static boolean inEffect(ChangeSetSummary changeSet, Map<Long, ChangeSetSummary> changeSets) {
		ChangeSetSummary undo = changeSet.undoneBy() == null ? null : changeSets.get(changeSet.undoneBy());
		return undo == null || !inEffect(undo, changeSets);
	}

	/** A conta acompanhada de cada conta antiga; recusa se alguma não tem par. */
	private Map<String, Account> trackedAccounts(List<V0Transaction> old) {
		List<Account> tracked = accountsWhere(
				account -> account.type().isTracked() && account.details() instanceof BankDetails);
		Map<String, Account> byStatementAccount = new LinkedHashMap<>();
		for (String statementAccount : old.stream().map(V0Transaction::account).distinct().toList()) {
			Account account = tracked.stream()
				.filter(candidate -> V0Accounts.matches(statementAccount,
						((BankDetails) candidate.details()).identification()))
				.findFirst()
				.orElseThrow(() -> new IllegalStateException("A conta " + statementAccount
						+ " do app antigo não tem par entre as contas do Cofre: sincronize o Pluggy antes de migrar."));
			byStatementAccount.put(statementAccount, account);
		}
		return byStatementAccount;
	}

	/** As categorias de despesa: cria as que faltam; uma de mesmo nome e lugar é reaproveitada. */
	private Map<Long, Long> categories(List<V0Category> old, MigrationReport.Builder report) {
		Map<Long, Long> ids = new HashMap<>();
		int created = 0;
		int reused = 0;
		Set<Long> notSpending = CategoryOrder.notSpending(old);
		old.stream()
			.filter(category -> notSpending.contains(category.id()) && !category.notSpending())
			.forEach(category -> report.leftOut("Categoria " + category.name()
					+ ": é subcategoria de \"Não é gasto\", que não existe mais"));
		for (V0Category category : CategoryOrder.of(old)) {
			Long parentId = null;
			if (category.parentId() != null) {
				parentId = ids.get(category.parentId());
				if (parentId == null) {
					report.leftOut("Categoria " + category.name() + ": a categoria mãe não foi migrada");
					continue;
				}
			}
			Optional<Account> existing = byName(category.name());
			if (existing.isPresent()) {
				Account account = existing.get();
				if (account.klass() != AccountClass.EXPENSE || account.type() != AccountType.CATEGORY
						|| !Objects.equals(account.parentId(), parentId)) {
					throw new IllegalStateException("Já existe no Cofre uma conta chamada \"" + account.name()
							+ "\" que não é a mesma categoria de despesa do app antigo: renomeie-a e migre de novo.");
				}
				if (account.archived()) {
					// a regra e o favorecido não apontam para categoria arquivada
					throw new IllegalStateException("A categoria \"" + account.name()
							+ "\" do Cofre está arquivada: restaure-a (ou renomeie-a) e migre de novo.");
				}
				ids.put(category.id(), account.id());
				reused++;
				continue;
			}
			Account account = createAccount.execute(new CreateAccountUseCase.Command(category.name(),
					AccountType.CATEGORY, AccountClass.EXPENSE, parentId, null, null, null))
				.value();
			ids.put(category.id(), account.id());
			created++;
		}
		int archived = (int) old.stream()
			.filter(category -> category.archived() && ids.containsKey(category.id()))
			.count();
		report.categories(created, reused, archived);
		return ids;
	}

	private Optional<Account> byName(String name) {
		String wanted = name.strip().toLowerCase(Locale.ROOT);
		return accountsWhere(account -> account.name().strip().toLowerCase(Locale.ROOT).equals(wanted)).stream()
			.findFirst();
	}

	/** Quantas contas por lote ao passar pelo plano de contas (#558, etapa 5). */
	static final int ACCOUNT_BATCH = 500;

	/** As contas que passam no filtro, lidas em lotes, na ordem do plano (posição e id). */
	private List<Account> accountsWhere(Predicate<Account> filter) {
		List<Account> found = new ArrayList<>();
		long after = Long.MIN_VALUE;
		while (true) {
			List<Account> lot = accounts.findBatch(after, ACCOUNT_BATCH);
			if (lot.isEmpty()) {
				break;
			}
			lot.stream().filter(filter).forEach(found::add);
			after = lot.getLast().id();
		}
		found.sort(Comparator.comparingInt(Account::position).thenComparing(Account::id));
		return found;
	}

	/**
	 * Os favorecidos ({@link PayeePlan}): o que o Cofre já tem é reaproveitado, com o cadastro de lá; os
	 * outros nascem com os nomes livres, e o nome que já é de um favorecido do Cofre fica com ele.
	 */
	private Map<Long, Long> payees(V0Data data, Map<Long, Long> categories, MigrationReport.Builder report) {
		Set<Long> notSpending = CategoryOrder.notSpending(data.categories());
		Map<Long, Long> ids = new HashMap<>();
		int created = 0;
		int reused = 0;
		for (V0Payee old : data.payees().stream().sorted(Comparator.comparingLong(V0Payee::id)).toList()) {
			Payees book = new Payees(payees.findOwners(old.names().stream().map(PayeeIdentifier::name).toList()));
			Map<String, Long> owners = new HashMap<>();
			for (String name : old.names()) {
				book.owner(PayeeIdentifier.name(name)).ifPresent(owner -> owners.put(name, owner.id()));
			}
			switch (PayeePlan.of(old, owners)) {
				case Skip skip -> {
					report.leftOut(old.label() + ": os nomes já são de favorecidos diferentes do Cofre ("
							+ String.join(", ", skip.taken()) + ")");
					continue;
				}
				case Reuse reuse -> {
					reuse.newNames().forEach(name -> editPayees.addName(reuse.payeeId(), name));
					report.toCheck(old.label() + ": já existia no Cofre como " + DisplayNames.of(payees.findExisting(reuse.payeeId()).label())
							+ "; o cadastro de lá ficou como estava");
					ids.put(old.id(), reuse.payeeId());
					reused++;
					continue;
				}
				case Create create -> {
					for (String name : create.taken()) {
						report.toCheck(old.label() + ": o nome " + name + " já é do favorecido "
								+ book.byId(owners.get(name)).map(Payee::label).orElse(name) + " do Cofre e ficou com ele");
					}
					long id = editPayees.createForName(create.names().getFirst()).value().id();
					create.names().stream().skip(1).forEach(name -> editPayees.addName(id, name));
					ids.put(old.id(), id);
					created++;
					update(old, id, categories, notSpending, report);
				}
			}
		}
		report.payees(created, reused);
		return ids;
	}

	/**
	 * O apelido do favorecido criado e a regra da conta dele. O "sou eu" do app antigo vira a regra do favorecido
	 * para "Contas próprias não acompanhadas".
	 */
	private void update(V0Payee old, long id, Map<Long, Long> categories, Set<Long> notSpending,
			MigrationReport.Builder report) {
		Long account = null;
		if (old.defaultCategoryId() != null && notSpending.contains(old.defaultCategoryId())) {
			if (!old.toOwnAccounts()) {
				report.toCheck(old.label()
						+ ": a categoria padrão era \"Não é gasto\", que não existe mais; ficou sem categoria padrão");
			}
		}
		else if (old.defaultCategoryId() != null && !old.toOwnAccounts()) {
			account = categories.get(old.defaultCategoryId());
			if (account == null) {
				report.toCheck(old.label() + ": a categoria padrão não foi migrada; ficou sem categoria padrão");
			}
		}
		if (old.toOwnAccounts()) {
			account = editPayees.ownUntrackedId();
		}
		if (old.nickname() != null) {
			editPayees.update(id, old.nickname());
		}
		if (account != null) {
			editPayees.alwaysTo(payees.findExisting(id), Optional.empty(), account);
		}
	}

	/**
	 * Para cada transação antiga de um favorecido migrado que casa com um lançamento de fato, o nome que
	 * a fonte dá passa a ser também do favorecido (se ainda não é de ninguém).
	 */
	private void learnNames(V0Data data, Map<String, Account> tracked, Map<Long, Long> payeeIds,
			MigrationReport.Builder report) {
		int learned = 0;
		Set<String> notes = new LinkedHashSet<>();
		List<NameMatcher.Unmatched> unmatched = new ArrayList<>();
		// os donos só dos nomes que a fonte usa, lidos por conta pelos identificadores (#558, etapa 5)
		Payees book = new Payees(List.of());
		Set<PayeeIdentifier> asked = new HashSet<>();
		Map<Long, V0Payee> oldPayees = data.payees()
			.stream()
			.collect(Collectors.toMap(V0Payee::id, payee -> payee));
		for (Map.Entry<String, Account> pair : tracked.entrySet()) {
			List<V0Transaction> old = data.transactions()
				.stream()
				.filter(tx -> tx.account().equals(pair.getKey()))
				.toList();
			NameMatcher.Result result = NameMatcher.match(old, candidates(pair.getValue().id()));
			unmatched.addAll(result.unmatched());
			Set<PayeeIdentifier> names = new LinkedHashSet<>();
			for (Candidate candidate : result.matches().values()) {
				String key = candidate.counterpartyName() == null ? null : CounterpartyNames.key(candidate.counterpartyName());
				if (key != null && asked.add(PayeeIdentifier.name(key))) {
					names.add(PayeeIdentifier.name(key));
				}
			}
			if (!names.isEmpty()) {
				for (Payee owner : payees.findOwners(names)) {
					book = book.with(owner);
				}
			}
			for (V0Transaction tx : old) {
				Candidate candidate = result.matches().get(tx.id());
				Long payeeId = tx.payeeId() == null ? null : payeeIds.get(tx.payeeId());
				if (candidate == null || payeeId == null || candidate.counterpartyName() == null) {
					continue;
				}
				String key = CounterpartyNames.key(candidate.counterpartyName());
				if (key == null) {
					continue;
				}
				PayeeIdentifier name = PayeeIdentifier.name(key);
				Optional<Payee> owner = book.owner(name);
				if (owner.isEmpty()) {
					book = book.with(editPayees.addName(payeeId, candidate.counterpartyName()).value());
					learned++;
				}
				else if (!owner.get().id().equals(payeeId)) {
					notes.add(oldPayees.get(tx.payeeId()).label() + ": o Pluggy usa o nome " + name.value()
							+ ", que já é do favorecido " + owner.get().label());
				}
			}
		}
		notes.forEach(report::toCheck);
		report.learnedNames(learned);
		report.unmatched(unmatched);
	}

	/** Os lançamentos de fato da conta que ainda valem, como candidatos ao casamento. */
	private List<Candidate> candidates(long accountId) {
		List<Candidate> candidates = new ArrayList<>();
		for (Transaction tx : transactions.findByAccount(accountId)) {
			tx.facts()
				.stream()
				.filter(entry -> entry.account().id() == accountId && entry.status() != EntryStatus.REMOVED)
				.forEach(entry -> candidates.add(new Candidate(tx.id(), entry.postedOn(), entry.amount(),
						entry.counterparty() == null ? null : entry.counterparty().name())));
		}
		return candidates;
	}

	/**
	 * As regras, criadas da última para a primeira (cada uma entra no topo): ficam na ordem de antes,
	 * acima das que o Cofre já tinha.
	 */
	private Map<Long, Long> rules(V0Data data, Map<Long, Long> categories, Map<Long, Long> payeeIds,
			MigrationReport.Builder report) {
		RuleTranslator.Targets targets = new RuleTranslator.Targets(categories, CategoryOrder.notSpending(data.categories()),
				accounts.findSystem(SystemAccount.INCOME).id(), payeeIds);
		List<V0Rule> ordered = data.rules()
			.stream()
			.sorted(Comparator.comparingInt(V0Rule::priority).thenComparingLong(V0Rule::id))
			.toList();
		Map<Long, Long> ids = new HashMap<>();
		List<String> leftOut = new ArrayList<>();
		List<String> toCheck = new ArrayList<>();
		for (V0Rule old : ordered.reversed()) {
			switch (RuleTranslator.translate(old, targets)) {
				case Skipped skipped -> leftOut.add(old.label() + ": " + skipped.reason());
				case Translated translated -> {
					// confere antes: a recusa de dentro do create marcaria a transação inteira para desfazer
					try {
						EditRulesUseCase.check(translated.rule(),
								reclassifier.classifierFor(List.of(), Also.rules(translated.rule())));
					}
					catch (IllegalArgumentException | IllegalStateException e) {
						leftOut.add(old.label() + ": o Cofre recusa: " + e.getMessage());
						continue;
					}
					Rule rule = editRules.create(translated.rule()).value().rule();
					ids.put(old.id(), rule.id());
					if (translated.note() != null) {
						toCheck.add(old.label() + ": " + translated.note());
					}
				}
			}
		}
		leftOut.reversed().forEach(report::leftOut);
		toCheck.reversed().forEach(report::toCheck);
		report.rules(ids.size());
		return ids;
	}

	/** Arquiva por último: uma regra ou um favorecido não aponta para categoria arquivada. */
	private void archive(List<V0Category> old, Map<Long, Long> categories) {
		for (V0Category category : CategoryOrder.of(old)) {
			Long id = categories.get(category.id());
			if (category.archived() && id != null && !accounts.findExisting(id).archived()) {
				updateAccount.execute(id, null, true);
			}
		}
	}

	/** "Não é recorrente": preferência da tela, fora do histórico (não se desfaz com a alteração). */
	private void ignoredRecurring(List<String> keys, Map<Long, Long> payeeIds, Map<Long, Long> ruleIds,
			MigrationReport.Builder report) {
		int migrated = 0;
		for (String key : keys) {
			Optional<String> translated = GroupKeys.translate(key, payeeIds, ruleIds);
			if (translated.isPresent()) {
				recurring.dismiss(translated.get());
				migrated++;
			}
			else {
				report.leftOut("Recorrente ignorado " + key + ": o favorecido ou a regra dele não foi migrado");
			}
		}
		report.ignoredRecurring(migrated);
	}
}
