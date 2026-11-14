package dev.financas.classification.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.application.resolution.ResolutionRepository;
import dev.financas.classification.application.rule.CandidateRuleRepository;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.RefundPair;
import dev.financas.classification.domain.classifier.RefundPairs;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Aplica o cadastro (favorecidos, regras e o automático) às transações, gravando pelos repositórios
 * que anotam no histórico: quem chama tem de estar numa alteração. Também grava a resolução de cada
 * transação, que é derivada e fica fora do histórico.
 */
@Component
public class Reclassifier {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final PayeeRepository payees;

	private final RuleRepository rules;

	private final ResolutionRepository resolutions;

	private final CandidateRuleRepository candidateRules;

	private final CompanyNames companyNames;

	public Reclassifier(TransactionRepository transactions, AccountRepository accounts, PayeeRepository payees,
			RuleRepository rules, CandidateRuleRepository candidateRules, ResolutionRepository resolutions,
			CompanyNames companyNames) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.payees = payees;
		this.rules = rules;
		this.candidateRules = candidateRules;
		this.resolutions = resolutions;
		this.companyNames = companyNames;
	}

	/**
	 * O classificador destas transações (ADR-0052, item 6): montado só com as candidatas delas ({@link Candidates}),
	 * decide para cada uma o mesmo que o cadastro inteiro. Uma montagem por operação, passada adiante.
	 */
	public Classifier classifierFor(Collection<Transaction> txs) {
		return classifierFor(txs, Also.NOTHING);
	}

	/** O classificador destas transações e do que a operação cita além delas. */
	public Classifier classifierFor(Collection<Transaction> txs, Also also) {
		return classifierFor(txs, also, List.of());
	}

	/**
	 * O classificador destas transações, do que a operação cita além delas e das contrapartes informadas de um
	 * agregado (#558, etapa 3): o favorecido e o nome mostrado de cada uma saem como os de uma transação dela.
	 */
	public Classifier classifierFor(Collection<Transaction> txs, Also also, Collection<ReportedCounterparty> reported) {
		Set<PayeeIdentifier> identifiers = new LinkedHashSet<>(Candidates.identifiers(txs));
		reported.forEach(counterparty -> identifiers.addAll(PayeeIdentifier.of(counterparty)));
		Map<Long, Payee> found = new LinkedHashMap<>();
		payees.findOwners(identifiers).forEach(payee -> found.put(payee.id(), payee));
		Set<Long> cited = new LinkedHashSet<>(also.payeeIds());
		cited.removeAll(found.keySet());
		if (!cited.isEmpty()) {
			payees.findByIds(cited).forEach(payee -> found.put(payee.id(), payee));
		}
		List<Rule> candidates = new ArrayList<>(candidateRules.findCandidates(Candidates.subjects(txs), found.keySet()));
		Set<Long> ruleIds = candidates.stream().map(Rule::id).collect(Collectors.toSet());
		for (long id : also.ruleIds()) {
			if (!ruleIds.contains(id)) {
				rules.findById(id).ifPresent(candidates::add);
			}
		}
		Map<Long, Account> chosen = new LinkedHashMap<>();
		accounts.findSystemAccounts().forEach(account -> chosen.put(account.id(), account));
		Set<Long> accountIds = new LinkedHashSet<>(Candidates.accountIds(candidates, txs));
		accountIds.addAll(also.accountIds());
		accountIds.removeAll(chosen.keySet());
		if (!accountIds.isEmpty()) {
			accounts.findByIds(accountIds).forEach(account -> chosen.put(account.id(), account));
		}
		Set<String> cnpjs = Candidates.cnpjs(found.values(), txs);
		reported.stream()
			.filter(Objects::nonNull)
			.map(counterparty -> PayeeIdentifier.normalizedDocument(counterparty.document()))
			.filter(Objects::nonNull)
			.forEach(cnpjs::add);
		return Classifier.of(new Payees(found.values()), candidates, chosen.values(),
				cnpjs.isEmpty() ? Map.of() : companyNames.byCnpj(cnpjs));
	}

	/**
	 * Reaplica o cadastro depois de uma mudança nele (ADR-0033, item 3): só as pendentes seguem; as já
	 * classificadas ficam, mesmo as que vieram do cadastro.
	 *
	 * @return os ids das transações que mudaram
	 */
	public Set<Long> reapply() {
		List<Transaction> all = transactions.findAll();
		return save(all, classifierFor(all)::reapply);
	}

	/**
	 * Reaplica o cadastro em todas as transações que o seguem (pendentes, {@code RULE} e {@code AUTO}); a
	 * que perde o motivo volta a pendente. Só para o cadastro que nasce inteiro depois das transações (a
	 * demonstração, a migração do app antigo).
	 *
	 * @return os ids das transações que mudaram
	 */
	public Set<Long> reapplyAll() {
		List<Transaction> all = transactions.findAll();
		return save(all, classifierFor(all)::apply);
	}

	private Set<Long> save(List<Transaction> txs, UnaryOperator<Transaction> classify) {
		Set<Long> changed = new HashSet<>();
		for (Transaction tx : txs) {
			Transaction next = classify.apply(tx);
			// o classificador devolve a mesma instância quando nada muda
			@SuppressWarnings("ReferenceEquality")
			boolean moved = next != tx;
			if (moved) {
				changed.add(transactions.save(next).id());
			}
		}
		return changed;
	}

	/**
	 * Classifica as transações que acabaram de chegar: a devolução marcada junta com a saída que ela
	 * anula; as demais pendentes passam pelo cadastro.
	 *
	 * @return os ids das transações que mudaram (as absorvidas não estão mais lá)
	 */
	public Set<Long> classifyArrived(Collection<Long> arrivedIds) {
		if (arrivedIds.isEmpty()) {
			return Set.of();
		}
		List<Transaction> all = transactions.findAll();
		Classifier classifier = classifierFor(all);
		List<Transaction> arrived = all.stream().filter(tx -> arrivedIds.contains(tx.id())).toList();
		Set<Long> changed = new HashSet<>();
		Set<Long> joined = new HashSet<>();
		for (RefundPair pair : RefundPairs.find(arrived, all, classifier)) {
			Transaction reversal = pair.joined(accounts.findSystem(SystemAccount.SUSPENSE));
			transactions.saveAll(List.of(reversal), List.of(pair.original().id()));
			changed.add(reversal.id());
			joined.add(pair.refund().id());
			joined.add(pair.original().id());
		}
		changed.addAll(save(arrived.stream().filter(tx -> !joined.contains(tx.id())).toList(), classifier::apply));
		return changed;
	}

	/** Grava a resolução das transações, se mudou (todas, com {@code ids} nulo). */
	public void refreshResolutions(Collection<Long> ids) {
		if (ids != null && ids.isEmpty()) {
			return;
		}
		if (ids == null) {
			Map<Long, Resolution> stored = resolutions.findAll();
			List<Transaction> all = transactions.findAll();
			Classifier classifier = classifierFor(all);
			for (Transaction tx : all) {
				save(tx, classifier.resolve(tx), stored.get(tx.id()));
			}
			return;
		}
		List<Transaction> found = ids.stream().map(transactions::findById).flatMap(Optional::stream).toList();
		Classifier classifier = classifierFor(found);
		for (Transaction tx : found) {
			save(tx, classifier.resolve(tx), resolutions.find(tx.id()).orElse(null));
		}
	}

	/**
	 * Refaz a resolução das transações cujo favorecido tem o CNPJ ou cuja contraparte informa esse documento: a
	 * resposta da consulta passou a dar nome a elas (ADR-0046, item 3).
	 */
	public void refreshResolutionsOfCnpj(String cnpj) {
		PayeeIdentifier document = PayeeIdentifier.document(cnpj);
		List<Transaction> all = transactions.findAll();
		Classifier classifier = classifierFor(all);
		List<Long> ids = all
			.stream()
			.filter(tx -> !tx.facts().isEmpty())
			.filter(tx -> classifier.payeeOf(tx).map(p -> p.identifiers().contains(document)).orElse(false)
					|| document.value().equals(PayeeIdentifier.normalizedDocument(
							tx.facts().getFirst().counterparty() == null ? null
									: tx.facts().getFirst().counterparty().document())))
			.map(Transaction::id)
			.toList();
		refreshResolutions(ids);
	}

	private void save(Transaction tx, Resolution resolution, Resolution stored) {
		if (!resolution.equals(stored)) {
			resolutions.save(tx.id(), resolution);
		}
	}

	/** A resolução gravada de cada transação (lidas pelos ids delas); calculada na hora se ainda não há. */
	public Map<Long, Resolution> resolutionsOf(Collection<Transaction> txs) {
		if (txs.isEmpty()) {
			return new HashMap<>();
		}
		Map<Long, Resolution> stored = resolutions.findByTransactions(txs.stream().map(Transaction::id).toList());
		List<Transaction> missing = txs.stream().filter(tx -> !stored.containsKey(tx.id())).toList();
		Classifier classifier = missing.isEmpty() ? null : classifierFor(missing);
		Map<Long, Resolution> result = new HashMap<>();
		for (Transaction tx : txs) {
			Resolution resolution = stored.get(tx.id());
			result.put(tx.id(), resolution != null ? resolution : classifier.resolve(tx));
		}
		return result;
	}

	/** A resolução gravada da transação; calculada na hora se ainda não há. */
	public Resolution resolutionOf(Transaction tx) {
		Optional<Resolution> stored = resolutions.find(tx.id());
		return stored.orElseGet(() -> classifierFor(List.of(tx)).resolve(tx));
	}

}
