package dev.financas.classification.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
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
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Aplica o cadastro (favorecidos, regras e o automático) às transações, gravando pelos repositórios
 * que anotam no histórico: quem chama tem de estar numa alteração. Também grava a resolução de cada
 * transação, que é derivada e fica fora do histórico.
 */
@Component
public class Reclassifier {

	/**
	 * Quantas transações por lote em quem passa por todas (#558, etapa 5): o tamanho fixo que deixa a memória
	 * constante; o resultado não depende dele.
	 */
	public static final int BATCH = 500;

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
		Set<Long> missing = new LinkedHashSet<>(also.ruleIds());
		missing.removeAll(ruleIds);
		if (!missing.isEmpty()) {
			candidates.addAll(rules.findByIds(missing));
		}
		Map<Long, Account> chosen = new LinkedHashMap<>();
		accounts.findSystemAccounts(EnumSet.allOf(SystemAccount.class)).forEach(account -> chosen.put(account.id(), account));
		Set<Long> accountIds = new LinkedHashSet<>(Candidates.accountIds(candidates, txs));
		accountIds.addAll(also.accountIds());
		accountIds.removeAll(chosen.keySet());
		if (!accountIds.isEmpty()) {
			accounts.findByIds(accountIds).forEach(account -> chosen.put(account.id(), account));
		}
		Set<String> cnpjs = Candidates.cnpjs(found.values(), txs);
		cnpjs.addAll(Candidates.documents(reported));
		return Classifier.of(new Payees(found.values()), candidates, chosen.values(),
				cnpjs.isEmpty() ? Map.of() : companyNames.byCnpj(cnpjs));
	}

	/**
	 * Reaplica o cadastro depois de uma mudança nele (ADR-0033, item 3): só as pendentes seguem; as já
	 * classificadas ficam, mesmo as que vieram do cadastro. Lê só as pendentes, em lotes (#558, etapa 5).
	 *
	 * @return os ids das transações que mudaram
	 */
	public Set<Long> reapply() {
		return reapply(BATCH);
	}

	public Set<Long> reapply(int batch) {
		Set<Long> changed = new HashSet<>();
		inBatches(transactions::findPendingBatch, batch, lot -> changed.addAll(save(lot, classifierFor(lot)::reapply)));
		return changed;
	}

	/**
	 * Reaplica o cadastro em todas as transações que o seguem (pendentes, {@code RULE} e {@code AUTO}); a
	 * que perde o motivo volta a pendente. Só para o cadastro que nasce inteiro depois das transações (a
	 * demonstração, a migração do app antigo). Em lotes.
	 *
	 * @return os ids das transações que mudaram
	 */
	public Set<Long> reapplyAll() {
		return reapplyAll(BATCH);
	}

	public Set<Long> reapplyAll(int batch) {
		Set<Long> changed = new HashSet<>();
		inBatches(transactions::findBatch, batch, lot -> changed.addAll(save(lot, classifierFor(lot)::apply)));
		return changed;
	}

	/** Um lote: as transações de id maior que o primeiro argumento, por id, até o segundo. */
	@FunctionalInterface
	public interface Batches {
		List<Transaction> after(long afterId, int limit);
	}

	/**
	 * Passa por todas as transações que {@code batches} dá, um lote de até {@code batch} por vez (#558, etapa 5): a
	 * memória fica a de um lote, e o seguinte começa depois do maior id do anterior. O lote incompleto é o último: não
	 * há o que pedir depois dele (#565, etapa 2).
	 */
	public static void inBatches(Batches batches, int batch, Consumer<List<Transaction>> work) {
		if (batch < 1) {
			throw new IllegalArgumentException("O lote tem ao menos uma transação");
		}
		long after = Long.MIN_VALUE;
		while (true) {
			List<Transaction> lot = batches.after(after, batch);
			if (lot.isEmpty()) {
				return;
			}
			work.accept(lot);
			if (lot.size() < batch) {
				return;
			}
			after = lot.getLast().id();
		}
	}

	/** Classifica o lote e grava as que mudaram numa chamada só (#565, etapa 2). */
	private Set<Long> save(List<Transaction> txs, UnaryOperator<Transaction> classify) {
		return ids(saveAll(moved(txs, classify), List.of()));
	}

	/** As transações que o classificador muda, já mudadas; ele devolve a mesma instância quando nada muda. */
	@SuppressWarnings("ReferenceEquality")
	private static List<Transaction> moved(List<Transaction> txs, UnaryOperator<Transaction> classify) {
		List<Transaction> moved = new ArrayList<>();
		for (Transaction tx : txs) {
			Transaction next = classify.apply(tx);
			if (next != tx) {
				moved.add(next);
			}
		}
		return moved;
	}

	private List<Transaction> saveAll(List<Transaction> txs, Collection<Long> deletedIds) {
		return txs.isEmpty() && deletedIds.isEmpty() ? List.of() : transactions.saveAll(txs, deletedIds);
	}

	private static Set<Long> ids(Collection<Transaction> txs) {
		return txs.stream().map(Transaction::id).collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/**
	 * A classificação do fim de uma alteração ({@link ClassifyOnChangeSetClose}), com cada coisa lida uma vez (#565,
	 * etapa 2): as transações tocadas como a alteração já as tem, um classificador para elas e as gravações em lote.
	 *
	 * <ol>
	 * <li>com o cadastro mudado, passa por todas em lotes: em cada um, o mesmo classificador reaplica o cadastro nas
	 * pendentes e refaz a resolução de todas (a do último lote, depois da chegada);</li>
	 * <li>classifica as que chegaram: a devolução marcada junta com a saída que ela anula; as demais pendentes passam
	 * pelo cadastro ({@link Classifier#apply});</li>
	 * <li>refaz a resolução das tocadas (com o cadastro mudado, as do último lote e as que a chegada mudou: as outras já
	 * foram).</li>
	 * </ol>
	 *
	 * @param touched         as transações que a alteração mexeu, como estão agora (o último depois de cada uma, que o
	 *                        repositório que anota já releu do banco): não se relê
	 * @param arrived         as pendentes, entre elas, com lançamento de fato novo
	 * @param cadastroChanged se a alteração mexeu no cadastro
	 */
	public void classifyOnClose(Collection<Transaction> touched, Collection<Long> arrived, boolean cadastroChanged) {
		Closing closing = new Closing();
		if (cadastroChanged) {
			// a resolução do último lote espera a chegada: as que ela muda costumam estar nele, e são lidas uma vez só
			List<Transaction> last = new ArrayList<>();
			inBatches(transactions::findBatch, BATCH, lot -> {
				if (!last.isEmpty()) {
					refresh(last, closing.classifier);
				}
				Classifier classifier = classifierFor(lot);
				List<Transaction> current = replaced(lot, saveAll(moved(lot, classifier::reapply), List.of()));
				closing.knows(current, classifier);
				last.clear();
				last.addAll(current);
			});
			Set<Long> refreshed = new LinkedHashSet<>(ids(last));
			refreshed.addAll(classifyArrived(arrived, closing));
			List<Transaction> current = closing.current(refreshed);
			if (!current.isEmpty()) {
				refresh(current, closing.covers(current) ? closing.classifier : classifierFor(current));
			}
			return;
		}
		if (touched.isEmpty()) {
			return;
		}
		closing.knows(List.copyOf(touched), null);
		Set<Long> changed = classifyArrived(arrived, closing);
		Set<Long> refreshed = new LinkedHashSet<>(ids(touched));
		refreshed.addAll(changed);
		List<Transaction> current = closing.current(refreshed);
		for (List<Transaction> lot : lots(current, BATCH)) {
			refresh(lot, closing.covers(lot) ? closing.classifier : classifierFor(lot));
		}
	}

	/**
	 * Classifica as que chegaram: a devolução marcada junta com a saída que ela anula; as demais pendentes passam pelo
	 * cadastro. A saída de cada devolução é procurada só entre as de mesmo valor na mesma conta, todas numa procura
	 * ({@link TransactionRepository#findByFacts}). Tudo numa gravação só.
	 *
	 * @return os ids das transações que mudaram (as absorvidas não estão mais lá)
	 */
	private Set<Long> classifyArrived(Collection<Long> arrivedIds, Closing closing) {
		if (arrivedIds.isEmpty()) {
			return Set.of();
		}
		List<Transaction> arrived = closing.load(arrivedIds);
		Map<Long, Transaction> candidates = new LinkedHashMap<>();
		arrived.forEach(tx -> candidates.put(tx.id(), tx));
		// as saídas de todas as devoluções numa procura só (#565)
		List<TransactionRepository.FactLookup> lookups = new ArrayList<>();
		for (Transaction tx : arrived) {
			Optional<Entry> back = Classifier.theFact(tx)
				.filter(fact -> fact.channel() == Channel.REVERSAL && fact.amount().signum() > 0);
			if (back.isPresent() && tx.isPending()) {
				lookups.add(new TransactionRepository.FactLookup(back.get().account().id(), back.get().amount().negate(),
						back.get().postedOn()));
			}
		}
		if (!lookups.isEmpty()) {
			transactions.findByFacts(lookups).forEach(original -> candidates.putIfAbsent(original.id(), original));
		}
		Classifier classifier = closing.classifierFor(candidates.values());
		List<Transaction> moved = new ArrayList<>();
		Set<Long> joined = new LinkedHashSet<>();
		Set<Long> absorbed = new LinkedHashSet<>();
		for (RefundPair pair : RefundPairs.find(arrived, candidates.values(), classifier)) {
			moved.add(pair.joined(classifier.system(SystemAccount.SUSPENSE)));
			joined.add(pair.refund().id());
			joined.add(pair.original().id());
			absorbed.add(pair.original().id());
		}
		moved.addAll(moved(arrived.stream().filter(tx -> !joined.contains(tx.id())).toList(), classifier::apply));
		List<Transaction> saved = saveAll(moved, absorbed);
		closing.saved(saved, absorbed);
		return ids(saved);
	}

	/**
	 * O que o fim de uma alteração já leu: o estado atual das transações e o classificador que cobre as de
	 * {@code covered} (montado com as candidatas delas, decide para cada uma o mesmo que o cadastro inteiro).
	 */
	private final class Closing {

		private final Map<Long, Transaction> current = new LinkedHashMap<>();

		private final Set<Long> covered = new HashSet<>();

		private Classifier classifier;

		/** As transações lidas, já no estado atual, e o classificador que as cobre (nulo: ainda não montado). */
		void knows(List<Transaction> txs, Classifier covering) {
			current.clear();
			covered.clear();
			txs.forEach(tx -> current.put(tx.id(), tx));
			classifier = covering;
			if (covering != null) {
				covered.addAll(current.keySet());
			}
		}

		/**
		 * As transações destes ids, das já lidas; as que faltam, numa leitura só. Na ordem do
		 * {@link TransactionRepository#findByIds} (data e id).
		 */
		List<Transaction> load(Collection<Long> ids) {
			List<Long> missing = ids.stream().filter(id -> !current.containsKey(id)).toList();
			if (!missing.isEmpty()) {
				transactions.findByIds(missing).forEach(tx -> current.put(tx.id(), tx));
			}
			return current(ids).stream().sorted(Comparator.comparing(Transaction::date).thenComparing(Transaction::id)).toList();
		}

		/** As já lidas destes ids, no estado atual (as apagadas ficam de fora). */
		List<Transaction> current(Collection<Long> ids) {
			return ids.stream().map(current::get).filter(Objects::nonNull).toList();
		}

		boolean covers(Collection<Transaction> txs) {
			return classifier != null && txs.stream().allMatch(tx -> covered.contains(tx.id()));
		}

		/**
		 * O classificador destas transações: o que já cobre todas, ou um novo, montado com elas e com as já lidas que
		 * cabem num lote (para a resolução delas, depois, usar o mesmo).
		 */
		Classifier classifierFor(Collection<Transaction> txs) {
			if (covers(txs)) {
				return classifier;
			}
			Map<Long, Transaction> all = new LinkedHashMap<>();
			txs.forEach(tx -> all.put(tx.id(), tx));
			if (current.size() + all.size() <= BATCH) {
				current.values().forEach(tx -> all.putIfAbsent(tx.id(), tx));
			}
			classifier = Reclassifier.this.classifierFor(all.values());
			covered.clear();
			covered.addAll(all.keySet());
			all.values().forEach(tx -> current.putIfAbsent(tx.id(), tx));
			return classifier;
		}

		/** O que a classificação gravou (relido do banco) e as que ela apagou. */
		void saved(List<Transaction> saved, Collection<Long> deleted) {
			deleted.forEach(current::remove);
			saved.forEach(tx -> current.put(tx.id(), tx));
		}
	}

	/** O lote com as gravadas no lugar das que eram (pelo id). */
	private static List<Transaction> replaced(List<Transaction> lot, List<Transaction> saved) {
		if (saved.isEmpty()) {
			return lot;
		}
		Map<Long, Transaction> byId = new HashMap<>();
		saved.forEach(tx -> byId.put(tx.id(), tx));
		return lot.stream().map(tx -> byId.getOrDefault(tx.id(), tx)).toList();
	}

	private static <T> List<List<T>> lots(List<T> all, int size) {
		List<List<T>> lots = new ArrayList<>();
		for (int from = 0; from < all.size(); from += size) {
			lots.add(all.subList(from, Math.min(all.size(), from + size)));
		}
		return lots;
	}

	/** Grava a resolução das transações, se mudou (todas, com {@code ids} nulo), em lotes. */
	public void refreshResolutions(Collection<Long> ids) {
		refreshResolutions(ids, BATCH);
	}

	public void refreshResolutions(Collection<Long> ids, int batch) {
		if (ids == null) {
			inBatches(transactions::findBatch, batch, this::refresh);
			return;
		}
		for (List<Long> chunk : chunks(ids, batch)) {
			refresh(transactions.findByIds(chunk));
		}
	}

	/**
	 * Refaz a resolução das transações cujo favorecido tem o CNPJ ou cuja contraparte informa esse documento: a
	 * resposta da consulta passou a dar nome a elas (ADR-0046, item 3). O banco acha as candidatas
	 * ({@link ResolutionRepository#transactionsOfDocument}); o classificador decide.
	 */
	public void refreshResolutionsOfCnpj(String cnpj) {
		PayeeIdentifier document = PayeeIdentifier.document(cnpj);
		List<Long> owners = payees.findOwners(List.of(document)).stream().map(Payee::id).toList();
		for (List<Long> chunk : chunks(resolutions.transactionsOfDocument(document.value(), owners), BATCH)) {
			List<Transaction> lot = transactions.findByIds(chunk);
			Classifier classifier = classifierFor(lot);
			refresh(lot.stream()
				.filter(tx -> !tx.facts().isEmpty())
				.filter(tx -> classifier.payeeOf(tx).map(p -> p.identifiers().contains(document)).orElse(false)
						|| document.value().equals(PayeeIdentifier.normalizedDocument(
								tx.facts().getFirst().counterparty() == null ? null
										: tx.facts().getFirst().counterparty().document())))
				.toList(), classifier);
		}
	}

	private void refresh(List<Transaction> lot) {
		refresh(lot, lot.isEmpty() ? null : classifierFor(lot));
	}

	/** Grava a resolução de cada uma, se mudou: as gravadas lidas pelos ids do lote. */
	private void refresh(List<Transaction> lot, Classifier classifier) {
		if (lot.isEmpty()) {
			return;
		}
		Map<Long, Resolution> stored = resolutions.findByTransactions(lot.stream().map(Transaction::id).toList());
		for (Transaction tx : lot) {
			save(tx, classifier.resolve(tx), stored.get(tx.id()));
		}
	}

	private static List<List<Long>> chunks(Collection<Long> ids, int size) {
		if (size < 1) {
			throw new IllegalArgumentException("O lote tem ao menos uma transação");
		}
		List<Long> all = List.copyOf(new LinkedHashSet<>(ids));
		List<List<Long>> chunks = new ArrayList<>();
		for (int from = 0; from < all.size(); from += size) {
			chunks.add(all.subList(from, Math.min(all.size(), from + size)));
		}
		return chunks;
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
