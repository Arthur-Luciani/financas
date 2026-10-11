package dev.financas.boot.infra.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.application.migration.MigrateFromV0UseCase;
import dev.financas.boot.support.V0Fixture;
import dev.financas.sources.web.SourcesFlowTest;

/**
 * A migração recusada não grava nada: sem a conta do Pluggy para casar com a do extrato, e com uma
 * conta do Cofre que tem o nome de uma categoria antiga mas não é a mesma categoria.
 */
class MigrateFromV0RefusedFlowTest extends SourcesFlowTest {

	@TempDir
	static Path v0Dir;

	@Autowired
	private MigrateFromV0UseCase migration;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void aRefusedMigrationWritesNothing() {
		Path v0Db = V0Fixture.copyTo(v0Dir);

		// antes de sincronizar, a conta do extrato não tem par
		assertThatThrownBy(() -> migration.migrate(v0Db)).isInstanceOf(IllegalStateException.class)
			.hasMessage("A conta santander:0001/00.123456-7 do app antigo não tem par entre as contas do Cofre: "
					+ "sincronize o Pluggy antes de migrar.");
		assertNothingMigrated();

		// sincronizado, mas "Lazer" já é uma categoria de receita: recusa depois de ter criado outras
		sync(connect());
		api().post(Map.of("name", "Lazer", "type", "CATEGORY", "klass", "INCOME"), "/api/accounts").ok();

		assertThatThrownBy(() -> migration.migrate(v0Db)).isInstanceOf(IllegalStateException.class)
			.hasMessage("Já existe no Cofre uma conta chamada \"Lazer\" que não é a mesma categoria de despesa do app "
					+ "antigo: renomeie-a e migre de novo.");
		assertNothingMigrated();
	}

	private void assertNothingMigrated() {
		assertThat(jdbc.sql("SELECT COUNT(*) FROM account WHERE klass = 'EXPENSE'").query(Integer.class).single()).isZero();
		assertThat(jdbc.sql("SELECT COUNT(*) FROM payee").query(Integer.class).single()).isZero();
		assertThat(jdbc.sql("SELECT COUNT(*) FROM rule").query(Integer.class).single()).isZero();
		assertThat(jdbc.sql("SELECT COUNT(*) FROM change_batch WHERE cause = 'MIGRATION'").query(Integer.class).single())
			.isZero();
	}
}
