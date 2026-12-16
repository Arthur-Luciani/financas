package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import dev.financas.classification.domain.payee.Payee;

/** As funções do Java que o SQL da lista de Favorecidos usa (#574, etapa 2; ADR-0055, item 3), em cada conexão. */
class SqliteFunctionsTest {

	private final JdbcClient jdbc = client();

	private static JdbcClient client() {
		SQLiteDataSource dataSource = SqliteFunctions.dataSource(new SQLiteConfig());
		dataSource.setUrl("jdbc:sqlite::memory:");
		return JdbcClient.create(dataSource);
	}

	private String text(String sql) {
		return jdbc.sql(sql).query(String.class).optional().orElse(null);
	}

	@Test
	void theSearchLowercasesLikeJavaAndNotOnlyAscii() {
		assertThat(text("SELECT lower('ÁGUA Ñandú')")).as("o do SQLite só converte ASCII").isEqualTo("Água Ñandú");
		assertThat(text("SELECT lower_root('ÁGUA Ñandú')")).isEqualTo("água ñandú");
		assertThat(text("SELECT lower_root(NULL)")).isNull();
	}

	@Test
	void blankIsJavaBlank() {
		assertThat(jdbc.sql("SELECT is_blank(NULL), is_blank(''), is_blank(' \t'), is_blank('\u2003'), is_blank('a')")
			.query((rs, i) -> List.of(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)))
			.single()).containsExactly(1, 1, 1, 1, 0);
	}

	@Test
	void theCompanyNameIsTheShownOneWhenItFits() {
		assertThat(text("SELECT company_name('CANTINA DO PORTO', 'PORTO ALIMENTOS LTDA')")).isEqualTo("Cantina do Porto");
		assertThat(text("SELECT company_name(' ', 'PORTO ALIMENTOS LTDA')")).isEqualTo("Porto Alimentos Ltda");
		assertThat(text("SELECT company_name(NULL, '" + "N".repeat(Payee.MAX_NICKNAME_LENGTH + 1) + "')"))
			.as("o nome que não cabe não conta")
			.isNull();
		assertThat(text("SELECT company_name(NULL, NULL)")).isNull();
	}

	@Test
	void theCutNameIsTheDomainOne() {
		assertThat(jdbc.sql("""
				SELECT truncation_of('ROSANA APARECIDA DIAS LIM', 'ROSANA APARECIDA DIAS LIMA'),
				    truncation_of('ROSANA APARECIDA DIA', 'ROSANA APARECIDA DIAS LIMA'),
				    truncation_of('ROSANA APARECIDA DI', 'ROSANA APARECIDA DIAS LIMA'),
				    truncation_of('ROSANA APARECIDA DIAS LIMA', 'ROSANA APARECIDA DIAS LIMA'),
				    truncation_of('ROSANA APARECIDA DIAS LIMA', 'ROSANA APARECIDA DIAS LIM'),
				    truncation_of(NULL, 'ROSANA APARECIDA DIAS LIMA')""")
			.query((rs, i) -> List.of(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
					rs.getInt(6)))
			.single()).as("20 letras ou mais, mais curto e começo do outro").containsExactly(1, 1, 0, 0, 0, 0);
	}

	@Test
	void theJavaCollationOrdersByUtf16Units() {
		// U+FF21 (Ａ) e U+1F600 (😀): por ponto de código o emoji vem depois; por unidade UTF-16 (o Java), antes
		List<String> binary = jdbc.sql("SELECT x FROM (SELECT 'Ａ' AS x UNION ALL SELECT '😀') ORDER BY x")
			.query(String.class)
			.list();
		List<String> java = jdbc.sql("SELECT x FROM (SELECT 'Ａ' AS x UNION ALL SELECT '😀') ORDER BY x COLLATE JAVA")
			.query(String.class)
			.list();
		assertThat(binary).containsExactly("Ａ", "😀");
		assertThat(java).containsExactly("😀", "Ａ");
		assertThat("😀".compareTo("Ａ")).isNegative();
	}
}
