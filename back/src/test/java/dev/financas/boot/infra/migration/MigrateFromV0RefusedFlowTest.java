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
 * A migração recusada não grava nada: sem a conta do Pluggy para casar com a do extrato, com uma conta
 * do Cofre que tem o nome de uma categoria antiga mas não é a mesma categoria, e com a mesma categoria
 * arquivada no Cofre.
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
			.hasMessage("A conta 00.123456-7 do app antigo não tem par entre as contas do Cofre: "
					+ "sincronize o Pluggy antes de migrar.");
		assertNothingMigrated(0);

		// sincronizado, mas "Lazer" já é uma categoria de receita: recusa depois de ter criado outras
		sync(connect());
		api().post(Map.of("name", "Lazer", "type", "CATEGORY", "klass", "INCOME"), "/api/accounts").ok();

		assertThatThrownBy(() -> migration.migrate(v0Db)).isInstanceOf(IllegalStateException.class)
			.hasMessage("Já existe no Cofre uma conta chamada \"Lazer\" que não é a mesma categoria de despesa do app "
					+ "antigo: renomeie-a e migre de novo.");
		assertNothingMigrated(0);

		// "Lazer" renomeada; agora "Saúde" é a mesma categoria, mas arquivada no Cofre
		long lazer = jdbc.sql("SELECT id FROM account WHERE name = 'Lazer'").query(Long.class).single();
		api().patch(Map.of("name", "Lazeres"), "/api/accounts/{id}", lazer).ok();
		long saude = category("Saúde");
		api().patch(Map.of("archived", true), "/api/accounts/{id}", saude).ok();

		assertThatThrownBy(() -> migration.migrate(v0Db)).isInstanceOf(IllegalStateException.class)
			.hasMessage("A categoria \"Saúde\" do Cofre está arquivada: restaure-a (ou renomeie-a) e migre de novo.");
		assertNothingMigrated(1);
	}

	private void assertNothingMigrated(int expenseAccounts) {
		assertThat(jdbc.sql("SELECT COUNT(*) FROM account WHERE klass = 'EXPENSE'").query(Integer.class).single())
			.isEqualTo(expenseAccounts);
		assertThat(jdbc.sql("SELECT COUNT(*) FROM payee").query(Integer.class).single()).isZero();
		assertThat(jdbc.sql("SELECT COUNT(*) FROM rule").query(Integer.class).single()).isZero();
		assertThat(jdbc.sql("SELECT COUNT(*) FROM change_batch WHERE cause = 'MIGRATION'").query(Integer.class).single())
			.isZero();
	}
}
