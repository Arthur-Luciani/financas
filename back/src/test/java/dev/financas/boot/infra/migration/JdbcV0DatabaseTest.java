package dev.financas.boot.infra.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.financas.boot.domain.migration.V0Category;
import dev.financas.boot.domain.migration.V0Data;
import dev.financas.boot.domain.migration.V0Payee;
import dev.financas.boot.domain.migration.V0Rule;
import dev.financas.boot.domain.migration.V0Transaction;
import dev.financas.boot.support.V0Fixture;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.Channel;

class JdbcV0DatabaseTest {

	@TempDir
	Path dir;

	private final JdbcV0Database database = new JdbcV0Database();

	@Test
	void readsTheRegistryAndTheTransactionsOfTheOldApp() {
		V0Data data = database.read(V0Fixture.copyTo(dir));

		assertThat(data.categories()).hasSize(18)
			.contains(new V0Category(11, "Não é gasto", null, 11, false, true),
					new V0Category(16, "Coisas antigas", 15L, 1, true, false));
		assertThat(data.payees()).hasSize(8)
			.contains(new V0Payee(7, null, 2L, false, java.util.List.of("LANCH EXEMPLO", "LANCHONETE EX")),
					new V0Payee(3, null, null, true, java.util.List.of("JOAO S EXEMPLO")));
		assertThat(data.rules()).extracting(V0Rule::id).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
		assertThat(data.rules().get(1)).isEqualTo(new V0Rule(2, 1, true, 7L, null, null, null, null, Set.of(),
				Direction.OUT, new BigDecimal("20.00"), new BigDecimal("20.00"), null, null, "Lanche da tarde", 2L, false));
		// os tipos do Santander chegam como meios; o de uma direção só dá também a direção
		assertThat(data.rules().get(0).channels()).containsExactly(Channel.BOLETO);
		assertThat(data.rules().get(0).direction()).isEqualTo(Direction.OUT);
		assertThat(data.rules().get(2).channels()).containsExactly(Channel.PIX);
		assertThat(data.rules().get(2).direction()).isNull();
		assertThat(data.rules().get(5).enabled()).isFalse();
		assertThat(data.ignoredRecurring()).containsExactly("key:NETFLIX COM", "payee:2", "payee:5", "payee:99",
				"rule:2");
		assertThat(data.transactions()).hasSize(9)
			.contains(new V0Transaction(3, "00.123456-7", LocalDate.of(2026, 9, 9),
					new BigDecimal("-87.40"), "MERCADO BOM PRECO", 1L));
	}

	@Test
	void theAccountOfTheStatementIsItsNumberWithoutBankAndBranch() {
		assertThat(JdbcV0Database.accountNumber("santander:0001/00.123456-7")).isEqualTo("00.123456-7");
		assertThat(JdbcV0Database.accountNumber("00.123456-7")).isEqualTo("00.123456-7");
	}

	@Test
	void theFileIsNotChanged() throws Exception {
		Path db = V0Fixture.copyTo(dir);
		byte[] before = Files.readAllBytes(db);

		database.read(db);

		assertThat(Files.readAllBytes(db)).isEqualTo(before);
	}

	@Test
	void aDatabaseBeforeTheLastVersionIsRefused() {
		Path db = V0Fixture.copyTo(dir);
		V0Fixture.execute(db, "DELETE FROM flyway_schema_history WHERE version = '16';\n");

		assertThatThrownBy(() -> database.read(db)).isInstanceOf(IllegalArgumentException.class)
			.hasMessage("O banco do app antigo está na versão 15; a migração lê só a 16, a última do app antigo");
	}

	@Test
	void aFileThatIsNotTheOldAppIsRefused() throws Exception {
		Path db = dir.resolve("outro.db");
		V0Fixture.execute(db, "CREATE TABLE coisa (id INTEGER);\n");

		assertThatThrownBy(() -> database.read(db)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageEndingWith("não é um banco do app antigo");
	}

	@Test
	void aMissingFileIsRefused() {
		assertThatThrownBy(() -> database.read(dir.resolve("nada.db"))).isInstanceOf(IllegalArgumentException.class)
			.hasMessageStartingWith("O banco do app antigo não existe");
	}
}
