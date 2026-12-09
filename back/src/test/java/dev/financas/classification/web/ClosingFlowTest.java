package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.balance.AnchorsUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase;
import dev.financas.ledger.application.transaction.SourceFactsUseCase.Fact;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * O fim de uma alteração lê cada coisa uma vez (#565, etapa 2): a classificação ({@code ClassifyOnChangeSetClose}) não
 * remonta o classificador, não relê as transações tocadas nem pede o lote vazio depois do último, e o saldo de abertura
 * lê as âncoras das contas tocadas numa leitura só. A unidade de trabalho abre só em volta dos que fecham a alteração:
 * o que o caso de uso lê antes não conta.
 *
 * Olha as leituras que a etapa tira; as que sobram no fim da alteração (a releitura do {@code saveAll}, a carga dos
 * lançamentos de cada consulta de transações) são das etapas seguintes do plano.
 */
class ClosingFlowTest extends ClassificationFlowTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 5);

	/** As leituras do fim da alteração que esta etapa deixa em uma: o classificador, os lotes, as resoluções, as âncoras. */
	private static final List<String> READ_ONCE = List.of(
			// o classificador: favorecidos, regras candidatas, contas de sistema e citadas, nomes de empresa
			"FROM payee p", "FROM rule", "FROM account WHERE system_code IN", "FROM account WHERE id IN",
			"FROM company WHERE cnpj IN",
			// os lotes de todas e das pendentes (o vazio depois do último)
			"b.id > ?", "x.transaction_id > ?",
			// as resoluções gravadas e as âncoras
			"FROM transaction_resolution WHERE transaction_id IN", "FROM balance_assertion");

	@Autowired
	ChangeRecorder recorder;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	SourceFactsUseCase facts;

	@Autowired
	EditPayeesUseCase payees;

	@Autowired
	AnchorsUseCase anchors;

	@Test
	void arrivalsAreClassifiedWithOneClassifierAndOneReadOfTheTouched() {
		long checking = checking("Conta das chegadas");
		long food = category("Lanches");
		createRule(Map.of("counterpartyOp", "IS", "counterpartyText", "Loja do Zé", "counterAccountId", food)).ok();
		pix(checking, "-22.57", "2026-08-05", "Loja do Zé");

		List<Finding> repeated = closing(ChangeCause.SYNC, () -> {
			facts.arrive(checking, fact("-30.00", Channel.PIX, "PIX ENVIADO", "Loja do Zé"), null);
			facts.arrive(checking, fact("-12.00", Channel.PIX, "PIX ENVIADO", "Padaria"), null);
			facts.arrive(checking, fact("100.00", Channel.PIX, "PIX RECEBIDO", "Fulano"), null);
			facts.arrive(checking, fact("22.57", Channel.REVERSAL, "PIX DEVOLVIDO", "LOJA DO ZE"), null);
		});

		assertThat(repeated).isEmpty();
	}

	@Test
	void aChangedCadastroReappliesAndRefreshesInOnePass() {
		long checking = checking("Conta do cadastro");
		pix(checking, "-15.00", "2026-08-03", "Mercado");
		pix(checking, "-40.00", "2026-08-04", "Farmácia");

		List<Finding> repeated = closing(ChangeCause.PAYEES, () -> {
			payees.createForName("Mercado");
			facts.arrive(checking, fact("-9.00", Channel.PIX, "PIX ENVIADO", "Mercado"), null);
		});

		assertThat(repeated).isEmpty();
	}

	@Test
	void theOpeningBalancesReadTheAnchorsOfTheTouchedAccountsOnce() {
		long santander = checking("Santander");
		long itau = checking("Itaú");
		long nubank = checking("Nubank");
		anchors.record(santander, DAY, new BigDecimal("1000.00"));

		List<Finding> repeated = closing(ChangeCause.SYNC, () -> {
			facts.arrive(santander, fact("-30.00", Channel.PIX, "PIX ENVIADO", "Loja"), null);
			facts.arrive(itau, fact("-12.00", Channel.PIX, "PIX ENVIADO", "Padaria"), null);
			facts.arrive(nubank, fact("-5.00", Channel.PIX, "PIX ENVIADO", "Banca"), null);
		});

		assertThat(repeated).isEmpty();
	}

	/**
	 * Roda o trabalho numa alteração (os casos de uso entram nela) e devolve os comandos repetidos do fim dela: a
	 * unidade abre depois do trabalho, então só os {@code ChangeSetClosing} (e a gravação da alteração) caem nela.
	 */
	private List<Finding> closing(ChangeCause cause, Runnable work) {
		AtomicReference<WorkUnit> unit = new AtomicReference<>();
		try {
			tx.executeWithoutResult(status -> recorder.within(cause, () -> {
				work.run();
				unit.set(WorkUnit.open("fim da alteração"));
			}));
		}
		finally {
			if (unit.get() != null) {
				unit.get().close();
			}
		}
		assertThat(unit.get().executions()).isNotEmpty();
		return RepeatedStatementSensor.findings(unit.get())
			.stream()
			.filter(finding -> READ_ONCE.stream().anyMatch(finding.what()::contains))
			.toList();
	}

	private static Fact fact(String amount, Channel channel, String description, String name) {
		return new Fact(new BigDecimal(amount), DAY.plusDays(2), EntryStatus.POSTED, channel, description,
				new ReportedCounterparty(name, null, PersonType.COMPANY, null));
	}
}
