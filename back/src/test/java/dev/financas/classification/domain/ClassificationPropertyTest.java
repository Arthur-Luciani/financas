package dev.financas.classification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Invariantes da classificação (ADR-0015, item 3), com cadastros e transações aleatórios:
 * reaplicar é idempotente, nunca toca o que o usuário escolheu, o resultado só depende do cadastro
 * de agora (não do caminho; salvo o que já estava numa categoria que foi arquivada, que fica) e toda
 * transação continua somando zero.
 */
class ClassificationPropertyTest {

	private static final Plano PLANO = new Plano();

	private static final List<String> NAMES = List.of("Beltrano Augusto", "Primor Supermerca", "AuroraVilanova",
			"Pix Marketplace", "Joaquim Alves", "Uber do Brasil");

	private static final List<Channel> CHANNELS = List.of(Channel.values());

	private static final List<Account> TRACKED = List.of(PLANO.corrente, PLANO.poupanca, PLANO.cartao);

	/** Contas que uma regra ou um favorecido podem dar (inclusive uma conta sua e uma arquivável). */
	private static final List<Account> TARGETS = List.of(PLANO.esporte, PLANO.pessoas, PLANO.restaurantes,
			PLANO.receitas, PLANO.poupanca, PLANO.corrente);

	record Tx(int account, long cents, Channel channel, int name, int day, boolean manual, int manualTarget) {
	}

	record Cadastro(List<Payee> payees, List<Rule> rules, boolean archiveRestaurants) {

		Classifier classifier() {
			List<Account> accounts = new ArrayList<>(PLANO.contas());
			if (archiveRestaurants) {
				accounts.replaceAll(a -> a.equals(PLANO.restaurantes) ? a.archive() : a);
			}
			return CadastroComRegras.classifier(PLANO, payees, rules, accounts);
		}
	}

	@Provide
	Arbitrary<List<Transaction>> transactions() {
		Arbitrary<Tx> tx = Combinators
			.combine(Arbitraries.integers().between(0, TRACKED.size() - 1),
					Arbitraries.longs().between(-50_000, 50_000).filter(c -> c != 0), Arbitraries.of(Channel.class),
					Arbitraries.integers().between(0, NAMES.size()), Arbitraries.integers().between(1, 28),
					Arbitraries.integers().between(0, 4).map(n -> n == 0),
					Arbitraries.integers().between(0, TARGETS.size() - 1))
			.as(Tx::new);
		return tx.map(ClassificationPropertyTest::toTransaction).list().ofMaxSize(15);
	}

	private static Transaction toTransaction(Tx t) {
		Account account = TRACKED.get(t.account());
		String name = t.name() == NAMES.size() ? null : NAMES.get(t.name());
		Transaction tx = Fatos.pendente(Fatos.fato(account, BigDecimal.valueOf(t.cents(), 2).toPlainString(),
				Fatos.DIA.withDayOfMonth(t.day()), t.channel(), "LANCAMENTO", name == null ? null : Fatos.nome(name)));
		Account target = TARGETS.get(t.manualTarget());
		return t.manual() && !Objects.equals(target.id(), account.id()) ? tx.classify(target, ClassificationSource.MANUAL) : tx;
	}

	@Provide
	Arbitrary<Cadastro> cadastros() {
		Arbitrary<Payee> payee = Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size() - 1), Arbitraries.integers().between(0, 1))
			.as((name, kind) -> new Payee((long) name + 1, Set.of(PayeeIdentifier.name(NAMES.get(name))),
					kind == 1 ? "Apelido " + name : null));
		// a conta do favorecido: a regra dele, sem direção ou numa só (inclusive para uma conta sua)
		Arbitrary<Rule> padrao = Combinators
			.combine(Arbitraries.integers().between(0, NAMES.size() - 1), Arbitraries.integers().between(0, 2),
					Arbitraries.integers().between(0, TARGETS.size() - 1))
			.as((name, direction, target) -> CadastroComRegras.padrao((long) name + 1,
					direction == 0 ? null : direction == 1 ? Direction.OUT : Direction.IN, TARGETS.get(target).id()));
		Arbitrary<Rule> rule = Combinators
			.combine(Arbitraries.integers().between(0, 5), Arbitraries.integers().between(0, NAMES.size() - 1),
					Arbitraries.integers().between(-1, TARGETS.size() - 1), Arbitraries.of(true, false),
					Arbitraries.of(true, false), Arbitraries.longs().between(0, 50_000))
			.as((condition, name, target, extraordinary, enabled, cents) -> {
				Rule.Conditions.Builder when = Rule.Conditions.builder();
				switch (condition) {
					case 0 -> when.payee((long) name + 1);
					case 1 -> when.counterparty(new TextMatch(TextMatch.Op.CONTAINS, NAMES.get(name).substring(0, 4)));
					case 2 -> when.direction(name % 2 == 0 ? Direction.IN : Direction.OUT);
					case 3 -> when.amount(Money.ZERO, BigDecimal.valueOf(cents, 2));
					case 4 -> when.channels(Set.of(CHANNELS.get(name % CHANNELS.size())));
					default -> when.account(TRACKED.get(name % TRACKED.size()).id());
				}
				Long account = target < 0 ? null : TARGETS.get(target).id();
				String title = target < 0 && !extraordinary ? "Nome " + name : null;
				return new Rule(null, 0, enabled, when.build(), new Rule.Actions(title, account, extraordinary));
			});
		return Combinators
			.combine(payee.list().ofMaxSize(4).uniqueElements(Payee::id), rule.list().ofMaxSize(5),
					padrao.list().ofMaxSize(4).uniqueElements(Rule::id), Arbitraries.of(true, false))
			.as((payees, rules, padroes, archive) -> {
				List<Rule> withIds = new ArrayList<>();
				for (int i = 0; i < rules.size(); i++) {
					withIds.add(rules.get(i).withId((long) i + 1).withPriority(i + 1));
				}
				withIds.addAll(padroes);
				return new Cadastro(payees, withIds, archive);
			});
	}

	@Property(tries = 300)
	void applyingIsIdempotent(@ForAll("transactions") List<Transaction> all, @ForAll("cadastros") Cadastro cadastro) {
		Classifier classifier = cadastro.classifier();
		for (Transaction tx : all) {
			Transaction once = classifier.apply(tx);
			assertThat(classifier.apply(once)).isSameAs(once);
		}
	}

	/**
	 * A mudança no cadastro (ADR-0033, item 3): reaplicar é idempotente, a pendente recebe o que o cadastro
	 * dá e a já classificada nunca muda, nem quando o cadastro mudou depois dela.
	 */
	@Property(tries = 300)
	void reapplyingReachesOnlyThePendingAndIsIdempotent(@ForAll("transactions") List<Transaction> all,
			@ForAll("cadastros") Cadastro before, @ForAll("cadastros") Cadastro now) {
		Classifier first = before.classifier();
		Classifier second = now.classifier();
		for (Transaction tx : all) {
			Transaction classifiedBefore = first.reapply(tx);
			Transaction once = second.reapply(classifiedBefore);
			assertThat(second.reapply(once)).isSameAs(once);
			if (classifiedBefore.isPending()) {
				assertThat(once).isEqualTo(second.apply(classifiedBefore));
			}
			else {
				assertThat(once).isSameAs(classifiedBefore);
			}
		}
	}

	@Property(tries = 300)
	void reapplyingNeverTouchesAManualClassification(@ForAll("transactions") List<Transaction> all,
			@ForAll("cadastros") Cadastro cadastro) {
		Classifier classifier = cadastro.classifier();
		for (Transaction tx : all) {
			if (tx.source() == ClassificationSource.MANUAL) {
				assertThat(classifier.apply(tx)).isSameAs(tx);
			}
		}
	}

	/** Aplicar inteiro ("aplicar também", a identidade do favorecido, o cadastro que nasce) não tem memória. */
	@Property(tries = 300)
	void applyingDependsOnlyOnTheCurrentCadastro(@ForAll("transactions") List<Transaction> all,
			@ForAll("cadastros") Cadastro before, @ForAll("cadastros") Cadastro now) {
		Classifier first = before.classifier();
		Classifier second = now.classifier();
		for (Transaction tx : all) {
			Transaction direct = second.apply(tx);
			Transaction viaFirst = first.apply(tx);
			Transaction throughTheOther = second.apply(viaFirst);
			if (now.archiveRestaurants() && isIn(throughTheOther, PLANO.restaurantes)
					&& viaFirst.source() != ClassificationSource.MANUAL) {
				// a única exceção: o que já estava na categoria arquivada continua lá (o histórico)
				assertThat(isIn(viaFirst, PLANO.restaurantes)).isTrue();
				continue;
			}
			assertThat(throughTheOther.isPending()).isEqualTo(direct.isPending());
			assertThat(throughTheOther.source()).isEqualTo(direct.source());
			assertThat(throughTheOther.extraordinary()).isEqualTo(direct.extraordinary());
			assertThat(throughTheOther.counters()).extracting(e -> e.account().id(), e -> e.amount())
				.containsExactlyElementsOf(direct.counters().stream().map(e -> org.assertj.core.groups.Tuple
					.tuple(e.account().id(), e.amount())).toList());
		}
	}

	private static boolean isIn(Transaction tx, Account account) {
		return !tx.isPending() && tx.counters().size() == 1 && tx.counters().getFirst().account().id() == account.id();
	}

	@Property(tries = 300)
	void everyClassificationSumsToZero(@ForAll("transactions") List<Transaction> all,
			@ForAll("cadastros") Cadastro cadastro) {
		Classifier classifier = cadastro.classifier();
		for (Transaction tx : all) {
			Transaction classified = classifier.apply(tx);
			BigDecimal sum = classified.entries().stream().map(e -> e.amount()).reduce(Money.ZERO, BigDecimal::add);
			assertThat(sum).isZero();
			assertThat(classified.facts()).isEqualTo(tx.facts());
		}
	}
}
