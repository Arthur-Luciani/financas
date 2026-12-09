package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.UndoChangeSetUseCase;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;

/**
 * O desfazer lê cada tipo de agregado em lote (#565, etapa 3): o estado de agora de todos numa leitura por tipo (que
 * serve ao conflito, ao "antes" e aos fatos), os fatos que faltam numa leitura só, e as conferências do que volta e do
 * que sai (contas, favorecidos, regras) uma vez para o trecho inteiro. Vale para o desfazer e para o refazer.
 *
 * Olha as leituras que a etapa tira, uma a uma por agregado; as que sobram (a carga das transações e dos lançamentos
 * repetida entre o antes, a gravação e o depois, a releitura depois de cada {@code save}) são das etapas seguintes.
 */
class UndoBatchFlowTest extends ClassificationFlowTest {

	/** As leituras de um agregado por vez que o desfazer deixa de fazer. */
	private static final List<String> ONE_BY_ONE = List.of(
			// o estado de agora, um por vez
			"t.id = ?", "FROM account WHERE id = ?", "p.id = ?", "FROM rule WHERE id = ?",
			"FROM review_mark WHERE transaction_id = ?",
			// os fatos que a referência não tem, e a conta "A classificar" a cada um
			"x.id = ?", "WHERE system_code IN",
			// as conferências do que sai e do que volta
			"FROM rule WHERE payee_id = ?", "FROM entry WHERE account_id = ?", "FROM account WHERE parent_id = ?",
			"length(name) = ?", "balance_assertion WHERE account_id = ?",
			// a alteração e o encadeamento dela
			"FROM change_set b WHERE b.id");

	/**
	 * As que o {@code save} de conta, favorecido e regra ainda faz ao recriar (relê o gravado pelo id, uma vez por
	 * gravação, etapa 7 do plano): o mesmo SQL do estado de agora um por vez, que o desfazer da criação (só apaga)
	 * prova que saiu.
	 */
	private static final List<String> SAVE_REREAD = List.of("FROM account WHERE id = ?", "p.id = ?",
			"FROM rule WHERE id = ?");

	@Autowired
	ChangeRecorder recorder;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	UndoChangeSetUseCase undo;

	@Autowired
	CreateAccountUseCase accounts;

	@Autowired
	EditPayeesUseCase payees;

	@Test
	void undoingAndRedoingACadastroReadsEachKindOnce() {
		long changeSetId = inOneChangeSet(ChangeCause.ACCOUNTS, () -> {
			long food = accounts.execute(command("Comida", null)).value().id();
			long market = accounts.execute(command("Mercado do bairro", food)).value().id();
			long bakery = accounts.execute(command("Padaria", food)).value().id();
			Payee ze = payees.createForName("Loja do Zé").value();
			Payee ana = payees.createForName("Ana Doceira").value();
			payees.alwaysTo(ze, Optional.empty(), market);
			payees.alwaysTo(ana, Optional.empty(), bakery);
		});

		long undone = undoing(changeSetId);
		assertThat(categoryNames()).doesNotContain("Comida", "Mercado do bairro", "Padaria");
		assertThat(payees()).noneMatch(p -> p.get("name").asString().equals("LOJA DO ZE"));

		undoing(undone, SAVE_REREAD);
		assertThat(categoryNames()).contains("Comida", "Mercado do bairro", "Padaria");
		assertThat(payees()).anyMatch(p -> p.get("name").asString().equals("LOJA DO ZE"));
	}

	@Test
	void undoingAndRedoingAClassificationReadsTheTransactionsOnce() {
		long checking = checking("Conta do desfazer");
		long food = category("Feira");
		long first = pix(checking, "-15.00", "2026-08-03", "Hortifruti").get("id").asLong();
		pix(checking, "-40.00", "2026-08-04", "Hortifruti");
		pix(checking, "-9.00", "2026-08-05", "Hortifruti");

		long changeSetId = inOneChangeSet(ChangeCause.PAYEES,
				() -> payees.alwaysTo(payees.createForName("Hortifruti").value(), Optional.empty(), food));
		assertThat(counterAccount(transaction(first))).isEqualTo(food);

		long undone = undoing(changeSetId);
		assertThat(pending(transaction(first))).isTrue();

		undoing(undone);
		assertThat(counterAccount(transaction(first))).isEqualTo(food);
	}

	@Test
	void redoingACadastroChecksTheAccountsOfAllItsRulesInOneRead() {
		// contas, depois favorecido e regra alternados: refazer restaura as contas e então um trecho de regras entre
		// cada favorecido, e cada trecho conferia as contas das suas regras numa leitura (#565, etapa 7)
		long changeSetId = inOneChangeSet(ChangeCause.ACCOUNTS, () -> {
			long market = accounts.execute(command("Feira livre", null)).value().id();
			long sweets = accounts.execute(command("Confeitaria", null)).value().id();
			long fruit = accounts.execute(command("Frutas", null)).value().id();
			payees.alwaysTo(payees.createForName("Barraca do Tio").value(), Optional.empty(), market);
			payees.alwaysTo(payees.createForName("Doces da Bia").value(), Optional.empty(), sweets);
			payees.alwaysTo(payees.createForName("Pomar do Rio").value(), Optional.empty(), fruit);
		});
		long undone = undoing(changeSetId);

		List<Finding> redo = findingsOfUndoing(undone);

		assertThat(redo).extracting(Finding::what).noneMatch(what -> what.contains("FROM account WHERE id IN"));
		assertThat(categoryNames()).contains("Feira livre", "Confeitaria", "Frutas");
	}

	/** Roda o trabalho numa alteração só e devolve o id dela. */
	private long inOneChangeSet(ChangeCause cause, Runnable work) {
		tx.executeWithoutResult(status -> recorder.within(cause, work));
		return recorder.lastChangeSetId();
	}

	/** Desfaz a alteração numa unidade de trabalho, confere que nada se lê um por um e devolve a do desfazer. */
	private long undoing(long changeSetId) {
		return undoing(changeSetId, List.of());
	}

	/** Os achados de comando repetido de desfazer a alteração numa unidade de trabalho. */
	private List<Finding> findingsOfUndoing(long changeSetId) {
		WorkUnit unit = WorkUnit.open("desfazer");
		try {
			assertThat(undo.execute(changeSetId)).isNotNull();
		}
		finally {
			unit.close();
		}
		return RepeatedStatementSensor.findings(unit);
	}

	/** Idem, sem olhar as leituras de {@code ignored}. */
	private long undoing(long changeSetId, List<String> ignored) {
		Long undoId;
		WorkUnit unit = WorkUnit.open("desfazer");
		try {
			undoId = undo.execute(changeSetId);
		}
		finally {
			unit.close();
		}
		List<Finding> repeated = RepeatedStatementSensor.findings(unit)
			.stream()
			.filter(finding -> ONE_BY_ONE.stream()
				.filter(read -> !ignored.contains(read))
				.anyMatch(finding.what()::contains))
			.toList();
		assertThat(repeated).isEmpty();
		assertThat(undoId).isNotNull();
		return undoId;
	}

	private List<String> categoryNames() {
		return list(api().get("/api/accounts").ok()).stream().map(a -> a.get("name").asString()).toList();
	}

	private static CreateAccountUseCase.Command command(String name, Long parentId) {
		return new CreateAccountUseCase.Command(name, AccountType.CATEGORY, AccountClass.EXPENSE, parentId, null, null,
				null);
	}
}
