package dev.financas.classification.domain.classifier;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import dev.financas.classification.domain.CadastroComRegras;
import dev.financas.classification.domain.Fatos;
import dev.financas.classification.domain.Plano;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O classificador sob demanda (#558, etapa 1; ADR-0052, item 6): montado só com as candidatas que o filtro devolve
 * para um conjunto de transações, ele decide o mesmo que o montado com o cadastro inteiro, para cada uma delas.
 */
class CandidatesPropertyTest {

	private static final Plano PLANO = new Plano();

	private static final List<String> NAMES = List.of("Beltrano Augusto", "Primor Supermerca", "AuroraVilanova",
			"Pix Marketplace", "Joaquim Alves", "Uber do Brasil");

	private static final List<String> DOCUMENTS = List.of("12.345.678/0001-90", "98765432000110", "123.456.789-09");

	private static final List<String> DESCRIPTIONS = List.of("PIX ENVIADO", "COMPRA CARTAO", "TED RECEBIDA");

	private static final List<Channel> CHANNELS = List.of(Channel.values());

	private static final List<Account> TRACKED = List.of(PLANO.corrente, PLANO.poupanca, PLANO.cartao);

	/** Contas que uma regra pode dar ou que uma transação já tem (inclusive uma conta sua e uma arquivada). */
	private static final List<Account> TARGETS = List.of(PLANO.esporte, PLANO.pessoas, PLANO.restaurantes,
			PLANO.receitas, PLANO.poupanca, PLANO.corrente, PLANO.hobbies);

	private static final Map<String, String> COMPANIES = Map.of("12345678000190", "Primor Supermercados",
			"98765432000110", "Aurora Vila Nova");

	record Tx(int account, long cents, Channel channel, int name, int documentAndDescription, int day, int state,
			int target) {

		int document() {
			return documentAndDescription / DESCRIPTIONS.size();
		}

		int description() {
			return documentAndDescription % DESCRIPTIONS.size();
		}
	}

	record Cadastro(List<Payee> payees, List<Rule> rules, boolean archiveHobbies) {

		List<Account> accounts() {
			List<Account> accounts = new ArrayList<>(PLANO.contas());
			if (archiveHobbies) {
				accounts.replaceAll(a -> a.equals(PLANO.hobbies) ? a.archive() : a);
			}
			return accounts;
		}

		Classifier full() {
			return Classifier.of(new Payees(payees), rules, accounts(), COMPANIES);
		}

		Classifier forThese(List<Transaction> txs) {
			return Candidates.of(txs, new Payees(payees), rules, accounts(), COMPANIES);
		}
	}

	@Provide
	Arbitrary<List<Transaction>> transactions() {
		Arbitrary<Tx> tx = Combinators
			.combine(Arbitraries.integers().between(0, TRACKED.size() - 1),
					Arbitraries.longs().between(-20_000, 20_000).filter(c -> c != 0), Arbitraries.of(Channel.class),
					Arbitraries.integers().between(0, NAMES.size()),
					Arbitraries.integers().between(0, (DOCUMENTS.size() + 1) * DESCRIPTIONS.size() - 1),
					Arbitraries.integers().between(1, 28),
					Arbitraries.integers().between(0, 3), Arbitraries.integers().between(0, TARGETS.size() - 1))
			.as(Tx::new);
		return tx.map(CandidatesPropertyTest::toTransaction).list().ofMaxSize(12);
	}

	private static Transaction toTransaction(Tx t) {
		Account account = TRACKED.get(t.account());
		String name = t.name() == NAMES.size() ? null : NAMES.get(t.name());
		String document = t.document() == DOCUMENTS.size() ? null : DOCUMENTS.get(t.document());
		ReportedCounterparty counterparty = name == null && document == null ? null
				: new ReportedCounterparty(name, document, null, null);
		Transaction tx = Fatos.pendente(Fatos.fato(account, BigDecimal.valueOf(t.cents(), 2).toPlainString(),
				Fatos.DIA.withDayOfMonth(t.day()), t.channel(), DESCRIPTIONS.get(t.description()), counterparty));
		Account target = TARGETS.get(t.target());
		if (Objects.equals(target.id(), account.id()) || t.state() == 0) {
			return tx;
		}
		ClassificationSource source = switch (t.state()) {
			case 1 -> ClassificationSource.MANUAL;
			case 2 -> ClassificationSource.RULE;
			default -> ClassificationSource.AUTO;
		};
		return tx.classify(target, source);
	}

	@Provide
	Arbitrary<Cadastro> cadastros() {
		Arbitrary<Payee> payee = Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size() - 1),
					Arbitraries.integers().between(0, DOCUMENTS.size()), Arbitraries.integers().between(0, 1))
			.as((name, document, kind) -> {
				Set<PayeeIdentifier> identifiers = document == DOCUMENTS.size()
						? Set.of(PayeeIdentifier.name(NAMES.get(name)))
						: Set.of(PayeeIdentifier.name(NAMES.get(name)), PayeeIdentifier.document(DOCUMENTS.get(document)));
				return new Payee((long) name + 1, identifiers, kind == 1 ? "Apelido " + name : null);
			});
		Arbitrary<Rule> padrao = Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size() - 1), Arbitraries.integers().between(0, 2),
					Arbitraries.integers().between(0, TARGETS.size() - 1))
			.as((name, direction, target) -> CadastroComRegras.padrao((long) name + 1,
					direction == 0 ? null : direction == 1 ? Direction.OUT : Direction.IN, TARGETS.get(target).id()));
		Arbitrary<Rule.Conditions> condition = Combinators
			.combine(Arbitraries.integers().between(0, 12), Arbitraries.integers().between(0, NAMES.size() - 1),
					Arbitraries.longs().between(0, 20_000), Arbitraries.integers().between(1, 28))
			.as((kind, n, cents, day) -> {
				Rule.Conditions.Builder when = Rule.Conditions.builder();
				String name = NAMES.get(n);
				switch (kind) {
					case 0 -> when.payee((long) n + 1);
					case 1 -> when.counterparty(new TextMatch(TextMatch.Op.CONTAINS, name.substring(2, 6)));
					case 2 -> when.counterparty(new TextMatch(TextMatch.Op.STARTS_WITH, name.substring(0, 5)));
					case 3 -> when.counterparty(new TextMatch(TextMatch.Op.IS, name));
					case 4 -> when.description(new TextMatch(TextMatch.Op.CONTAINS, DESCRIPTIONS.get(n % 3).substring(0, 4)));
					case 5 -> when.direction(n % 2 == 0 ? Direction.IN : Direction.OUT);
					case 6 -> when.amount(BigDecimal.valueOf(cents, 2), null);
					case 7 -> when.amount(null, BigDecimal.valueOf(cents, 2));
					case 8 -> when.days(day, null);
					case 9 -> when.days(null, day);
					case 10 -> when.channels(Set.of(CHANNELS.get(n % CHANNELS.size())));
					case 11 -> when.document(DOCUMENTS.get(n % DOCUMENTS.size()));
					default -> when.account(TRACKED.get(n % TRACKED.size()).id());
				}
				return when.build();
			});
		Arbitrary<Rule> rule = Combinators
			.combine(condition, condition.injectNull(0.5), Arbitraries.integers().between(-1, TARGETS.size() - 1),
					Arbitraries.of(true, false), Arbitraries.integers().between(0, 4))
			.as((first, second, target, extraordinary, enabled) -> {
				Rule.Conditions when = second == null ? first : merge(first, second);
				Long account = target < 0 ? null : TARGETS.get(target).id();
				String title = target < 0 && !extraordinary ? "Nome " + target : null;
				return new Rule(null, 0, enabled != 0, when, new Rule.Actions(title, account, extraordinary));
			});
		return Combinators
			.combine(payee.list().ofMaxSize(4).uniqueElements(Payee::id), rule.list().ofMaxSize(8),
					padrao.list().ofMaxSize(4).uniqueElements(Rule::id), Arbitraries.of(true, false))
			.as((payees, rules, padroes, archive) -> {
				List<Rule> withIds = new ArrayList<>();
				for (int i = 0; i < rules.size(); i++) {
					withIds.add(rules.get(i).withId((long) i + 1).withPriority(i + 1));
				}
				withIds.addAll(padroes);
				return new Cadastro(uniqueIdentifiers(payees), withIds, archive);
			});
	}

	/** Um identificador é de um favorecido só: o documento repetido fica com o primeiro. */
	private static List<Payee> uniqueIdentifiers(List<Payee> payees) {
		List<Payee> result = new ArrayList<>();
		java.util.Set<PayeeIdentifier> taken = new java.util.HashSet<>();
		for (Payee payee : payees) {
			Set<PayeeIdentifier> own = new java.util.TreeSet<>(payee.identifiers());
			own.removeIf(taken::contains);
			taken.addAll(own);
			result.add(new Payee(payee.id(), own, payee.nickname()));
		}
		return result;
	}

	/** As condições das duas, a primeira valendo onde as duas dizem algo. */
	private static Rule.Conditions merge(Rule.Conditions a, Rule.Conditions b) {
		Integer dayMin = a.dayMin() != null ? a.dayMin() : b.dayMin();
		Integer dayMax = a.dayMax() != null ? a.dayMax() : b.dayMax();
		if (dayMin != null && dayMax != null && dayMin > dayMax) {
			dayMax = null;
		}
		BigDecimal amountMin = a.amountMin() != null ? a.amountMin() : b.amountMin();
		BigDecimal amountMax = a.amountMax() != null ? a.amountMax() : b.amountMax();
		if (amountMin != null && amountMax != null && amountMin.compareTo(amountMax) > 0) {
			amountMax = null;
		}
		return new Rule.Conditions(a.payeeId() != null ? a.payeeId() : b.payeeId(),
				a.counterparty() != null ? a.counterparty() : b.counterparty(),
				a.description() != null ? a.description() : b.description(),
				!a.channels().isEmpty() ? a.channels() : b.channels(), a.direction() != null ? a.direction() : b.direction(),
				amountMin, amountMax, dayMin, dayMax, a.accountId() != null ? a.accountId() : b.accountId(),
				a.document() != null ? a.document() : b.document());
	}

	@Property(tries = 500)
	void theCandidatesDecideTheSameAsTheWholeCadastro(@ForAll("transactions") List<Transaction> txs,
			@ForAll("cadastros") Cadastro cadastro) {
		Classifier full = cadastro.full();
		Classifier partial = cadastro.forThese(txs);
		for (Transaction tx : txs) {
			assertThat(partial.payeeOf(tx)).isEqualTo(full.payeeOf(tx));
			assertThat(partial.matching(tx)).isEqualTo(full.matching(tx));
			assertThat(partial.apply(tx)).isEqualTo(full.apply(tx));
			assertThat(partial.reapply(tx)).isEqualTo(full.reapply(tx));
			assertThat(partial.resolve(tx)).isEqualTo(full.resolve(tx));
			assertThat(partial.decide(tx)).isEqualTo(full.decide(tx));
			assertThat(partial.followedRule(tx)).isEqualTo(full.followedRule(tx));
			assertThat(partial.groupKeyOf(tx)).isEqualTo(full.groupKeyOf(tx));
			assertThat(partial.payeeNameOf(tx)).isEqualTo(full.payeeNameOf(tx));
			full.payeeOf(tx)
				.ifPresent(payee -> assertThat(partial.hasRuleToOwnAccount(payee.id()))
					.isEqualTo(full.hasRuleToOwnAccount(payee.id())));
			for (Transaction other : txs) {
				for (Entry entry : other.entries()) {
					assertThat(partial.canCounter(entry.account().id(), tx))
						.isEqualTo(full.canCounter(entry.account().id(), tx));
				}
			}
		}
	}

	@Property(tries = 300)
	void theCandidatesAreASubsetThatKeepsEveryRuleThatMatches(@ForAll("transactions") List<Transaction> txs,
			@ForAll("cadastros") Cadastro cadastro) {
		Classifier full = cadastro.full();
		Classifier partial = cadastro.forThese(txs);
		assertThat(cadastro.rules()).containsAll(partial.rules());
		for (Transaction tx : txs) {
			assertThat(partial.rules()).containsAll(full.matching(tx));
		}
	}
}
