package dev.financas.classification.application.guess;

import java.util.ArrayList;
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
		return guesses(txs, this.tallies.classified());
	}

	/**
	 * Os palpites de uma transação, classificada ou não; vazio sem base. A classificada não conta a si mesma: sai do
	 * grupo dela, como a pendente, que nunca entra (a categoria de hoje não é base para corrigi-la). Só o número cai;
	 * a data da mais recente do grupo, que desempata, fica a do banco.
	 *
	 * @throws java.util.NoSuchElementException se a transação não existe
	 */
	@Transactional(readOnly = true)
	public List<CategoryGuesses.Guess> forTransaction(long id) {
		Transaction tx = transactions.findExisting(id);
		List<CategoryGuesses.Tally> own = CategoryGuesses.tallies(List.of(tx));
		List<CategoryGuesses.Tally> others = new ArrayList<>();
		for (CategoryGuesses.Tally tally : this.tallies.classified()) {
			int left = tally.count()
					- own.stream().filter(mine -> sameGroup(tally, mine)).mapToInt(CategoryGuesses.Tally::count).sum();
			if (left > 0) {
				others.add(left == tally.count() ? tally
						: new CategoryGuesses.Tally(tally.counterparty(), tally.direction(), tally.accountId(), left,
								tally.latest()));
			}
		}
		return guesses(List.of(tx), others).forTransaction(tx);
	}

	private static boolean sameGroup(CategoryGuesses.Tally a, CategoryGuesses.Tally b) {
		return Objects.equals(a.counterparty(), b.counterparty()) && a.direction() == b.direction()
				&& a.accountId() == b.accountId();
	}

	private CategoryGuesses guesses(List<Transaction> txs, List<CategoryGuesses.Tally> tallies) {
		Set<Long> accountIds = tallies.stream().map(CategoryGuesses.Tally::accountId).collect(Collectors.toSet());
		Classifier classifier = reclassifier.classifierFor(txs, new Also(Set.of(), accountIds, Set.of()),
				tallies.stream().map(CategoryGuesses.Tally::counterparty).filter(Objects::nonNull).distinct().toList());
		return CategoryGuesses.of(classifier, tallies,
				companyNames.activityClasses(Candidates.cnpjs(classifier.payees().all(), List.of())));
	}
}
