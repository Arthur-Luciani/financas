package dev.financas.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;
import net.jqwik.api.statistics.Statistics;

import dev.financas.boot.support.PropertyContext;
import dev.financas.history.application.Recorded;
import dev.financas.history.application.UndoChangeSetUseCase;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.balance.AnchorsUseCase;
import dev.financas.ledger.application.transaction.ClassifyTransactionUseCase;
import dev.financas.ledger.application.transaction.RecordTransactionUseCase;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O saldo na data da primeira âncora é a âncora (ADR-0014, item 8) depois de qualquer alteração: lançar à
 * mão antes ou depois dela, classificar como gasto ou como transferência entre as contas suas, gravar
 * outra âncora e desfazer uma alteração qualquer (inclusive um desfazer). E a conta tem no máximo uma
 * abertura.
 *
 * Um contexto para a classe toda; cada tentativa usa contas novas.
 */
class OpeningBalancePropertyTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 1);

	private static PropertyContext context;

	private static long market;

	private static int tries;

	@BeforeContainer
	static void start() throws Exception {
		context = PropertyContext.start();
		market = account("Mercado", AccountType.CATEGORY, AccountClass.EXPENSE);
	}

	@AfterContainer
	static void stop() throws Exception {
		context.close();
	}

	@Property(tries = 40)
	void theBalanceOnTheFirstAnchorIsTheAnchor(
			@ForAll @Size(2) List<@IntRange(min = -500_000, max = 500_000) Integer> anchors,
			@ForAll("steps") List<Step> steps) {
		tries++;
		List<Long> accounts = List.of(account("Corrente " + tries, AccountType.CHECKING, null),
				account("Poupança " + tries, AccountType.SAVINGS, null));
		for (int i = 0; i < accounts.size(); i++) {
			context.bean(AnchorsUseCase.class)
				.record(accounts.get(i), DAY.plusDays(10), BigDecimal.valueOf(anchors.get(i), 2));
		}
		List<Long> changeSets = new ArrayList<>();
		for (Step step : steps) {
			Optional<Long> changeSet = run(step, accounts, changeSets);
			Statistics.label("passos aceitos").collect(step.kind(), changeSet.isPresent());
			changeSet.ifPresent(changeSets::add);
			for (long account : accounts) {
				assertThat(context.bean(AnchorsUseCase.class).list(account).checks().getFirst().matches())
					.as("saldo na primeira âncora depois de %s", step)
					.isTrue();
				assertThat(context.bean(TransactionRepository.class).findOpeningBalances(account))
					.as("aberturas depois de %s", step)
					.hasSizeLessThanOrEqualTo(1);
			}
		}
		Statistics.label("passos aceitos").coverage(coverage -> {
			for (Kind kind : Kind.values()) {
				coverage.check(kind, true).count(count -> count > 0);
			}
		});
	}

	@Provide
	Arbitrary<List<Step>> steps() {
		return Combinators
			.combine(Arbitraries.of(Kind.values()), Arbitraries.integers().between(0, 1_000),
					Arbitraries.integers().between(0, 1_000), Arbitraries.integers().between(-50_000, 50_000)
						.filter(cents -> cents != 0))
			.as(Step::new)
			.list()
			.ofMinSize(1)
			.ofMaxSize(15);
	}

	/** Roda o passo; devolve a alteração que dá para desfazer, ou vazio se não houve ou foi recusado. */
	private static Optional<Long> run(Step s, List<Long> accounts, List<Long> changeSets) {
		long account = pick(accounts, s.a());
		LocalDate day = DAY.plusDays(s.b() % 21);
		try {
			Recorded<?> recorded = switch (s.kind()) {
				case RECORD -> context.bean(RecordTransactionUseCase.class)
					.execute(new RecordTransactionUseCase.Command(account, s.amount(), day, null, null, null, "PIX",
							null, null));
				case EXPENSE -> classify(account, s.b(), market);
				case TRANSFER -> classify(account, s.b(), accounts.get(0) == account ? accounts.get(1) : accounts.get(0));
				// a alteração da âncora não se desfaz: desfazê-la depois é recusado
				case ANCHOR -> context.bean(AnchorsUseCase.class).record(account, day, s.amount());
				case UNDO -> changeSets.isEmpty() ? null : undo(pick(changeSets, s.b()));
			};
			return recorded == null ? Optional.empty() : Optional.ofNullable(recorded.changeSetId());
		}
		catch (IllegalArgumentException | IllegalStateException refused) {
			return Optional.empty();
		}
	}

	/** Classifica uma transação da conta (não a abertura) na conta dada. */
	private static Recorded<?> classify(long account, int index, long counterAccount) {
		TransactionRepository transactions = context.bean(TransactionRepository.class);
		List<Transaction> candidates = transactions.findByAccount(account)
			.stream()
			.filter(tx -> !transactions.isOpeningBalance(tx.id()))
			.toList();
		return candidates.isEmpty() ? null
				: context.bean(ClassifyTransactionUseCase.class).classify(pick(candidates, index).id(), counterAccount);
	}

	private static Recorded<?> undo(long changeSetId) {
		Long undone = context.bean(UndoChangeSetUseCase.class).execute(changeSetId);
		return undone == null ? null : new Recorded<>(null, undone);
	}

	private static <T> T pick(List<T> items, int index) {
		return items.get(index % items.size());
	}

	private static long account(String name, AccountType type, AccountClass klass) {
		return context.bean(CreateAccountUseCase.class)
			.execute(new CreateAccountUseCase.Command(name, type, klass, null, null, null, null))
			.value()
			.id();
	}

	enum Kind {
		RECORD, EXPENSE, TRANSFER, ANCHOR, UNDO
	}

	/** Um passo e os números de que ele precisa (índices e valor em centavos). */
	record Step(Kind kind, int a, int b, int cents) {

		BigDecimal amount() {
			return BigDecimal.valueOf(cents, 2);
		}
	}
}
