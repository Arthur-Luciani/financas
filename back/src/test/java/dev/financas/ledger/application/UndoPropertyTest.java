package dev.financas.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;

import dev.financas.boot.CofreApplication;
import dev.financas.boot.support.FlowTest;
import dev.financas.boot.support.TemplateDatabase;
import dev.financas.history.application.Recorded;
import dev.financas.history.application.UndoBatchUseCase;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.transaction.ClassifyTransactionUseCase;
import dev.financas.ledger.application.transaction.EditTransactionUseCase;
import dev.financas.ledger.application.transaction.JoinTransactionsUseCase;
import dev.financas.ledger.application.transaction.RecordTransactionUseCase;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Desfazer volta ao estado anterior (ADR-0015, item 3), pela aplicação: para sequências aleatórias
 * de lançar, classificar, dividir, juntar, separar e editar, depois de cada lote, desfazê-lo deixa
 * as transações exatamente como antes (inclusive os ids dos lançamentos) e desfazer o desfazer as
 * deixa como depois. Toda transação lida do banco passa pelo construtor, que recusa o que não soma
 * zero.
 *
 * Um contexto e um banco para a classe toda (cada tentativa acrescenta ao que as anteriores
 * gravaram); os comandos chamam os casos de uso direto, sem HTTP, para caber muitas tentativas.
 */
class UndoPropertyTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 1);

	private static ConfigurableApplicationContext context;

	private static Path dir;

	private static List<Long> tracked;

	private static List<Long> categories;

	@BeforeContainer
	static void start() throws Exception {
		dir = Files.createTempDirectory("cofre-propriedade-");
		Path db = TemplateDatabase.copyTo(dir);
		// como argumentos, não como propriedades padrão: essas perdem para o cofre.yml, e o contexto
		// abriria o banco de verdade em ~/.financas
		context = new SpringApplicationBuilder(CofreApplication.class).properties(CofreApplication.CONFIG)
			.run("--cofre.data.db-path=" + db, "--server.port=0", "--logging.level.root=WARN",
					"--" + FlowTest.NO_SYNC, "--" + FlowTest.NO_CREDENTIALS_FILE, "--" + FlowTest.NO_CLIENT_ID,
					"--" + FlowTest.NO_CLIENT_SECRET, "--" + FlowTest.NO_PLUGGY, "--" + FlowTest.NO_DAILY_BACKUP,
					"--" + FlowTest.NO_UPDATE, "--" + FlowTest.NO_UPDATE_TOKEN, "--" + FlowTest.NO_UPDATE_TASK,
					"--" + FlowTest.NO_UPDATE_STATE, "--" + FlowTest.NO_GITHUB);
		String opened = context.getBean(JdbcClient.class)
			.sql("PRAGMA database_list")
			.query((rs, i) -> rs.getString("file"))
			.list()
			.getFirst();
		if (!Path.of(opened).equals(db)) {
			context.close();
			throw new IllegalStateException("O teste abriu " + opened + " em vez da cópia " + db);
		}
		CreateAccountUseCase create = context.getBean(CreateAccountUseCase.class);
		tracked = List.of(account(create, "Corrente", AccountType.CHECKING, null),
				account(create, "Poupança", AccountType.SAVINGS, null));
		categories = List.of(account(create, "Mercado", AccountType.CATEGORY, AccountClass.EXPENSE),
				account(create, "Lazer", AccountType.CATEGORY, AccountClass.EXPENSE),
				account(create, "Salário", AccountType.CATEGORY, AccountClass.INCOME));
	}

	@AfterContainer
	static void stop() throws Exception {
		context.close();
		try (var files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
	}

	@Property(tries = 60)
	void undoingABatchGoesBackToTheStateBeforeAndRedoingToTheStateAfter(
			@ForAll("commands") List<Command> commands) {
		for (Command command : commands) {
			List<Transaction> before = all();
			Optional<Long> batch = run(command, before);
			Statistics.label("comandos aceitos").collect(command.kind(), batch.isPresent());
			if (batch.isEmpty()) {
				assertThat(all()).isEqualTo(before);
				continue;
			}
			List<Transaction> after = all();
			UndoBatchUseCase undo = context.getBean(UndoBatchUseCase.class);

			long undoBatch = undo.execute(batch.get());
			assertThat(all()).as("desfazer %s", command).isEqualTo(before);

			undo.execute(undoBatch);
			assertThat(all()).as("refazer %s", command).isEqualTo(after);
		}
		Statistics.label("comandos aceitos").coverage(coverage -> {
			for (Kind kind : Kind.values()) {
				coverage.check(kind, true).count(count -> count > 0);
			}
		});
	}

	@Provide
	Arbitrary<List<Command>> commands() {
		Arbitrary<Command> command = Combinators
			.combine(Arbitraries.of(Kind.values()), Arbitraries.integers().between(0, 1_000),
					Arbitraries.integers().between(0, 1_000), Arbitraries.integers().between(-50_000, 50_000)
						.filter(cents -> cents != 0))
			.as(Command::new);
		return command.list().ofMinSize(1).ofMaxSize(12);
	}

	/** Roda o comando sobre o estado atual; devolve o lote, ou vazio se não mudou nada ou foi recusado. */
	private static Optional<Long> run(Command c, List<Transaction> state) {
		try {
			Recorded<?> recorded = switch (c.kind()) {
				case RECORD -> context.getBean(RecordTransactionUseCase.class)
					.execute(new RecordTransactionUseCase.Command(pick(tracked, c.a()), c.amount(),
							DAY.plusDays(c.b() % 20), null, null, null, "PIX", null, null));
				case MIRROR -> mirror(c, state);
				case CLASSIFY -> state.isEmpty() ? null
						: context.getBean(ClassifyTransactionUseCase.class)
							.classify(pick(state, c.a()).id(), pick(categories, c.b()));
				case SPLIT -> state.isEmpty() ? null : split(c, pick(state, c.a()));
				case JOIN -> join(c, state);
				case SEPARATE -> separate(c, state);
				case EDIT -> state.isEmpty() ? null
						: context.getBean(EditTransactionUseCase.class)
							.execute(pick(state, c.a()).id(), c.b() % 2 == 0 ? "Nome " + c.b() : "", null,
									c.b() % 3 == 0);
			};
			return recorded == null ? Optional.empty() : Optional.ofNullable(recorded.batchId());
		}
		catch (IllegalArgumentException | IllegalStateException refused) {
			return Optional.empty();
		}
	}

	/** Separa uma das transações juntadas (escolher qualquer uma quase nunca acertaria uma juntada). */
	private static Recorded<?> separate(Command c, List<Transaction> state) {
		List<Transaction> joined = state.stream().filter(tx -> tx.facts().size() > 1).toList();
		return joined.isEmpty() ? null
				: context.getBean(JoinTransactionsUseCase.class).separate(pick(joined, c.a()).id());
	}

	/** Lança na outra conta o oposto de um fato, para o juntar ter par. */
	private static Recorded<?> mirror(Command c, List<Transaction> state) {
		if (state.isEmpty()) {
			return null;
		}
		Transaction tx = pick(state, c.a());
		long account = tx.facts().getFirst().account().id() == tracked.get(0) ? tracked.get(1) : tracked.get(0);
		return context.getBean(RecordTransactionUseCase.class)
			.execute(new RecordTransactionUseCase.Command(account, tx.factsTotal().negate(),
					DAY.plusDays(c.b() % 20), null, null, null, "PIX", null, null));
	}

	private static Recorded<?> split(Command c, Transaction tx) {
		BigDecimal total = tx.factsTotal().negate();
		BigDecimal first = total.multiply(BigDecimal.valueOf(1 + c.b() % 99))
			.divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
		return context.getBean(ClassifyTransactionUseCase.class)
			.split(tx.id(), List.of(new ClassifyTransactionUseCase.Part(pick(categories, c.b()), first),
					new ClassifyTransactionUseCase.Part(pick(categories, c.b() + 1), total.subtract(first))));
	}

	/** Junta a transação escolhida com uma que a anula, se houver. */
	private static Recorded<?> join(Command c, List<Transaction> state) {
		if (state.isEmpty()) {
			return null;
		}
		Transaction tx = pick(state, c.a());
		return state.stream()
			.filter(other -> !other.id().equals(tx.id()))
			.filter(other -> other.factsTotal().add(tx.factsTotal()).signum() == 0)
			.findFirst()
			.map(other -> context.getBean(JoinTransactionsUseCase.class).join(tx.id(), other.id()))
			.orElse(null);
	}

	private static List<Transaction> all() {
		return context.getBean(TransactionRepository.class)
			.findByPeriod(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1), null);
	}

	private static <T> T pick(List<T> items, int index) {
		return items.get(index % items.size());
	}

	private static long account(CreateAccountUseCase create, String name, AccountType type, AccountClass klass) {
		return create.execute(new CreateAccountUseCase.Command(name, type, klass, null, null, null, null))
			.value()
			.id();
	}

	enum Kind {
		RECORD, MIRROR, CLASSIFY, SPLIT, JOIN, SEPARATE, EDIT
	}

	/** Um comando e os números de que ele precisa (índices e valor em centavos). */
	record Command(Kind kind, int a, int b, int cents) {

		BigDecimal amount() {
			return BigDecimal.valueOf(cents, 2);
		}
	}
}
