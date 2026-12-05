package dev.financas.classification.domain.guess;

import static dev.financas.classification.domain.CadastroComRegras.padrao;
import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.pendente;
import static dev.financas.classification.domain.Fatos.pessoa;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.CadastroComRegras;
import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.guess.CategoryGuesses.Basis;
import dev.financas.classification.domain.guess.CategoryGuesses.Guess;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

class CategoryGuessesTest {

	private final Plano plano = new Plano();

	private Classifier classifier(Payee... payees) {
		return CadastroComRegras.classifier(plano, List.of(payees), List.of());
	}

	private Classifier classifier(List<Payee> payees, Rule... padroes) {
		return CadastroComRegras.classifier(plano, payees, List.of(padroes));
	}

	private Transaction manual(String valor, String nome, Account conta) {
		return pix(plano.corrente, valor, nome).classify(conta, ClassificationSource.MANUAL);
	}

	private Transaction manual(String valor, String nome, Account conta, int dia) {
		return pix(plano.corrente, valor, nome, DIA.withDayOfMonth(dia)).classify(conta, ClassificationSource.MANUAL);
	}

	private static List<Guess> guesses(Transaction tx, Classifier classifier, Transaction... others) {
		List<Transaction> all = new ArrayList<>(List.of(others));
		all.add(tx);
		return CategoryGuesses.of(classifier, CategoryGuesses.tallies(all)).forTransaction(tx);
	}

	@Test
	void withoutHistoryNorSimilarNamesThereIsNoGuess() {
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");

		assertThat(guesses(pending, classifier(), manual("-10.00", "Posto Avenida", plano.transporte))).isEmpty();
	}

	@Test
	void thePayeeHistoryComesFirstMostUsedFirstWithHowManyOfHowMany() {
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");

		List<Guess> found = guesses(pending, classifier(), manual("-10.00", "PADARIA SOL", plano.restaurantes),
				manual("-11.00", "Padaria Sol", plano.hobbies), manual("-12.00", "Padaria  Sol", plano.restaurantes));

		assertThat(found).containsExactly(new Guess(plano.restaurantes.id(), Basis.PAYEE, 2, 3, List.of()),
				new Guess(plano.hobbies.id(), Basis.PAYEE, 1, 3, List.of()));
	}

	@Test
	void aTieGoesToTheMostRecent() {
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");

		List<Guess> found = guesses(pending, classifier(), manual("-10.00", "Padaria Sol", plano.restaurantes, 3),
				manual("-11.00", "Padaria Sol", plano.hobbies, 4));

		assertThat(found).extracting(Guess::accountId).containsExactly(plano.hobbies.id(), plano.restaurantes.id());
	}

	@Test
	void aRegisteredPayeeGroupsItsOtherNames() {
		Payee sol = new Payee(1L, Set.of(PayeeIdentifier.name("PADARIA SOL"), PayeeIdentifier.name("PAD SOL CENTRO")),
				"Padaria Sol");
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");

		List<Guess> found = guesses(pending, classifier(sol), manual("-10.00", "PAD SOL CENTRO", plano.restaurantes));

		assertThat(found).containsExactly(new Guess(plano.restaurantes.id(), Basis.PAYEE, 1, 1, List.of()));
	}

	@Test
	void onlyTheSameDirectionCounts() {
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");

		assertThat(guesses(pending, classifier(), manual("30.00", "Padaria Sol", plano.receitas))).isEmpty();
	}

	@Test
	void pendingAndSplitTransactionsDoNotCount() {
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");
		Transaction otherPending = pix(plano.corrente, "-20.00", "Padaria Sol");
		Transaction split = pix(plano.corrente, "-40.00", "Padaria Sol")
			.split(List.of(new Allocation(plano.restaurantes, new BigDecimal("20.00")),
					new Allocation(plano.hobbies, new BigDecimal("20.00"))), ClassificationSource.MANUAL);

		assertThat(guesses(pending, classifier(), otherPending, split)).isEmpty();
	}

	@Test
	void anArchivedAccountIsNotAGuess() {
		Account velha = plano.hobbies.archive();
		Classifier classifier = Classifier.of(Payees.none(), List.of(),
				plano.contas().stream().map(conta -> conta.id().equals(velha.id()) ? velha : conta).toList());
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");

		List<Guess> found = guesses(pending, classifier, manual("-10.00", "Padaria Sol", plano.hobbies),
				manual("-11.00", "Padaria Sol", plano.restaurantes));

		assertThat(found).extracting(Guess::accountId).containsExactly(plano.restaurantes.id());
	}

	@Test
	void similarNamesVoteWithTheirMostUsedAccountAndCountPayees() {
		Transaction pending = pix(plano.corrente, "-30.00", "Farmacia Sao Joao");

		List<Guess> found = guesses(pending, classifier(), manual("-10.00", "FARMACIA POPULAR", plano.esporte),
				manual("-11.00", "FARMACIA POPULAR", plano.esporte), manual("-12.00", "FARMACIA POPULAR", plano.hobbies),
				manual("-13.00", "FARMACIA DO BAIRRO", plano.esporte), manual("-14.00", "FARM CENTRAL", plano.hobbies),
				manual("-15.00", "Farmaciamix", plano.transporte));

		assertThat(found).containsExactly(
				new Guess(plano.esporte.id(), Basis.SIMILAR, 2, 3, List.of("Farmacia do Bairro", "Farmacia Popular")),
				new Guess(plano.transporte.id(), Basis.SIMILAR, 1, 3, List.of("Farmaciamix")));
	}

	@Test
	void thePayeeComesBeforeSimilarNamesWithoutRepeatingAnAccountAndAtMostThree() {
		Transaction pending = pix(plano.corrente, "-30.00", "Farmacia Sao Joao");

		List<Guess> found = guesses(pending, classifier(), manual("-10.00", "Farmacia Sao Joao", plano.esporte, 6),
				manual("-11.00", "Farmacia Sao Joao", plano.hobbies, 4), manual("-12.00", "FARMACIA POPULAR", plano.esporte),
				manual("-13.00", "FARMACIA DO BAIRRO", plano.transporte),
				manual("-14.00", "FARMACIA CENTRAL", plano.restaurantes),
				manual("-15.00", "FARMACIA CENTRAL", plano.restaurantes));

		assertThat(found).extracting(Guess::accountId, Guess::basis)
			.containsExactly(tuple(plano.esporte.id(), Basis.PAYEE), tuple(plano.hobbies.id(), Basis.PAYEE),
					tuple(plano.restaurantes.id(), Basis.SIMILAR));
	}

	@Test
	void aPersonHasNoSimilarNamesAndAPayeeWithARuleToAnOwnAccountDoesNotVote() {
		Transaction toPerson = pendente(
				fato(plano.corrente, "-50.00", DIA, Channel.PIX, "PIX ENVIADO", pessoa("Beltrano Augusto")));
		Transaction other = pendente(
				fato(plano.corrente, "-50.00", DIA, Channel.PIX, "PIX ENVIADO", pessoa("Beltrano Souza")))
			.classify(plano.pessoas, ClassificationSource.MANUAL);
		assertThat(guesses(toPerson, classifier(), other)).isEmpty();

		Payee eu = new Payee(1L, Set.of(PayeeIdentifier.name("JOAQUIM SILVA LTDA")), null);
		Transaction pending = pix(plano.corrente, "-30.00", "Joaquim Silveira Ltda");
		assertThat(guesses(pending, classifier(List.of(eu), padrao(1L, plano.proprias.id())),
				manual("-10.00", "Joaquim Silva Ltda", plano.poupanca)))
			.isEmpty();
	}

	@Test
	void aPayeeIsAPersonIfAnyOfItsTransactionsSaysSoWhateverTheOrder() {
		Payee beltrano = new Payee(1L, Set.of(PayeeIdentifier.name("BELTRANO SERVICOS")), null);
		Transaction pending = pix(plano.corrente, "-30.00", "Beltrano Servicos Gerais");
		Transaction company = manual("-10.00", "BELTRANO SERVICOS", plano.esporte);
		Transaction person = pendente(
				fato(plano.corrente, "-12.00", DIA, Channel.PIX, "PIX ENVIADO", pessoa("Beltrano Servicos")))
			.classify(plano.esporte, ClassificationSource.MANUAL);

		assertThat(guesses(pending, classifier(beltrano), company, person)).isEmpty();
		assertThat(guesses(pending, classifier(beltrano), person, company)).isEmpty();
	}

	@Test
	void aPersonStillGetsItsOwnHistory() {
		Transaction toPerson = pendente(
				fato(plano.corrente, "-50.00", DIA, Channel.PIX, "PIX ENVIADO", pessoa("Beltrano Augusto")));
		Transaction before = pendente(
				fato(plano.corrente, "-55.00", DIA, Channel.PIX, "PIX ENVIADO", pessoa("Beltrano Augusto")))
			.classify(plano.pessoas, ClassificationSource.MANUAL);

		assertThat(guesses(toPerson, classifier(), before))
			.containsExactly(new Guess(plano.pessoas.id(), Basis.PAYEE, 1, 1, List.of()));
	}

	@Test
	void appClassifiedTransactionsAlsoCount() {
		Transaction pending = pix(plano.corrente, "-30.00", "Padaria Sol");
		Transaction byDefault = pix(plano.corrente, "-10.00", "Padaria Sol").classify(plano.restaurantes,
				ClassificationSource.AUTO);

		assertThat(guesses(pending, classifier(), byDefault)).extracting(Guess::accountId)
			.containsExactly(plano.restaurantes.id());
	}

	@Test
	void osGruposContamPorContraparteDirecaoEContaNaOrdemDaPrimeira() {
		Transaction maisNova = manual("-12.00", "PADARIA", plano.restaurantes, 20);
		Transaction maisVelha = manual("-10.00", "PADARIA", plano.restaurantes, 5);
		Transaction outraConta = manual("-11.00", "PADARIA", plano.hobbies, 10);
		Transaction entrada = manual("10.00", "PADARIA", plano.restaurantes, 3);
		Transaction pendente = pix(plano.corrente, "-9.00", "PADARIA");

		List<CategoryGuesses.Tally> grupos = CategoryGuesses.tallies(List.of(maisNova, maisVelha, outraConta, entrada, pendente));

		assertThat(grupos).extracting(CategoryGuesses.Tally::accountId, CategoryGuesses.Tally::count,
				CategoryGuesses.Tally::latest)
			.containsExactly(tuple(plano.restaurantes.id(), 1, DIA.withDayOfMonth(3)),
					tuple(plano.restaurantes.id(), 2, DIA.withDayOfMonth(20)),
					tuple(plano.hobbies.id(), 1, DIA.withDayOfMonth(10)));
		assertThat(grupos.get(1).counterparty()).isEqualTo(maisVelha.facts().getFirst().counterparty());
	}

	@Test
	void osGruposDeixamDeForaAPendenteEADeDuasContrapartidas() {
		Transaction pendente = pix(plano.corrente, "-9.00", "PADARIA");
		Transaction dividida = pix(plano.corrente, "-20.00", "PADARIA")
			.split(List.of(new Allocation(plano.restaurantes, new BigDecimal("12.00")),
					new Allocation(plano.hobbies, new BigDecimal("8.00"))), ClassificationSource.MANUAL);

		assertThat(CategoryGuesses.tallies(List.of(pendente, dividida))).isEmpty();
	}

	private static Payee ramo(long id, String nome, String cnpj) {
		return new Payee(id, Set.of(PayeeIdentifier.name(nome), PayeeIdentifier.document(cnpj)), nome);
	}

	private List<Guess> ramo(Transaction tx, Classifier classifier, Map<String, String> classes, Transaction... others) {
		List<Transaction> all = new ArrayList<>(List.of(others));
		all.add(tx);
		return CategoryGuesses.of(classifier, CategoryGuesses.tallies(all), classes).forTransaction(tx);
	}

	private static final Map<String, String> CLASSES = Map.of("11111111000101", "56112", "22222222000102", "56112",
			"33333333000103", "47717", "44444444000104", "56112", "55555555000105", "56112");

	@Test
	void sameActivityClassVotesAndCountsPayees() {
		Classifier classifier = classifier(ramo(1L, "LANCHE UM", "11111111000101"), ramo(2L, "BAR DOIS", "22222222000102"),
				ramo(3L, "CAFE NOVO", "44444444000104"));
		Transaction pending = pix(plano.corrente, "-30.00", "CAFE NOVO");

		List<Guess> found = ramo(pending, classifier, CLASSES, manual("-10.00", "LANCHE UM", plano.restaurantes),
				manual("-11.00", "BAR DOIS", plano.restaurantes));

		assertThat(found)
			.containsExactly(new Guess(plano.restaurantes.id(), Basis.ACTIVITY, 2, 2, List.of("Bar Dois", "Lanche Um")));
	}

	@Test
	void otherClassesDoNotVote() {
		Classifier classifier = classifier(ramo(1L, "FARMACIA UM", "33333333000103"), ramo(2L, "CAFE NOVO", "44444444000104"));
		Transaction pending = pix(plano.corrente, "-30.00", "CAFE NOVO");

		assertThat(ramo(pending, classifier, CLASSES, manual("-10.00", "FARMACIA UM", plano.esporte))).isEmpty();
	}

	@Test
	void sameActivityTiesGoToTheMostTransactionsEvenWithTheHigherAccountId() {
		Classifier classifier = classifier(ramo(1L, "LANCHE UM", "11111111000101"), ramo(2L, "BAR DOIS", "22222222000102"),
				ramo(3L, "CAFE NOVO", "44444444000104"));
		Transaction pending = pix(plano.corrente, "-30.00", "CAFE NOVO");
		assertThat(plano.restaurantes.id()).isLessThan(plano.hobbies.id());

		List<Guess> found = ramo(pending, classifier, CLASSES, manual("-10.00", "LANCHE UM", plano.hobbies, 3),
				manual("-11.00", "LANCHE UM", plano.hobbies, 4), manual("-12.00", "BAR DOIS", plano.restaurantes, 5));

		assertThat(found).extracting(Guess::accountId, Guess::count)
			.containsExactly(tuple(plano.hobbies.id(), 1), tuple(plano.restaurantes.id(), 1));
	}

	@Test
	void sameActivityTiesInPayeesAndTransactionsGoToTheLowestAccountId() {
		Classifier classifier = classifier(ramo(1L, "LANCHE UM", "11111111000101"), ramo(2L, "BAR DOIS", "22222222000102"),
				ramo(3L, "CAFE NOVO", "44444444000104"));
		Transaction pending = pix(plano.corrente, "-30.00", "CAFE NOVO");
		assertThat(plano.restaurantes.id()).isLessThan(plano.hobbies.id());

		List<Guess> found = ramo(pending, classifier, CLASSES, manual("-10.00", "LANCHE UM", plano.hobbies, 3),
				manual("-11.00", "BAR DOIS", plano.restaurantes, 5));

		assertThat(found).extracting(Guess::accountId).containsExactly(plano.restaurantes.id(), plano.hobbies.id());
	}

	@Test
	void theOrderIsPayeeThenActivityThenSimilarNameWithoutRepeatingAnAccount() {
		Classifier classifier = classifier(ramo(1L, "FARMACIA SAO JOAO", "11111111000101"),
				ramo(2L, "DROGARIA", "22222222000102"));
		Transaction pending = pix(plano.corrente, "-30.00", "Farmacia Sao Joao");

		List<Guess> found = ramo(pending, classifier, CLASSES, manual("-10.00", "Farmacia Sao Joao", plano.esporte),
				manual("-11.00", "DROGARIA", plano.hobbies), manual("-12.00", "Farmacia Popular", plano.esporte),
				manual("-13.00", "Farmacia Central", plano.restaurantes));

		assertThat(found).extracting(Guess::accountId, Guess::basis)
			.containsExactly(tuple(plano.esporte.id(), Basis.PAYEE), tuple(plano.hobbies.id(), Basis.ACTIVITY),
					tuple(plano.restaurantes.id(), Basis.SIMILAR));
	}

	@Test
	void withoutACnpjOrARegistryThereIsNoActivityGuessNorVote() {
		Classifier classifier = classifier(ramo(1L, "LANCHE UM", "11111111000101"),
				new Payee(2L, Set.of(PayeeIdentifier.name("BAR SEM CNPJ")), "Bar sem CNPJ"),
				ramo(3L, "CAFE NOVO", "44444444000104"), ramo(4L, "OUTRO", "99999999000199"));
		Transaction semCnpj = pix(plano.corrente, "-30.00", "BAR SEM CNPJ");
		Transaction semRegistro = pix(plano.corrente, "-30.00", "OUTRO");
		Transaction comRegistro = pix(plano.corrente, "-30.00", "CAFE NOVO");
		Transaction[] outras = { manual("-10.00", "LANCHE UM", plano.restaurantes),
				manual("-11.00", "BAR SEM CNPJ", plano.hobbies) };

		assertThat(ramo(semCnpj, classifier, CLASSES, outras)).extracting(Guess::basis).containsOnly(Basis.PAYEE);
		assertThat(ramo(semRegistro, classifier, CLASSES, outras)).isEmpty();
		assertThat(ramo(comRegistro, classifier, CLASSES, outras)).extracting(Guess::accountId)
			.containsExactly(plano.restaurantes.id());
	}

	@Test
	void theOwnPayeeAPersonAndARuleToAnOwnAccountDoNotVoteForTheActivity() {
		Classifier classifier = classifier(ramo(1L, "CAFE NOVO", "44444444000104"), ramo(2L, "LANCHE UM", "11111111000101"));
		Transaction pending = pix(plano.corrente, "-30.00", "CAFE NOVO");

		// só o próprio favorecido tem histórico: palpite do favorecido, nunca do ramo
		assertThat(ramo(pending, classifier, CLASSES, manual("-10.00", "CAFE NOVO", plano.hobbies))).extracting(Guess::basis)
			.containsOnly(Basis.PAYEE);
		// pessoa não vota
		Transaction person = pendente(fato(plano.corrente, "-10.00", DIA, Channel.PIX, "PIX ENVIADO", pessoa("LANCHE UM")))
			.classify(plano.restaurantes, ClassificationSource.MANUAL);
		assertThat(ramo(pending, classifier, CLASSES, person)).isEmpty();
	}

	@Test
	void aVoterWithARuleToAnOwnAccountOrWithoutARegistryDoesNotVoteForTheActivity() {
		Transaction pending = pix(plano.corrente, "-30.00", "CAFE NOVO");
		Payee cafe = ramo(1L, "CAFE NOVO", "44444444000104");

		Classifier withRule = classifier(List.of(cafe, ramo(2L, "LANCHE UM", "11111111000101")),
				padrao(2L, plano.proprias.id()));
		assertThat(ramo(pending, withRule, CLASSES, manual("-10.00", "LANCHE UM", plano.poupanca))).isEmpty();

		Classifier withoutRegistry = classifier(cafe, ramo(3L, "BAR TRES", "77777777000177"));
		assertThat(ramo(pending, withoutRegistry, CLASSES, manual("-10.00", "BAR TRES", plano.restaurantes))).isEmpty();
	}
}
