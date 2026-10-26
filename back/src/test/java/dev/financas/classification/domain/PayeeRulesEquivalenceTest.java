package dev.financas.classification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Decision;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Mesmo resultado antes e depois de a categoria padrão e o "sou eu" virarem regras (ADR-0036, item 10): a
 * conta e o fora da rotina que o {@link Classifier} dá são os do classificador de antes (reescrito aqui como
 * referência), com a ordem antiga das regras. Fora disso só as diferenças deliberadas, listadas na própria
 * propriedade:
 *
 * <ul>
 * <li>a entrada de quem é "sou eu" agora é a transferência da segunda regra (antes ficava pendente); com a
 * conta dele sem servir, cai no passo automático;</li>
 * <li>a origem de quem é "sou eu" passa de {@code AUTO} para {@code RULE}.</li>
 * </ul>
 *
 * As regras do usuário têm todas duas condições: a ordem por especificidade (ADR-0036, item 1) coincide com
 * a antiga, e o que a mudança de ordem faz com uma regra solta fica no {@code ClassifierTest}.
 */
class PayeeRulesEquivalenceTest {

	private static final Plano PLANO = new Plano();

	private static final List<String> NAMES = List.of("Beltrano Augusto", "Joaquim Alves", "Primor Supermerca",
			"Sem Cadastro");

	/** Contas que o favorecido pode ter como padrão ou como "sou eu" (inclusive a do próprio fato). */
	private static final List<Account> TARGETS = List.of(PLANO.esporte, PLANO.pessoas, PLANO.restaurantes,
			PLANO.poupanca, PLANO.corrente);

	record Tx(int account, long cents, Channel channel, int name) {
	}

	record Setup(List<Payee> payees, List<Rule> rules) {
	}

	@Provide
	Arbitrary<Setup> setups() {
		Arbitrary<List<Payee>> payees = Arbitraries.integers()
			.between(0, 4)
			.list()
			.ofSize(3)
			.flatMap(kinds -> Arbitraries.integers()
				.between(-1, TARGETS.size() - 1)
				.list()
				.ofSize(3)
				.map(targets -> payeesOf(kinds, targets)));
		Arbitrary<Rule> rule = Combinators
			.combine(Arbitraries.integers().between(0, 2), Arbitraries.of(Direction.values()),
					Arbitraries.integers().between(0, 3), Arbitraries.integers().between(0, TARGETS.size()))
			.as(PayeeRulesEquivalenceTest::ruleOf);
		return Combinators.combine(payees, rule.list().ofMaxSize(4)).as((list, rules) -> {
			List<Rule> numbered = new ArrayList<>();
			for (int i = 0; i < rules.size(); i++) {
				numbered.add(rules.get(i).withId(i + 1L).withPriority(i + 1));
			}
			return new Setup(list, numbered);
		});
	}

	/** 0 nada, 1 categoria padrão, 2 "sou eu" sem conta, 3 "sou eu" com conta, 4 conta sua como padrão. */
	private static List<Payee> payeesOf(List<Integer> kinds, List<Integer> targets) {
		List<Payee> payees = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			Payee base = new Payee(i + 1L, Set.of(PayeeIdentifier.name(NAMES.get(i).toUpperCase(java.util.Locale.ROOT))),
					null, null, false);
			Account target = targets.get(i) < 0 ? null : TARGETS.get(targets.get(i));
			Payee payee = switch (kinds.get(i)) {
				case 1 -> target == null || target.klass() == AccountClass.ASSET ? base : base.withDefaultAccount(target);
				case 2 -> base.markSelf(null);
				case 3 -> target != null && target.klass() == AccountClass.ASSET ? base.markSelf(target) : base.markSelf(null);
				case 4 -> target != null && target.klass() == AccountClass.ASSET ? base.withDefaultAccount(target) : base;
				default -> base;
			};
			payees.add(payee);
		}
		return payees;
	}

	private static Rule ruleOf(int kind, Direction direction, int word, int target) {
		Rule.Conditions.Builder conditions = Rule.Conditions.builder().direction(direction);
		switch (kind) {
			case 0 -> conditions.description(new TextMatch(TextMatch.Op.CONTAINS, "PIX"));
			case 1 -> conditions.channels(Set.of(Channel.PIX, Channel.TED));
			default -> conditions.amount(java.math.BigDecimal.valueOf(100L * word), null);
		}
		Long account = target == TARGETS.size() ? null : TARGETS.get(target).id();
		Rule.Actions actions = account == null ? new Rule.Actions(null, null, true) : new Rule.Actions("Nome", account, word == 3);
		return Rule.of(conditions.build(), actions);
	}

	@Provide
	Arbitrary<List<Tx>> transactions() {
		return Combinators
			.combine(Arbitraries.integers().between(0, 1), Arbitraries.longs().between(-50_000, 50_000).filter(c -> c != 0),
					Arbitraries.of(Channel.PIX, Channel.TED, Channel.YIELD, Channel.REVERSAL, Channel.BOLETO),
					Arbitraries.integers().between(0, NAMES.size() - 1))
			.as(Tx::new)
			.list()
			.ofMinSize(1)
			.ofMaxSize(12);
	}

	private static Transaction build(Tx tx) {
		Account account = tx.account() == 0 ? PLANO.corrente : PLANO.poupanca;
		String value = new java.math.BigDecimal(tx.cents()).movePointLeft(2).toPlainString();
		Entry fact = Fatos.fato(account, value, Fatos.DIA, tx.channel(), "PIX", Fatos.nome(NAMES.get(tx.name())));
		return Fatos.pendente(fact);
	}

	/** O classificador de antes: a categoria padrão e o "sou eu" lidos do favorecido, a ordem pela prioridade. */
	private static Optional<Decision> before(Classifier userRules, Transaction tx, Payee payee) {
		Entry fact = Classifier.theFact(tx).orElseThrow();
		List<Rule> matching = userRules.matching(tx)
			.stream()
			.sorted(Comparator.comparingInt(Rule::priority))
			.toList();
		boolean extraordinary = matching.stream().anyMatch(rule -> rule.then().extraordinary());
		for (Rule rule : matching) {
			if (userRules.canCounter(rule.then().counterAccountId(), tx)) {
				return Optional.of(new Decision(userRules.account(rule.then().counterAccountId()).orElseThrow(),
						ClassificationSource.RULE, extraordinary, rule.id()));
			}
		}
		Direction direction = Direction.of(fact);
		if (payee != null && payee.self()) {
			if (direction != Direction.OUT) {
				return Optional.empty();
			}
			Long own = payee.defaultAccountId();
			if (own == null) {
				return Optional.of(new Decision(userRules.system(SystemAccount.OWN_UNTRACKED), ClassificationSource.AUTO,
						extraordinary, null));
			}
			return userRules.canCounter(own, tx)
					? Optional.of(new Decision(userRules.account(own).orElseThrow(), ClassificationSource.AUTO, extraordinary,
							null))
					: Optional.empty();
		}
		if (payee != null && payee.defaultAccountId() != null && userRules.canCounter(payee.defaultAccountId(), tx)) {
			return Optional.of(new Decision(userRules.account(payee.defaultAccountId()).orElseThrow(),
					ClassificationSource.RULE, extraordinary, null));
		}
		if (direction == Direction.IN && fact.account().klass() == AccountClass.ASSET && fact.channel() != Channel.REVERSAL) {
			return Optional.of(new Decision(
					userRules.system(fact.channel() == Channel.YIELD ? SystemAccount.YIELD : SystemAccount.INCOME),
					ClassificationSource.AUTO, extraordinary, null));
		}
		return Optional.empty();
	}

	@Property
	void theRulesDecideWhatTheDefaultAndSelfDecidedBefore(@ForAll("setups") Setup setup,
			@ForAll("transactions") List<Tx> txs) {
		Classifier userRules = Classifier.of(new Payees(setup.payees()), setup.rules(), PLANO.contas());
		Classifier now = CadastroComRegras.classifier(PLANO, setup.payees(), setup.rules());
		for (Tx spec : txs) {
			Transaction tx = build(spec);
			Payee payee = userRules.payeeOf(tx).orElse(null);
			Optional<Decision> old = before(userRules, tx, payee);
			Optional<Decision> decided = now.decide(tx);
			boolean selfInflow = payee != null && payee.self() && Direction.of(Classifier.theFact(tx).orElseThrow()) == Direction.IN;
			if (selfInflow && old.isEmpty()) {
				// diferença deliberada: a entrada de "sou eu" é a transferência da segunda regra (se a conta serve;
				// senão segue o passo automático, como a categoria padrão sem conta utilizável)
				long target = payee.defaultAccountId() == null ? PLANO.proprias.id() : payee.defaultAccountId();
				if (now.canCounter(target, tx)) {
					assertThat(decided.map(d -> d.account().id())).as("entrada de sou eu").contains(target);
				}
				continue;
			}
			assertThat(decided.map(Decision::account)).as("conta").isEqualTo(old.map(Decision::account));
			assertThat(decided.map(Decision::extraordinary)).as("fora da rotina").isEqualTo(old.map(Decision::extraordinary));
			if (payee != null && payee.self() && old.isPresent()) {
				assertThat(decided.map(Decision::source)).contains(ClassificationSource.RULE);
			}
		}
	}
}
