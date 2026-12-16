package dev.financas.classification.domain.classifier;

import static dev.financas.classification.domain.CadastroComRegras.padrao;
import static dev.financas.classification.domain.Fatos.DIA;
import static dev.financas.classification.domain.Fatos.documento;
import static dev.financas.classification.domain.Fatos.fato;
import static dev.financas.classification.domain.Fatos.nome;
import static dev.financas.classification.domain.Fatos.pendente;
import static dev.financas.classification.domain.Fatos.pix;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.domain.rule.TextMatch.Op;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.domain.balance.OpeningBalance;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

class ClassifierTest {

	private final Plano plano = new Plano();

	private final Payee beltrano = new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), "Beltrano");

	/** A conta do Beltrano: a regra dele, sem direção, para Pessoas. */
	private final Rule beltranoPadrao = padrao(3L, plano.pessoas.id());

	private final Payee semPadrao = new Payee(3L, Set.of(PayeeIdentifier.name("BELTRANO AUGUSTO")), null);

	/** As regras dadas e, abaixo delas, a conta do Beltrano. */
	private List<Rule> comPadrao(Rule... rules) {
		List<Rule> all = new ArrayList<>(List.of(rules));
		all.add(beltranoPadrao);
		return all;
	}

	private Rule futebol(long id, int priority) {
		return Rule.exactly(3L, pix(plano.corrente, "-55.00", "Beltrano Augusto").facts().getFirst(), "Futebol",
				plano.esporte.id(), false).withId(id).withPriority(priority);
	}

	/** O cadastro como a aplicação o grava: a conta do favorecido é uma regra dele, nas {@code rules}. */
	private Classifier classifier(List<Payee> payees, List<Rule> rules) {
		return classifier(payees, rules, plano.contas());
	}

	private Classifier classifier(List<Payee> payees, List<Rule> rules, List<Account> contas) {
		return Classifier.of(new Payees(payees), rules, contas);
	}

	private Transaction out(String valor, String nome) {
		return pix(plano.corrente, "-" + valor, nome);
	}

	private Transaction in(String valor, String nome) {
		return pix(plano.corrente, valor, nome);
	}

	@Nested
	class CounterAccount {

		@Test
		void footballIsExactlyFiftyFiveAndTheBarbecueFallsBackToTheDefault() {
			Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));

			assertThat(c.decide(out("55.00", "Beltrano Augusto")))
				.contains(new Decision(plano.esporte, ClassificationSource.RULE, false, 1L));
			// churrasco: a regra não casa, fica a conta padrão
			assertThat(c.decide(out("120.00", "Beltrano Augusto")))
				.contains(new Decision(plano.pessoas, ClassificationSource.RULE, false, beltranoPadrao.id()));
			// 55 recebido (ele pagando de volta) não é o futebol: a conta padrão, como reembolso
			assertThat(c.decide(in("55.00", "Beltrano Augusto")))
				.contains(new Decision(plano.pessoas, ClassificationSource.RULE, false, beltranoPadrao.id()));
		}

		@Test
		void theRuleWithMoreConditionsWinsEvenWhenItIsLowerInTheManualOrder() {
			Rule loose = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.pessoas.id(), false));
			Rule specific = new Rule(2L, 2, true,
					Rule.Conditions.builder().payee(3L).direction(Direction.OUT).build(),
					new Rule.Actions(null, plano.hobbies.id(), false));
			Classifier c = classifier(List.of(semPadrao), List.of(loose, specific));

			assertThat(c.rules()).extracting(Rule::id).containsExactly(2L, 1L);
			assertThat(c.decide(out("30.00", "Beltrano Augusto")))
				.contains(new Decision(plano.hobbies, ClassificationSource.RULE, false, 2L));
			// a entrada não casa com a específica: cai na solta
			assertThat(c.decide(in("30.00", "Beltrano Augusto")))
				.contains(new Decision(plano.pessoas, ClassificationSource.RULE, false, 1L));
		}

		@Test
		void withTheSameNumberOfConditionsTheManualOrderBreaksTheTie() {
			Rule first = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).direction(Direction.OUT).build(),
					new Rule.Actions(null, plano.pessoas.id(), false));
			Rule second = new Rule(2L, 2, true,
					Rule.Conditions.builder().payee(3L).description(new TextMatch(Op.CONTAINS, "PIX")).build(),
					new Rule.Actions(null, plano.hobbies.id(), false));

			assertThat(classifier(List.of(beltrano), comPadrao(second, first)).decide(out("30.00", "Beltrano Augusto")))
				.contains(new Decision(plano.pessoas, ClassificationSource.RULE, false, 1L));
			assertThat(classifier(List.of(beltrano), comPadrao(first.withPriority(3), second))
				.decide(out("30.00", "Beltrano Augusto")))
				.contains(new Decision(plano.hobbies, ClassificationSource.RULE, false, 2L));
		}

		@Test
		void eachFieldComesFromTheFirstRuleThatDefinesIt() {
			Rule nameOnly = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).direction(Direction.OUT)
				.amount(new BigDecimal("50"), new BigDecimal("60")).build(), new Rule.Actions("Futebol", null, false));
			Rule accountOnly = new Rule(2L, 2, true, Rule.Conditions.builder().payee(3L).direction(Direction.OUT).build(),
					new Rule.Actions(null, plano.hobbies.id(), false));
			Classifier c = classifier(List.of(beltrano), comPadrao(accountOnly, nameOnly));

			Transaction futebol = out("55.00", "Beltrano Augusto");
			assertThat(c.resolve(futebol).name()).isEqualTo("Futebol");
			// a primeira não dá conta: vem a da segunda regra, não a padrão
			assertThat(c.decide(futebol)).contains(new Decision(plano.hobbies, ClassificationSource.RULE, false, 2L));
		}

		@Test
		void containsCatchesVariantsOfTheSameStoreAcrossPayees() {
			Rule aurora = new Rule(1L, 1, true,
					Rule.Conditions.builder().counterparty(new TextMatch(Op.CONTAINS, "AURORA")).build(),
					new Rule.Actions(null, plano.restaurantes.id(), false));
			Classifier c = classifier(List.of(), List.of(aurora));

			assertThat(c.decide(out("40.00", "AuroraVilanova")).map(Decision::account)).contains(plano.restaurantes);
			assertThat(c.decide(out("40.00", "Aurora Lagoa")).map(Decision::account)).contains(plano.restaurantes);
		}

		@Test
		void anArchivedAccountIsSkippedAndTheNextRuleApplies() {
			Rule first = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.restaurantes.id(), false));
			Rule second = new Rule(2L, 2, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.transporte.id(), false));
			List<Account> contas = new ArrayList<>(plano.contas());
			contas.replaceAll(conta -> conta.equals(plano.restaurantes) ? conta.archive() : conta);
			Classifier c = classifier(List.of(beltrano), comPadrao(first, second), contas);

			assertThat(c.decide(out("10.00", "Beltrano Augusto")).map(Decision::account)).contains(plano.transporte);
		}

		@Test
		void archivingKeepsWhatIsAlreadyInTheAccountButNewOnesSkipIt() {
			Rule restaurants = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.restaurantes.id(), false));
			Transaction before = classifier(List.of(beltrano), comPadrao(restaurants)).apply(out("10.00", "Beltrano Augusto"));
			List<Account> contas = new ArrayList<>(plano.contas());
			contas.replaceAll(conta -> conta.equals(plano.restaurantes) ? conta.archive() : conta);
			Classifier archived = classifier(List.of(beltrano), comPadrao(restaurants), contas);

			// o que já está na categoria continua no histórico
			assertThat(archived.apply(before)).isSameAs(before);
			// o que chega depois não vai para ela: cai na conta padrão do favorecido
			assertThat(archived.decide(out("20.00", "Beltrano Augusto")).map(Decision::account))
				.contains(plano.pessoas);
		}

		@Test
		void inAnArchivedAccountOnlyTheOtherDecisionsChange() {
			// achado pelo ClassificationPropertyTest no CI: a regra que marcava extraordinário sai, a
			// categoria (arquivada) fica a mesma e só o extraordinário muda
			Rule extraordinary = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.restaurantes.id(), true));
			Rule ordinary = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.restaurantes.id(), false));
			Transaction before = classifier(List.of(beltrano), comPadrao(extraordinary))
				.apply(out("10.00", "Beltrano Augusto"));
			List<Account> contas = new ArrayList<>(plano.contas());
			contas.replaceAll(conta -> conta.equals(plano.restaurantes) ? conta.archive() : conta);

			Transaction after = classifier(List.of(beltrano), comPadrao(ordinary), contas).apply(before);

			assertThat(after.counters()).singleElement()
				.satisfies(counter -> assertThat(counter.account().id()).isEqualTo(plano.restaurantes.id()));
			assertThat(after.extraordinary()).isFalse();
			assertThat(after.source()).isEqualTo(ClassificationSource.RULE);
		}

		@Test
		void theAccountOfTheFactItselfIsSkipped() {
			Rule toChecking = new Rule(1L, 1, true, Rule.Conditions.builder().direction(Direction.OUT).build(),
					new Rule.Actions(null, plano.corrente.id(), false));
			Classifier c = classifier(List.of(), List.of(toChecking));

			assertThat(c.decide(out("10.00", "Loja"))).isEmpty();
		}

		@Test
		void aDisabledRuleMatchesNothing() {
			Classifier c = classifier(List.of(), List.of(futebol(1, 1).withEnabled(false)));
			assertThat(c.decide(out("55.00", "Beltrano Augusto"))).isEmpty();
		}

		@Test
		void salaryByRangeDescriptionChannelAndDay() {
			Rule salario = new Rule(1L, 1, true, Rule.Conditions.builder()
				.description(new TextMatch(Op.IS, "TED CONTA SALARIO"))
				.channels(Set.of(Channel.TED))
				.amount(new BigDecimal("3500"), new BigDecimal("4500"))
				.days(1, 10)
				.build(), new Rule.Actions("Salário", plano.receitas.id(), false));
			Classifier c = classifier(List.of(), List.of(salario));

			Transaction tx = pendente(
					fato(plano.corrente, "4100.00", DIA, Channel.TED, "TED CONTA SALARIO", nome("JOAQUIM ALVES")));
			assertThat(c.decide(tx)).contains(new Decision(plano.receitas, ClassificationSource.RULE, false, 1L));
			assertThat(c.resolve(tx).name()).isEqualTo("Salário");
		}

		@Test
		void aPayeeFoundByDocumentGivesItsDefault() {
			Payee primor = new Payee(4L, Set.of(PayeeIdentifier.document("12345678000190")), "Primor");
			Classifier c = classifier(List.of(primor), List.of(padrao(4L, plano.restaurantes.id())));

			Transaction tx = pendente(fato(plano.corrente, "-87.40", DIA, Channel.DEBIT, "COMPRA",
					documento("PRIMOR SUPERMERCA", "12.345.678/0001-90")));
			assertThat(c.decide(tx).map(Decision::account)).contains(plano.restaurantes);
			assertThat(c.resolve(tx).payeeId()).isEqualTo(4L);
		}

		@Test
		void noRuleNoPayeeAnOutflowStaysPending() {
			assertThat(classifier(List.of(), List.of()).decide(out("10.00", "Loja"))).isEmpty();
		}
	}

	@Nested
	class Automatic {

		private final Payee eu = new Payee(5L, Set.of(PayeeIdentifier.name("JOAQUIM ALVES")), null);

		/** "Sou eu" é uma regra por direção para uma conta sua: a transferência vem da classe da conta. */
		private final Rule euSai = padrao(5L, Direction.OUT, plano.proprias.id());

		private final Rule euEntra = padrao(5L, Direction.IN, plano.proprias.id());

		@Test
		void outflowToARuleToAnOwnAccountIsATransfer() {
			Classifier c = classifier(List.of(eu), List.of(euSai, euEntra));

			assertThat(c.decide(out("500.00", "Joaquim Alves")))
				.contains(new Decision(plano.proprias, ClassificationSource.RULE, false, euSai.id()));
			assertThat(plano.proprias.isCategory()).isFalse();
		}

		@Test
		void outflowToARuleToATrackedAccountGoesToIt() {
			Rule paraPoupanca = padrao(5L, Direction.OUT, plano.poupanca.id());
			Classifier c = classifier(List.of(eu), List.of(paraPoupanca));

			assertThat(c.decide(out("500.00", "Joaquim Alves")))
				.contains(new Decision(plano.poupanca, ClassificationSource.RULE, false, paraPoupanca.id()));
		}

		@Test
		void aLooseRuleWithOneConditionNoLongerBeatsTheDirectionRule() {
			// mudança deliberada da especificidade (ADR-0036, item 1): a regra por direção tem 2 condições
			Rule loose = new Rule(1L, 1, true, Rule.Conditions.builder().direction(Direction.OUT).build(),
					new Rule.Actions(null, plano.restaurantes.id(), false));

			assertThat(classifier(List.of(eu), List.of(loose, euSai, euEntra)).decide(out("500.00", "Joaquim Alves")))
				.map(Decision::account)
				.contains(plano.proprias);
		}

		@Test
		void inflowFromARuleToAnOwnAccountIsTheTransferOfTheOtherRule() {
			assertThat(classifier(List.of(eu), List.of(euSai, euEntra)).decide(in("500.00", "Joaquim Alves")))
				.contains(new Decision(plano.proprias, ClassificationSource.RULE, false, euEntra.id()));
		}

		@Test
		void aRuleWithoutDirectionToAnOwnAccountIsATransferInBothDirections() {
			Rule semDirecao = padrao(5L, plano.poupanca.id());
			Classifier c = classifier(List.of(eu), List.of(semDirecao));

			assertThat(c.decide(out("500.00", "Joaquim Alves")).map(Decision::account)).contains(plano.poupanca);
			assertThat(c.decide(in("500.00", "Joaquim Alves")).map(Decision::account)).contains(plano.poupanca);
		}

		@Test
		void inflowWhoseRuleAccountIsGoneIsNotIncomeOfTheRule() {
			List<Account> contas = new ArrayList<>(plano.contas());
			contas.replaceAll(conta -> conta.equals(plano.poupanca) ? conta.archive() : conta);

			assertThat(classifier(List.of(eu), List.of(padrao(5L, Direction.OUT, plano.poupanca.id()),
					padrao(5L, Direction.IN, plano.poupanca.id())), contas)
				.decide(in("500.00", "Joaquim Alves"))
				.map(Decision::source)).contains(ClassificationSource.AUTO);
		}

		@Test
		void inflowWithoutARuleIsIncomeAndAYieldIsYield() {
			Classifier c = classifier(List.of(), List.of());

			assertThat(c.decide(in("40.00", "Fulano de Tal")))
				.contains(new Decision(plano.receitas, ClassificationSource.AUTO, false, null));
			Transaction rendimento = pendente(fato(plano.corrente, "0.57", DIA, Channel.YIELD, "REMUNERACAO", null));
			assertThat(c.decide(rendimento))
				.contains(new Decision(plano.rendimentos, ClassificationSource.AUTO, false, null));
		}

		@Test
		void aRuleBeatsTheAutomaticIncome() {
			Rule reembolso = new Rule(1L, 1, true, Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "FULANO"))
				.build(), new Rule.Actions(null, plano.restaurantes.id(), false));

			assertThat(classifier(List.of(), List.of(reembolso)).decide(in("40.00", "Fulano")).map(Decision::account))
				.contains(plano.restaurantes);
		}

		@Test
		void aPaymentIntoTheCardIsNotIncome() {
			assertThat(classifier(List.of(), List.of()).decide(pix(plano.cartao, "300.00", "Santander"))).isEmpty();
		}

		@Test
		void aReversalWithoutItsPairIsNotIncome() {
			Transaction devolvido = pendente(
					fato(plano.corrente, "22.57", DIA, Channel.REVERSAL, "PIX DEVOLVIDO", nome("Loja")));
			assertThat(classifier(List.of(), List.of()).decide(devolvido)).isEmpty();
		}

		@Test
		void extraordinaryComesFromAMatchingRule() {
			Rule bateria = new Rule(1L, 1, true, Rule.Conditions.builder().amount(new BigDecimal("3000"), null).build(),
					new Rule.Actions(null, null, true));
			Rule hobbies = new Rule(2L, 2, true, Rule.Conditions.builder().direction(Direction.OUT).build(),
					new Rule.Actions(null, plano.hobbies.id(), false));

			assertThat(classifier(List.of(), List.of(bateria, hobbies)).decide(out("3200.00", "Loja de Música")))
				.contains(new Decision(plano.hobbies, ClassificationSource.RULE, true, 2L));
		}
	}

	@Nested
	class FollowedRule {

		@Test
		void aClassifiedTransactionFollowsTheFirstRuleThatGivesTheAccountItIsIn() {
			Transaction jogo = classifier(List.of(beltrano), comPadrao(futebol(1, 1))).apply(out("55.00", "Beltrano Augusto"));
			Rule toHobbies = new Rule(1L, 1, true, futebol(1, 1).when(), new Rule.Actions("Futebol", plano.hobbies.id(), false));
			Rule toSport = new Rule(2L, 2, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.esporte.id(), false));

			assertThat(classifier(List.of(beltrano), comPadrao(futebol(1, 1))).resolve(jogo).accountRuleId()).isEqualTo(1L);
			// a regra mudou de conta depois: a transação ficou e não a segue mais
			assertThat(classifier(List.of(beltrano), comPadrao(toHobbies)).resolve(jogo).accountRuleId()).isNull();
			assertThat(classifier(List.of(beltrano), comPadrao(toHobbies, toSport)).resolve(jogo).accountRuleId())
				.isEqualTo(2L);
		}

		@Test
		void aPendingOrManualTransactionShowsTheFirstRuleThatGivesAnAccount() {
			Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));

			assertThat(c.resolve(out("55.00", "Beltrano Augusto")).accountRuleId()).isEqualTo(1L);
			assertThat(c.resolve(out("55.00", "Beltrano Augusto").classify(plano.hobbies, ClassificationSource.MANUAL))
				.accountRuleId()).isEqualTo(1L);
		}
	}

	@Nested
	class Name {

		@Test
		void fromTheTitleThenTheRuleThenTheNicknameThenTheReportedName() {
			Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));

			assertThat(c.resolve(out("55.00", "Beltrano Augusto").withTitle("Pelada")))
				.extracting(Resolution::name, Resolution::nameSource)
				.containsExactly("Pelada", NameSource.MANUAL);
			assertThat(c.resolve(out("55.00", "Beltrano Augusto")))
				.extracting(Resolution::name, Resolution::nameSource)
				.containsExactly("Futebol", NameSource.RULE);
			assertThat(c.resolve(out("120.00", "Beltrano Augusto")))
				.extracting(Resolution::name, Resolution::nameSource)
				.containsExactly("Beltrano", NameSource.NICKNAME);
			assertThat(c.resolve(out("120.00", "Loja do Zé")))
				.extracting(Resolution::name, Resolution::nameSource)
				.containsExactly("Loja do Zé", NameSource.REPORTED);
		}

		@Test
		void aPayeeWithoutNicknameIsNamedByItsCompanyAndSoIsTheTransaction() {
			Payee loja = new Payee(4L,
					Set.of(PayeeIdentifier.document("12345678000195"), PayeeIdentifier.name("CAFE GRAO")), null);
			Classifier c = Classifier.of(new Payees(List.of(loja)), List.of(), plano.contas(),
					java.util.Map.of("12345678000195", "Cafeteria Grão Dourado"));

			assertThat(c.resolve(out("12.00", "CAFE GRAO")))
				.extracting(Resolution::payeeName, Resolution::payeeNameSource, Resolution::name,
						Resolution::nameSource)
				.containsExactly("Cafeteria Grão Dourado", PayeeNameSource.COMPANY, "Cafeteria Grão Dourado",
						NameSource.NICKNAME);
		}

		@Test
		void aReportedNameInUppercaseIsShownInTitleCaseAndAnyOtherNameStaysAsWritten() {
			Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));

			assertThat(c.resolve(out("120.00", "PADARIA DO ZE")))
				.extracting(Resolution::name, Resolution::payeeName, Resolution::nameSource)
				.containsExactly("Padaria do Ze", "Padaria do Ze", NameSource.REPORTED);
			assertThat(c.resolve(out("120.00", "iFood")))
				.extracting(Resolution::name, Resolution::payeeName)
				.containsExactly("iFood", "iFood");
			assertThat(c.resolve(out("120.00", "LOJA DO ZE").withTitle("MEU NOME EM CAIXA ALTA")).name())
				.isEqualTo("MEU NOME EM CAIXA ALTA");
			assertThat(c.resolve(out("55.00", "BELTRANO AUGUSTO")).name()).isEqualTo("Futebol");
			assertThat(c.resolve(out("120.00", "BELTRANO AUGUSTO")))
				.extracting(Resolution::name, Resolution::payeeName)
				.containsExactly("Beltrano", "Beltrano");
		}

		@Test
		void withoutACounterpartyTheDescriptionIsTheName() {
			Transaction tarifa = pendente(fato(plano.corrente, "-12.00", DIA, Channel.FEE, "TARIFA MENSAL", null));
			assertThat(classifier(List.of(), List.of()).resolve(tarifa))
				.extracting(Resolution::name, Resolution::payeeName, Resolution::nameSource)
				.containsExactly("Tarifa Mensal", null, NameSource.REPORTED);
		}

		@Test
		void resolutionHasThePayeeAndTheRuleOfEachField() {
			Rule extra = new Rule(2L, 2, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, null, true));
			Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1), extra));

			Resolution resolution = c.resolve(out("55.00", "Beltrano Augusto"));

			assertThat(resolution).isEqualTo(new Resolution(3L, "Beltrano", PayeeNameSource.NICKNAME, "Futebol", NameSource.RULE, 1L, 1L, 2L,
					"BELTRANO AUGUSTO"));
		}

		@Test
		void withoutAPayeeTheIdentityIsTheKeyOfTheReportedName() {
			Classifier c = classifier(List.of(beltrano), comPadrao());
			Transaction padaria = out("120.00", "Padaria do Zé*");

			Resolution resolution = c.resolve(padaria);

			assertThat(resolution.counterpartyKey()).isEqualTo("PADARIA DO ZE");
			assertThat(resolution.identity()).isEqualTo("key:PADARIA DO ZE").isEqualTo(c.identityOf(padaria));
		}

		@Test
		void withAPayeeTheKeyStaysTheReportedNameAndTheIdentityIsThePayee() {
			Classifier c = classifier(List.of(beltrano), comPadrao());
			Transaction tx = out("120.00", "Beltrano  Augusto");

			Resolution resolution = c.resolve(tx);

			assertThat(resolution.counterpartyKey()).isEqualTo("BELTRANO AUGUSTO");
			assertThat(resolution.identity()).isEqualTo("payee:3").isEqualTo(c.identityOf(tx));
		}

		@Test
		void withoutAReportedNameThereIsNoKeyNorIdentity() {
			Classifier c = classifier(List.of(beltrano), comPadrao());
			Transaction tarifa = pendente(fato(plano.corrente, "-12.00", DIA, Channel.FEE, "TARIFA MENSAL", null));
			Transaction soDocumento = pendente(fato(plano.corrente, "-12.00", DIA, Channel.PIX, "PIX",
					documento(null, "12.345.678/0001-90")));

			assertThat(c.resolve(tarifa).counterpartyKey()).isNull();
			assertThat(c.resolve(tarifa).identity()).isNull();
			assertThat(c.identityOf(tarifa)).isNull();
			assertThat(c.resolve(soDocumento).counterpartyKey()).isNull();
			assertThat(c.resolve(soDocumento).identity()).isNull();
			assertThat(c.identityOf(soDocumento)).isNull();
		}

		@Test
		void theAccountRuleIsResolvedEvenForAManualClassification() {
			Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));
			Transaction manual = out("55.00", "Beltrano Augusto").classify(plano.hobbies, ClassificationSource.MANUAL);

			assertThat(c.resolve(manual).accountRuleId()).isEqualTo(1L);
			assertThat(c.followedRule(manual).map(Rule::id)).contains(1L);
		}

		@Test
		void theFollowedRuleIsTheAccountOneThenTheNameOneThenTheExtraordinaryOne() {
			Rule extra = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, null, true));
			Rule naming = new Rule(2L, 2, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions("Futebol", null, false));
			Rule account = new Rule(3L, 3, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, plano.hobbies.id(), false));
			Transaction tx = out("55.00", "Beltrano Augusto");

			assertThat(classifier(List.of(semPadrao), List.of(extra, naming, account)).followedRule(tx)
				.map(Rule::id)).contains(3L);
			assertThat(classifier(List.of(semPadrao), List.of(extra, naming)).followedRule(tx).map(Rule::id))
				.contains(2L);
			assertThat(classifier(List.of(semPadrao), List.of(extra)).followedRule(tx).map(Rule::id)).contains(1L);
			assertThat(classifier(List.of(semPadrao), List.of()).followedRule(tx)).isEmpty();
		}

		@Test
		void aRuleWithoutAnAccountIsNotTheOneFollowedWhenAnotherNamesTheTransaction() {
			Rule extra = new Rule(1L, 1, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions(null, null, true));
			Rule naming = new Rule(2L, 2, true, Rule.Conditions.builder().payee(3L).build(),
					new Rule.Actions("Futebol", null, false));
			Transaction tx = out("55.00", "Beltrano Augusto");

			// só a regra que nomeia entra no segundo critério; a extraordinária fica para o terceiro
			assertThat(classifier(List.of(semPadrao), List.of(extra, naming)).followedRule(tx).map(Rule::id))
				.contains(2L);
		}
	}

	@Nested
	class Apply {

		private final Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));

		@Test
		void aPendingTransactionGetsTheDecision() {
			Transaction tx = c.apply(out("55.00", "Beltrano Augusto"));

			assertThat(tx.isPending()).isFalse();
			assertThat(tx.source()).isEqualTo(ClassificationSource.RULE);
			assertThat(tx.counters()).singleElement().satisfies(e -> assertThat(e.account().id()).isEqualTo(plano.esporte.id()));
		}

		@Test
		void whatDoesNotChangeIsTheSameInstance() {
			Transaction once = c.apply(out("55.00", "Beltrano Augusto"));
			assertThat(c.apply(once)).isSameAs(once);

			Transaction pending = out("10.00", "Loja");
			assertThat(c.apply(pending)).isSameAs(pending);
		}

		@Test
		void aRuleClassificationThatLostItsReasonGoesBackToPending() {
			Transaction followed = c.apply(out("55.00", "Beltrano Augusto"));

			Transaction tx = classifier(List.of(), List.of()).apply(followed);

			assertThat(tx.isPending()).isTrue();
			assertThat(tx.source()).isNull();
		}

		@Test
		void aClassificationFromTheTransferRuleGoesWhenTheRuleGoes() {
			Payee eu = new Payee(5L, Set.of(PayeeIdentifier.name("JOAQUIM ALVES")), null);
			Transaction transfer = classifier(List.of(eu), List.of(padrao(5L, Direction.OUT, plano.proprias.id())))
				.apply(out("500.00", "Joaquim Alves"));
			assertThat(transfer.source()).isEqualTo(ClassificationSource.RULE);

			assertThat(classifier(List.of(eu), List.of()).apply(transfer).isPending()).isTrue();
		}

		@Test
		void aChangeInTheCadastroReachesOnlyThePending() {
			Transaction followed = c.apply(out("55.00", "Beltrano Augusto"));
			Transaction pending = out("55.00", "Beltrano Augusto");
			Classifier without = classifier(List.of(), List.of());

			assertThat(without.reapply(followed)).isSameAs(followed);
			assertThat(c.reapply(pending).source()).isEqualTo(ClassificationSource.RULE);
		}

		@Test
		void manualIsNeverTouched() {
			Transaction manual = out("55.00", "Beltrano Augusto").classify(plano.hobbies, ClassificationSource.MANUAL);
			assertThat(c.apply(manual)).isSameAs(manual);
		}

		@Test
		void aJoinedTransactionIsNeverTouched() {
			Transaction joined = out("22.57", "Loja").join(in("22.57", "Loja"), ClassificationSource.AUTO);
			assertThat(c.apply(joined)).isSameAs(joined);
		}

		@Test
		void theOpeningBalanceIsNeverTouched() {
			Account conta = plano.corrente;
			Transaction opening = OpeningBalance
				.forAnchor(conta, new BalanceAssertion(conta.id(), DIA, new BigDecimal("1234.56"), null), List.of(),
						plano.saldoInicial)
				.orElseThrow();

			assertThat(c.apply(opening)).isSameAs(opening);
		}
	}

	@Test
	void theClassifierSwapsTheRulesAndThePayeesKeepingTheRest() {
		Rule rule = futebol(1, 1);
		Classifier c = classifier(List.of(semPadrao), List.of(rule));
		Rule other = futebol(2, 2);
		Payees noPayees = new Payees(List.of());

		assertThat(c.rules()).containsExactly(rule);
		assertThat(c.payees().all()).containsExactly(semPadrao);
		assertThat(c.rule(1L)).contains(rule);
		assertThat(c.rule(2L)).isEmpty();
		assertThat(c.rule(null)).isEmpty();

		Classifier withOther = c.withRules(List.of(other));
		assertThat(withOther.rules()).containsExactly(other);
		assertThat(withOther.payees().all()).containsExactly(semPadrao);
		assertThat(withOther.account(plano.esporte.id())).contains(plano.esporte);

		Classifier withoutPayees = c.withPayees(noPayees);
		assertThat(withoutPayees.payees().all()).isEmpty();
		assertThat(withoutPayees.rules()).containsExactly(rule);
		assertThat(c.system(dev.financas.ledger.domain.account.SystemAccount.SUSPENSE).id())
			.isEqualTo(plano.aClassificar.id());
	}

	@Test
	void groupKeyFollowsTheNamingRuleThenThePayeeThenTheName() {
		Classifier c = classifier(List.of(beltrano), comPadrao(futebol(1, 1)));

		assertThat(c.groupKeyOf(out("55.00", "Beltrano Augusto"))).isEqualTo("rule:1");
		assertThat(c.groupKeyOf(out("120.00", "Beltrano Augusto"))).isEqualTo("payee:3");
		assertThat(c.groupKeyOf(out("120.00", "Zamp S.A."))).isEqualTo("key:ZAMP S A");
		assertThat(c.groupKeyOf(pendente(fato(plano.corrente, "-1.00", DIA, Channel.FEE, "TARIFA", null)))).isNull();
	}

	@Test
	void aPaymentIntermediaryHasItsDefaultAndARuleOnlyByItsName() {
		Payee marketplace = new Payee(9L, Set.of(PayeeIdentifier.name("PIX MARKETPLACE")), null);
		Rule byName = new Rule(1L, 1, true,
				Rule.Conditions.builder().counterparty(new TextMatch(Op.IS, "Pix Marketplace")).build(),
				new Rule.Actions(null, plano.restaurantes.id(), false));

		assertThat(classifier(List.of(marketplace), List.of(padrao(9L, plano.hobbies.id()))).decide(out("30.00", "PIX Marketplace"))
			.map(Decision::account)).contains(plano.hobbies);
		assertThat(classifier(List.of(), List.of(byName)).decide(out("30.00", "PIX Marketplace"))
			.map(Decision::account)).contains(plano.restaurantes);
	}

	/** Se alguma regra do favorecido manda para a própria conta. */
	@Nested
	class RulesToOwnAccount {

		@Test
		void hasRuleToOwnAccountLooksAtTheAccountOfTheRules() {
			Classifier c = classifier(List.of(semPadrao, new Payee(5L, Set.of(PayeeIdentifier.name("JOAQUIM ALVES")), null)),
					List.of(padrao(3L, plano.pessoas.id()), padrao(5L, Direction.OUT, plano.poupanca.id())));

			assertThat(c.hasRuleToOwnAccount(3L)).isFalse();
			assertThat(c.hasRuleToOwnAccount(5L)).isTrue();
			assertThat(c.hasRuleToOwnAccount(9L)).isFalse();
		}
	}
}
