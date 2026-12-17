package dev.financas.classification.infra.payee;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.springframework.jdbc.core.simple.JdbcClient;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;

import dev.financas.boot.support.TestDatabase;
import dev.financas.classification.application.payee.ListPayeesReference;
import dev.financas.classification.application.payee.PayeeListRepository.Identity;
import dev.financas.classification.domain.payee.CounterpartyNames;

/**
 * O "Juntar?" por consulta (#574, etapa 3; ADR-0055): a assinatura que o SQL monta é a do Java nos dois sentidos, e a
 * consulta acha os candidatos pelos índices, sem varrer a resolução, que cresce com o histórico.
 */
class MergeQueryTest {

	private static Path dir;

	private static JdbcClient jdbc;

	@BeforeContainer
	static void open() throws IOException {
		dir = Files.createTempDirectory("merge-query");
		jdbc = TestDatabase.copyIn(dir);
	}

	@AfterContainer
	static void close() throws IOException {
		try (Stream<Path> files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
	}

	@Provide
	Arbitrary<Identity> identities() {
		Arbitrary<Identity> payees = Arbitraries.longs().between(1, 100_000).map(Identity::payee);
		Arbitrary<Identity> keys = Arbitraries.strings()
			.withChars("ABCXYZ0129 ")
			.ofMinLength(1)
			.ofMaxLength(30)
			.map(CounterpartyNames::key)
			.filter(Objects::nonNull)
			.map(Identity::key);
		return Arbitraries.oneOf(payees, keys);
	}

	@Property(tries = 300)
	void theSignatureIsTheJavaOneBothWays(@ForAll("identities") Identity self, @ForAll("identities") Identity other) {
		String sql = "SELECT " + JdbcPayeeListRepository.SIGNATURE
				+ " FROM (SELECT :sp AS sp, :sk AS sk, :op AS op, :ok AS ok)";
		Map<String, Object> params = new HashMap<>();
		params.put("sp", self.payeeId());
		params.put("sk", self.key());
		params.put("op", other.payeeId());
		params.put("ok", other.key());
		String signature = jdbc.sql(sql).params(params).query(String.class).single();

		assertThat(signature).isEqualTo(ListPayeesReference.mergeSignature(self.text(), other.text()))
			.isEqualTo(ListPayeesReference.mergeSignature(other.text(), self.text()));
	}

	@Example
	void theCandidatesComeFromTheIndexes() {
		List<String> plan = jdbc
			.sql("EXPLAIN QUERY PLAN " + JdbcPayeeListRepository.mergesQuery("m.sp IN (1, 2) OR m.sk IN ('A')"))
			.param("minCut", CounterpartyNames.MIN_TRUNCATION)
			.query((rs, i) -> rs.getString("detail"))
			.list();

		// "USING INDEX" ou "USING COVERING INDEX": desde o SQLite 3.55 as chaves sem cadastro saem só do índice.
		assertThat(plan).as("as chaves sem cadastro, de uma em uma, e os começos de nome por igualdade")
			.anyMatch(usesIndex("SEARCH uk", "idx_transaction_resolution_unregistered_key (counterparty_key>?)"))
			.anyMatch(usesIndex("SEARCH sr EXISTS", "idx_transaction_resolution_unregistered_key (counterparty_key=?)"))
			.anyMatch(usesIndex("SEARCH si", "sqlite_autoindex_payee_identifier_1 (kind=? AND value=?)"))
			.anyMatch(usesIndex("SEARCH cb", "idx_payee_identifier_company_base (<expr>=?)"))
			.noneMatch(line -> line.matches("SCAN (uk|sr)\\b.*"));
	}

	private static Predicate<String> usesIndex(String step, String index) {
		return line -> line.equals(step + " USING INDEX " + index) || line.equals(step + " USING COVERING INDEX " + index);
	}
}
