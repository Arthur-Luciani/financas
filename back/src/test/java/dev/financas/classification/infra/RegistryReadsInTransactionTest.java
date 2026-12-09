package dev.financas.classification.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.TestDatabase;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.infra.company.JdbcCompanyEntryRepository;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.history.infra.SpringTransactionReads;

/**
 * Favorecidos, regras e empresas pela peça da transação do banco (ADR-0053, #565 etapa 7): na mesma transação, o que
 * já se leu pelo id (ou pelo CNPJ) não volta ao banco; a gravação do tipo o esquece, e a leitura seguinte traz o que foi
 * gravado.
 */
class RegistryReadsInTransactionTest {

	private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

	@TempDir
	Path dir;

	private TransactionTemplate inTransaction;

	private JdbcPayeeRepository payees;

	private JdbcRuleRepository rules;

	private JdbcCompanyEntryRepository companies;

	@BeforeEach
	void setUp() {
		DataSource dataSource = TestDatabase.observedDataSourceIn(dir);
		JdbcClient jdbc = JdbcClient.create(dataSource);
		inTransaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		SpringTransactionReads reads = new SpringTransactionReads();
		payees = new JdbcPayeeRepository(jdbc, reads);
		rules = new JdbcRuleRepository(jdbc, reads);
		companies = new JdbcCompanyEntryRepository(jdbc, reads);
	}

	/** O SQL que {@code work} mandou ao banco, dentro de uma transação já aberta. */
	private List<String> sqlOf(Consumer<Void> work) {
		WorkUnit unit = WorkUnit.open("leituras");
		try {
			work.accept(null);
		}
		finally {
			unit.close();
		}
		return unit.executions().stream().map(WorkUnit.Execution::sql).toList();
	}

	@Test
	void aPayeeReadByIdIsNotReadAgainUntilAPayeeIsSaved() {
		long beltrano = payees.save(Payee.createFor(PayeeIdentifier.name("BELTRANO"))).id();
		long fulano = payees.save(Payee.createFor(PayeeIdentifier.name("FULANO"))).id();

		inTransaction.executeWithoutResult(status -> {
			Payee read = payees.findById(beltrano).orElseThrow();
			assertThat(sqlOf(nothing -> {
				assertThat(payees.findById(beltrano)).contains(read);
				assertThat(payees.findByIds(List.of(fulano, beltrano))).extracting(Payee::id)
					.containsExactly(beltrano, fulano);
				assertThat(payees.findByIds(List.of(fulano))).extracting(Payee::id).containsExactly(fulano);
			})).as("só o favorecido ainda não lido vai ao banco (o cabeçalho e os identificadores)").hasSize(2);

			payees.save(read.withNickname("Beltrano"));
			assertThat(payees.findById(beltrano).orElseThrow().nickname()).isEqualTo("Beltrano");
			payees.delete(fulano);
			assertThat(payees.findById(fulano)).isEmpty();
		});
	}

	@Test
	void aRuleReadByIdIsNotReadAgainUntilARuleIsSaved() {
		Rule saved = rules.save(new Rule(null, 1, true, Rule.Conditions.builder().direction(Direction.OUT).build(),
				new Rule.Actions("Mercado", null, false)));

		inTransaction.executeWithoutResult(status -> {
			Rule read = rules.findById(saved.id()).orElseThrow();
			assertThat(sqlOf(nothing -> {
				assertThat(rules.findById(saved.id())).contains(read);
				assertThat(rules.findByIds(List.of(saved.id()))).containsExactly(read);
			})).isEmpty();

			rules.save(new Rule(read.id(), read.priority(), false, read.when(), read.then(), read.stamp()));
			assertThat(rules.findById(saved.id()).orElseThrow().enabled()).isFalse();
			rules.delete(saved.id());
			assertThat(rules.findByIds(List.of(saved.id()))).isEmpty();
		});
	}

	@Test
	void aCompanyReadByCnpjIsNotReadAgainUntilItIsSaved() {
		String cnpj = "12345678000195";
		inTransaction.executeWithoutResult(status -> {
			assertThat(companies.findByCnpjs(List.of(cnpj))).isEmpty();
			assertThat(sqlOf(nothing -> assertThat(companies.findByCnpjs(List.of(cnpj))).isEmpty())).isEmpty();

			companies.save(CompanyEntry.found(new Company(cnpj, "Mercado", "Mercado Ltda", "4711302", null), NOW));
			assertThat(companies.findByCnpjs(List.of(cnpj))).extracting(CompanyEntry::cnpj).containsExactly(cnpj);
			assertThat(sqlOf(nothing -> companies.findByCnpjs(List.of(cnpj)))).isEmpty();
		});
	}

}
