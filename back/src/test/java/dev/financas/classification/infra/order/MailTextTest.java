package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MailTextTest {

	@Test
	void aSupAfterADigitBecomesTheCents() {
		assertThat(MailText.of("<p>Total R$ 37<sup>48</sup></p>")).isEqualTo("Total R$ 37,48");
	}

	@Test
	void anEmptyDecimalSeparatorBetweenTheFractionAndTheCentsBecomesAComma() {
		String html = "<p>Total R$ <span class=\"price-tag-fraction\">37</span>"
				+ "<span class=\"price-tag-decimal-separator\" style=\"font-size: 0;\"></span>"
				+ "<span class=\"price-tag-cents\">48</span></p>";

		assertThat(MailText.of(html)).isEqualTo("Total R$ 37,48");
	}

	@Test
	void anEmptyDecimalSeparatorWithoutDigitsOnBothSidesIsLeftAlone() {
		String html = "<p>Frete <span class=\"price-tag-decimal-separator\"></span>grátis</p>";

		assertThat(MailText.of(html)).isEqualTo("Frete grátis");
	}

	@Test
	void aSupAfterALetterStaysAsItIs() {
		assertThat(MailText.of("<p>Nota<sup>1</sup> do pedido</p>")).isEqualTo("Nota1 do pedido");
	}

	@Test
	void aSupThatIsNotTwoDigitsAfterADigitIsLeftAlone() {
		assertThat(MailText.of("<p>Área 12 m<sup>2</sup> e item 3<sup>*</sup> e 1234<sup>1</sup></p>"))
			.isEqualTo("Área 12 m2 e item 3* e 12341");
	}

	@Test
	void breaksAndBlocksBecomeLines() {
		assertThat(MailText.of("<div>Olá<br>Pedido</div><p>Item A</p><table><tr><td>Item</td><td>B</td></tr></table>"))
			.isEqualTo("Olá\nPedido\nItem A\nItem B");
	}

	@Test
	void nonBreakingSpacesAndRunsOfSpacesCollapse() {
		assertThat(MailText.of("<p>R$&nbsp;42,90   total</p>")).isEqualTo("R$ 42,90 total");
	}

	@Test
	void scriptsAndStylesAreDropped() {
		assertThat(MailText.of("<html><head><title>x</title><style>p{}</style></head><body><p>Oi</p><script>a()</script></body></html>"))
			.isEqualTo("Oi");
	}

	@Test
	void plainTextKeepsItsLines() {
		assertThat(MailText.ofPlain("Linha 1  \n\n  Linha 2")).isEqualTo("Linha 1\nLinha 2");
	}

	@Test
	void theTextIsCutAtTheLimit() {
		assertThat(MailText.of("<p>" + "a".repeat(MailText.MAX_CHARS + 500) + "</p>")).hasSize(MailText.MAX_CHARS);
	}
}
