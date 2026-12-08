package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.sources.application.sync.SyncConnectionUseCase;
import dev.financas.sources.application.sync.SyncResult;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * A sincronização lê e grava em lote (#565, etapa 4): a conexão, o mapa de contas e os vínculos conhecidos uma vez,
 * os fatos de todas as chegadas, revisões e remoções numa gravação só (a conta e "A classificar" lidas uma vez, as
 * transações revisadas numa leitura), os registros de origem sem releitura, e as marcas de revisão das que voltam à
 * fila numa leitura só no fim da alteração. Vale para a primeira sincronização (a conta nova) e para as seguintes.
 *
 * Olha as leituras que a etapa tira, uma a uma por transação ou repetidas na sincronização; as que sobram (a âncora
 * refazendo a abertura que o fim da alteração refaz de novo, e a carga das transações e dos lançamentos repetida entre
 * a conciliação, a gravação e o fim da alteração) são da etapa 5 do plano.
 */
class SyncBatchFlowTest extends SourcesFlowTest {

	/** As leituras de uma transação, um registro ou uma conta por vez, e as releituras da sincronização. */
	private static final List<String> ONE_BY_ONE = List.of(
			// o registro de origem relido a cada gravação
			"FROM source_record WHERE connection_id = ? AND kind = ?",
			// a transação de cada revisão e remoção, e a de cada marca de revisão no fim da alteração
			"x.id = ?", "t.id = ?", "FROM review_mark WHERE transaction_id = ?",
			// a conexão e o mapa de contas, relidos a cada gravação
			"FROM source_connection WHERE id = ?", "FROM source_account WHERE connection_id = ?",
			// os vínculos e as transações da conta, lidos para a janela e de novo para a conciliação
			"entry_id IS NOT NULL",
			// o nome da conta nova, conferido duas vezes
			"length(name) = ?");

	@Autowired
	SyncConnectionUseCase sync;

	/** Os testes da classe compartilham o banco: cada um começa com o Pluggy das fixtures. */
	@AfterEach
	void backToTheFixtures() {
		PLUGGY.reset();
	}

	@Test
	void syncingReadsEachThingOnce() {
		long connectionId = connect();
		SyncResult first = syncing(connectionId);
		assertThat(first.created()).isEqualTo(PluggyFixtures.transactions().size());
		long accountId = checkingAccount(connectionId);

		// a devolução 9 está juntada com a saída que ela anula: as duas somem e voltam na mesma transação
		long joined = transactionOf(accountId, 9).get("id").asLong();
		int[] gone = IntStream.rangeClosed(1, PluggyFixtures.transactions().size())
			.filter(n -> n == 5 || transactionOf(accountId, n).get("id").asLong() == joined)
			.toArray();
		assertThat(gone).hasSize(3);
		PLUGGY.transactions(fixturesWithout(gone));
		PLUGGY.updatedAt(Instant.parse("2026-10-10T14:00:00Z"));
		SyncResult removed = syncing(connectionId);
		assertThat(removed.removed()).isEqualTo(3);
		assertThat(list(api().get("/api/transactions/{id}", joined).ok().get("entries")))
			.filteredOn(entry -> entry.get("role").asString().equals("FACT"))
			.hasSize(2)
			.allSatisfy(entry -> assertThat(entry.get("status").asString()).isEqualTo("REMOVED"));

		PLUGGY.transactions(PluggyFixtures.transactions());
		PLUGGY.updatedAt(Instant.parse("2026-10-10T14:30:00Z"));
		SyncResult back = syncing(connectionId);
		assertThat(back.revised()).isEqualTo(3);
		assertThat(back.created()).isZero();
		assertThat(list(api().get("/api/transactions/{id}", joined).ok().get("entries")))
			.filteredOn(entry -> entry.get("role").asString().equals("FACT"))
			.allSatisfy(entry -> assertThat(entry.get("status").asString()).isNotEqualTo("REMOVED"));
	}

	/** Sincroniza numa unidade de trabalho e confere que nada se lê um por um. */
	private SyncResult syncing(long connectionId) {
		SyncResult result;
		WorkUnit unit = WorkUnit.open("sincronizar");
		try {
			result = sync.sync(connectionId, true);
		}
		finally {
			unit.close();
		}
		List<Finding> repeated = RepeatedStatementSensor.findings(unit)
			.stream()
			.filter(finding -> ONE_BY_ONE.stream().anyMatch(finding.what()::contains))
			.toList();
		assertThat(repeated).isEmpty();
		// "A classificar" uma vez para os fatos; a abertura pede "Saldo inicial" (etapa 5 do plano)
		assertThat(unit.executions()).filteredOn(execution -> execution.sql().contains("system_code = ?"))
			.hasSizeLessThanOrEqualTo(3);
		return result;
	}
}
