package dev.financas.classification.application.guess;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.tally.TallyRepository;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.guess.CategoryGuesses;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O palpite de categoria ({@link CategoryGuesses}, até {@value CategoryGuesses#MAX}, só com base): o da fila da revisão
 * e o de uma transação qualquer, para a folha de correção do celular (#627, etapa 2). O palpite é o mesmo nos dois.
 */
@Component
public class GuessesUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final TallyRepository tallies;

	private final CompanyNames companyNames;

	public GuessesUseCase(TransactionRepository transactions, Reclassifier reclassifier, TallyRepository tallies,
			CompanyNames companyNames) {
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.tallies = tallies;
		this.companyNames = companyNames;
	}

	/**
	 * O palpite para estas transações (#558, etapa 3): o histórico inteiro, agregado no banco ({@link TallyRepository}),
	 * e o classificador delas, das contrapartes dos grupos e das contas deles.
	 */
	public CategoryGuesses forTransactions(List<Transaction> txs) {
		List<CategoryGuesses.Tally> tallies = this.tallies.classified();
		Set<Long> accountIds = tallies.stream().map(CategoryGuesses.Tally::accountId).collect(Collectors.toSet());
		Classifier classifier = reclassifier.classifierFor(txs, new Also(Set.of(), accountIds, Set.of()),
				tallies.stream().map(CategoryGuesses.Tally::counterparty).filter(Objects::nonNull).distinct().toList());
		return CategoryGuesses.of(classifier, tallies,
				companyNames.activityClasses(Candidates.cnpjs(classifier.payees().all(), List.of())));
	}

	/**
	 * Os palpites de uma transação, classificada ou não; vazio sem base.
	 *
	 * @throws java.util.NoSuchElementException se a transação não existe
	 */
	@Transactional(readOnly = true)
	public List<CategoryGuesses.Guess> forTransaction(long id) {
		Transaction tx = transactions.findExisting(id);
		return forTransactions(List.of(tx)).forTransaction(tx);
	}
}
