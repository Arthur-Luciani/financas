package dev.financas.classification.infra.company;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.infra.Chunks;
import dev.financas.history.application.TransactionReads;

/**
 * As consultas de CNPJ guardadas na tabela {@code company}. As consultas pelo CNPJ passam pelo
 * {@link TransactionReads} (ADR-0053): o classificador do caso de uso e o do fechamento da alteração não releem a mesma
 * empresa. Só este repositório grava {@code company}, e a gravação esquece o CNPJ gravado.
 */
@Repository
public class JdbcCompanyEntryRepository implements CompanyEntryRepository {

	/** O tipo das empresas pelo CNPJ no {@link TransactionReads}. */
	private static final String KIND = "company";

	private static final String SELECT = "SELECT cnpj, found, trade_name, legal_name, cnae, cnae_description, consulted_at FROM company";

	private final JdbcClient jdbc;

	private final TransactionReads reads;

	/** Sem transação do Spring (os testes de repositório): toda leitura vai ao banco. */
	public JdbcCompanyEntryRepository(JdbcClient jdbc) {
		this(jdbc, TransactionReads.NONE);
	}

	@Autowired
	public JdbcCompanyEntryRepository(JdbcClient jdbc, TransactionReads reads) {
		this.jdbc = jdbc;
		this.reads = reads;
	}

	@Override
	public Set<String> consulted() {
		return new HashSet<>(jdbc.sql("SELECT cnpj FROM company").query(String.class).list());
	}

	@Override
	public boolean exists(String cnpj) {
		return jdbc.sql("SELECT COUNT(*) FROM company WHERE cnpj = :cnpj").param("cnpj", cnpj).query(Integer.class).single() > 0;
	}

	@Override
	public boolean lacksActivity(String cnpj) {
		return jdbc.sql("SELECT COUNT(*) FROM company WHERE cnpj = :cnpj AND found = 1 AND cnae_description IS NULL")
			.param("cnpj", cnpj)
			.query(Integer.class)
			.single() > 0;
	}

	@Override
	public List<CompanyEntry> findAll() {
		return jdbc.sql(SELECT + " ORDER BY cnpj").query((rs, i) -> map(rs)).list();
	}

	@Override
	public List<CompanyEntry> findByCnpjs(Collection<String> cnpjs) {
		List<CompanyEntry> found = new ArrayList<>(reads.readAll(KIND, cnpjs, missing -> {
			Map<String, CompanyEntry> loaded = new HashMap<>();
			for (List<String> chunk : Chunks.of(missing)) {
				jdbc.sql(SELECT + " WHERE cnpj IN (:cnpjs)")
					.param("cnpjs", chunk)
					.query((rs, i) -> map(rs))
					.list()
					.forEach(entry -> loaded.put(entry.cnpj(), entry));
			}
			return loaded;
		}).values());
		found.sort(Comparator.comparing(CompanyEntry::cnpj));
		return found;
	}

	private static CompanyEntry map(ResultSet rs) throws SQLException {
		String cnpj = rs.getString("cnpj");
		Instant at = Instant.parse(rs.getString("consulted_at"));
		if (rs.getInt("found") == 0) {
			return CompanyEntry.notFound(cnpj, at);
		}
		return CompanyEntry.found(new Company(cnpj, rs.getString("trade_name"), rs.getString("legal_name"),
				rs.getString("cnae"), rs.getString("cnae_description")), at);
	}

	@Override
	public void save(CompanyEntry entry) {
		reads.wrote(KIND, List.of(entry.cnpj()));
		Company company = entry.company();
		jdbc.sql("""
				INSERT INTO company (cnpj, found, trade_name, legal_name, cnae, cnae_description, consulted_at)
				VALUES (:cnpj, :found, :trade, :legal, :cnae, :activity, :at)
				ON CONFLICT (cnpj) DO UPDATE SET cnae_description = excluded.cnae_description
				WHERE excluded.found = 1 AND company.found = 1 AND company.cnae_description IS NULL""")
			.param("cnpj", entry.cnpj())
			.param("found", company == null ? 0 : 1)
			.param("trade", company == null ? null : company.tradeName())
			.param("legal", company == null ? null : company.legalName())
			.param("cnae", company == null ? null : company.cnae())
			.param("activity", company == null ? null : company.cnaeDescription())
			.param("at", entry.consultedAt().toString())
			.update();
	}
}
