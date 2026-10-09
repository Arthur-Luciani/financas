package dev.financas.classification.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.application.resolution.ResolutionRepository;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.RefundPair;
import dev.financas.classification.domain.classifier.RefundPairs;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Aplica o cadastro (favorecidos, regras e o automático) às transações, gravando pelos repositórios
 * que anotam no histórico: quem chama tem de estar num lote. Também grava a resolução de cada
 * transação, que é derivada e fica fora do histórico.
 */
@Component
public class Reclassifier {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final PayeeRepository payees;

	private final RuleRepository rules;

	private final ResolutionRepository resolutions;

	public Reclassifier(TransactionRepository transactions, AccountRepository accounts, PayeeRepository payees,
			RuleRepository rules, ResolutionRepository resolutions) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.payees = payees;
		this.rules = rules;
		this.resolutions = resolutions;
	}

	/** O retrato do cadastro agora. */
	public Classifier classifier() {
		return Classifier.of(payees.payees(), rules.findAll(), accounts.findAll());
	}

	/**
	 * Reaplica o cadastro em todas as transações que o seguem (pendentes, {@code RULE} e
	 * {@code AUTO}); a que perde o motivo volta a pendente.
	 *
	 * @return os ids das transações que mudaram
	 */
	public Set<Long> reapply() {
		Classifier classifier = classifier();
		Set<Long> changed = new HashSet<>();
		for (Transaction tx : transactions.findAll()) {
			Transaction next = classifier.apply(tx);
			if (next != tx) {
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
		Classifier classifier = classifier();
		List<Transaction> all = transactions.findAll();
		List<Transaction> arrived = all.stream().filter(tx -> arrivedIds.contains(tx.id())).toList();
		Set<Long> changed = new HashSet<>();
		Set<Long> joined = new HashSet<>();
		for (RefundPair pair : RefundPairs.find(arrived, all, classifier)) {
			Transaction reversal = pair.joined(accounts.findSystem(SystemAccount.SUSPENSE));
			transactions.saveAll(List.of(reversal), List.of(pair.original().id()));
			changed.add(reversal.id());
			joined.add(pair.refund().id());
		}
		for (Transaction tx : arrived) {
			if (joined.contains(tx.id())) {
				continue;
			}
			Transaction next = classifier.apply(tx);
			if (next != tx) {
				changed.add(transactions.save(next).id());
			}
		}
		return changed;
	}

	/** Grava a resolução das transações, se mudou (todas, com {@code ids} nulo). */
	public void refreshResolutions(Collection<Long> ids) {
		Classifier classifier = classifier();
		Map<Long, Resolution> stored = resolutions.findAll();
		List<Transaction> targets = ids == null ? transactions.findAll() : byIds(ids);
		for (Transaction tx : targets) {
			Resolution resolution = classifier.resolve(tx);
			if (!resolution.equals(stored.get(tx.id()))) {
				resolutions.save(tx.id(), resolution);
			}
		}
	}

	/** Grava a resolução de quem ainda não tem (a subida, para as transações de antes da V4). */
	public void fillMissingResolutions() {
		Map<Long, Resolution> stored = resolutions.findAll();
		Classifier classifier = classifier();
		for (Transaction tx : transactions.findAll()) {
			if (!stored.containsKey(tx.id())) {
				resolutions.save(tx.id(), classifier.resolve(tx));
			}
		}
	}

	/** A resolução gravada da transação; calculada na hora se ainda não há. */
	public Resolution resolutionOf(Transaction tx) {
		Optional<Resolution> stored = resolutions.find(tx.id());
		return stored.orElseGet(() -> classifier().resolve(tx));
	}

	private List<Transaction> byIds(Collection<Long> ids) {
		List<Transaction> found = new ArrayList<>();
		for (long id : ids) {
			transactions.findById(id).ifPresent(found::add);
		}
		return found;
	}
}
