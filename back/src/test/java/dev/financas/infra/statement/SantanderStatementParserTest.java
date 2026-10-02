package dev.financas.infra.statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.application.statement.UnreadableStatementException;
import dev.financas.domain.statement.ParsedStatement;
import dev.financas.domain.statement.StatementLine;
import dev.financas.domain.transaction.TransactionKind;

class SantanderStatementParserTest {

	private final SantanderStatementParser parser = new SantanderStatementParser();

	@Test
	void readsHeaderAndBalances() {
		ParsedStatement statement = parser.parse(SantanderFixture.AUGUST_2026);

		assertThat(statement.account()).isEqualTo("santander:1234/01.000000-1");
		assertThat(statement.period()).isEqualTo(YearMonth.of(2026, 8));
		assertThat(statement.openingBalance()).isEqualByComparingTo("1000.00");
		assertThat(statement.closingBalance()).isEqualByComparingTo("2850.10");
		assertThat(statement.checkBalances().ok()).isTrue();
	}

	@Test
	void readsEachMovementWithKindCounterpartyAndSign() {
		List<StatementLine> lines = parser.parse(SantanderFixture.AUGUST_2026).lines();

		assertThat(lines).hasSize(6);

		StatementLine debit = lines.get(0);
		assertThat(debit.postingDate()).isEqualTo(LocalDate.of(2026, 8, 3));
		assertThat(debit.purchaseDate()).isEqualTo(LocalDate.of(2026, 8, 2));
		assertThat(debit.kind()).isEqualTo(TransactionKind.DEBIT_CARD);
		assertThat(debit.counterparty()).isEqualTo("MERCADO EXEMPLO");
		assertThat(debit.documentNumber()).isEqualTo("123456");
		assertThat(debit.amount()).isEqualByComparingTo("-50.00");
		assertThat(debit.balanceAfter()).isEqualByComparingTo("950.00");
		// o texto original fica guardado como saiu do PDF (ADR-0010)
		assertThat(debit.rawText())
			.isEqualTo("03/08 DEBITO VISA ELECTRON BRASIL\n02/08 MERCADO EXEMPLO\n123456 50,00- 950,00");

		StatementLine singleLinePix = lines.get(1);
		assertThat(singleLinePix.postingDate()).isEqualTo(LocalDate.of(2026, 8, 5));
		assertThat(singleLinePix.kind()).isEqualTo(TransactionKind.PIX_SENT);
		assertThat(singleLinePix.counterparty()).isEqualTo("Pessoa Exemplo");
		assertThat(singleLinePix.documentNumber()).isNull();
		assertThat(singleLinePix.balanceAfter()).isNull();

		StatementLine yield = lines.get(2);
		assertThat(yield.postingDate()).isEqualTo(LocalDate.of(2026, 8, 5));
		assertThat(yield.kind()).isEqualTo(TransactionKind.INVESTMENT_YIELD);
		assertThat(yield.amount()).isEqualByComparingTo("0.10");

		StatementLine salaryAfterPageBreak = lines.get(3);
		assertThat(salaryAfterPageBreak.kind()).isEqualTo(TransactionKind.TRANSFER_RECEIVED);
		assertThat(salaryAfterPageBreak.counterparty()).isEqualTo("FULANO DE TAL");
		assertThat(salaryAfterPageBreak.amount()).isEqualByComparingTo("2000.00");
		// o cabecalho da pagina nova nao entra no texto original
		assertThat(salaryAfterPageBreak.rawText())
			.isEqualTo("06/08 TED CONTA SALARIO\nFULANO DE TAL\n- 2.000,00 2.850,10");

		assertThat(lines.get(4).kind()).isEqualTo(TransactionKind.PIX_SENT);
		assertThat(lines.get(4).counterparty()).isEqualTo("LOJA EXEMPLO LTDA");
		assertThat(lines.get(5).kind()).isEqualTo(TransactionKind.PIX_RETURNED);
		assertThat(lines.get(5).postingDate()).isEqualTo(LocalDate.of(2026, 8, 10));
	}

	@Test
	void missingLineIsCaughtByBalanceCheckOnTheRightDay() {
		String withoutPix = SantanderFixture.AUGUST_2026.replace("05/08 PIX ENVIADO Pessoa Exemplo - 100,00-\n",
				"05/08 ");
		ParsedStatement statement = parser.parse(withoutPix);

		assertThat(statement.checkBalances().ok()).isFalse();
		assertThat(statement.checkBalances().difference()).isEqualByComparingTo(new BigDecimal("-100.00"));
		assertThat(statement.checkBalances().firstMismatchDate()).isEqualTo(LocalDate.of(2026, 8, 5));
	}

	@Test
	void rejectsTextThatIsNotASantanderStatement() {
		assertThatThrownBy(() -> parser.parse("Nota fiscal eletronica\nTotal 10,00"))
			.isInstanceOf(UnreadableStatementException.class);
	}

	@Test
	void parsesBrazilianMoney() {
		assertThat(SantanderStatementParser.parseMoney("28.477,60")).isEqualByComparingTo("28477.60");
		assertThat(SantanderStatementParser.parseMoney("9,90-")).isEqualByComparingTo("-9.90");
		assertThat(SantanderStatementParser.parseMoney("9.459,00-")).isEqualByComparingTo("-9459.00");
	}
}
