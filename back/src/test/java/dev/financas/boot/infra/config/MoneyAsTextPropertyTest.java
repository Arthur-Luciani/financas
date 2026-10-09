package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.BigRange;
import net.jqwik.api.constraints.Scale;

/**
 * Dinheiro vai para o SQLite como texto decimal e volta igual, com a mesma escala: nenhum valor
 * passa por ponto flutuante. Também é o exemplo de teste de propriedade (jqwik) rodando no
 * {@code mvn install}.
 */
class MoneyAsTextPropertyTest {

	@Property
	void moneyRoundTripsThroughTextWithItsScale(
			@ForAll @BigRange(min = "-100000000", max = "100000000") @Scale(2) BigDecimal amount) {
		String text = JdbcConfig.BigDecimalToTextConverter.INSTANCE.convert(amount);
		BigDecimal back = JdbcConfig.TextToBigDecimalConverter.INSTANCE.convert(text);

		assertThat(back).isEqualTo(amount).hasScaleOf(amount.scale());
		assertThat(text).doesNotContainIgnoringCase("e");
	}
}
