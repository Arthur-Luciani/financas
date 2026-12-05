package dev.financas.classification.infra.rule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.classification.application.rule.CandidateRuleRepository;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.infra.Chunks;

/**
 * As regras candidatas no SQL, o mesmo filtro de {@link Candidates#mayMatch}: os sujeitos vão numa lista
 * {@code VALUES}, com a chave do texto calculada em Java (o texto da regra já é gravado normalizado), e o texto casa
 * por {@code instr}. O valor compara como número com meio centavo de folga (os valores têm duas casas, então a folga
 * não muda nada).
 */
@Repository
public class JdbcCandidateRuleRepository implements CandidateRuleRepository {

	/** Sujeitos por consulta: sete parâmetros cada, abaixo do teto do SQLite. */
	public static final int SUBJECTS_PER_QUERY = 100;

	/** Depois da lista {@code s} dos sujeitos. */
	private static final String BY_SUBJECT = """
			SELECT r.* FROM rule r
			WHERE r.payee_id IS NULL AND r.enabled = 1 AND EXISTS (SELECT 1 FROM s
			    WHERE (r.account_id IS NULL OR r.account_id = s.account_id)
			      AND (r.document IS NULL OR r.document = s.document)
			      AND (r.direction IS NULL OR r.direction = s.direction)
			      AND (r.amount_min IS NULL OR CAST(r.amount_min AS REAL) <= s.amount + 0.005)
			      AND (r.amount_max IS NULL OR CAST(r.amount_max AS REAL) >= s.amount - 0.005)
			      AND (r.day_min IS NULL OR r.day_min <= s.day)
			      AND (r.day_max IS NULL OR r.day_max >= s.day)
			      AND (r.counterparty_text IS NULL OR instr(s.cp, r.counterparty_text) > 0)
			      AND (r.description_text IS NULL OR instr(s.ds, r.description_text) > 0))""";

	private final JdbcClient jdbc;

	public JdbcCandidateRuleRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Rule> findCandidates(Collection<Candidates.Subject> subjects, Collection<Long> payeeIds) {
		Map<Long, Rule> found = new LinkedHashMap<>();
		for (List<Long> chunk : Chunks.of(payeeIds)) {
			jdbc.sql("SELECT * FROM rule WHERE payee_id IN (:ids)")
				.param("ids", chunk)
				.query((rs, i) -> JdbcRuleRepository.map(rs))
				.list()
				.forEach(rule -> found.put(rule.id(), rule));
		}
		for (List<Candidates.Subject> chunk : Chunks.of(subjects, SUBJECTS_PER_QUERY)) {
			List<String> rows = new ArrayList<>();
			Map<String, Object> params = new HashMap<>();
			for (int i = 0; i < chunk.size(); i++) {
				Candidates.Subject subject = chunk.get(i);
				rows.add("(:a%1$d, :d%1$d, :w%1$d, :v%1$d, :y%1$d, :c%1$d, :s%1$d)".formatted(i));
				params.put("a" + i, subject.accountId());
				params.put("d" + i, subject.document());
				params.put("w" + i, subject.direction().name());
				params.put("v" + i, subject.amount().doubleValue());
				params.put("y" + i, subject.day());
				params.put("c" + i, subject.counterpartyKey());
				params.put("s" + i, subject.descriptionKey());
			}
			jdbc.sql("WITH s (account_id, document, direction, amount, day, cp, ds) AS (VALUES " + String.join(", ", rows)
					+ ")\n" + BY_SUBJECT)
				.params(params)
				.query((rs, i) -> JdbcRuleRepository.map(rs))
				.list()
				.forEach(rule -> found.put(rule.id(), rule));
		}
		List<Rule> rules = new ArrayList<>(found.values());
		rules.sort(Comparator.comparingInt(Rule::priority).thenComparing(Rule::id));
		return rules;
	}
}
