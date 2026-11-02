package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.List;
import java.util.Properties;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import net.jqwik.api.Assume;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/** A assinatura e o esqueleto mascarado dos emails (ADR-0042, etapa 6). */
class LayoutSkeletonTest {

	private static final List<String> FIXTURES = List.of("banco-aviso", "generico-sem-total", "generico",
			"google-play-cancelamento", "google-play", "ingresso", "mercado-livre-entrega", "mercado-livre-parcelado",
			"mercado-livre", "shopify-envio", "shopify", "sympla-lembrete", "sympla", "vtex");

	private static final List<String> LABELS = List.of("Total", "Você comprou", "R$");

	private static String html(String fixture) {
		try (InputStream in = LayoutSkeletonTest.class.getResourceAsStream("/pedidos/" + fixture + ".eml")) {
			return ImapMailbox.html(new MimeMessage(Session.getInstance(new Properties()), in));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void theSameMarkupWithOtherTextHasTheSameSignature() {
		String one = "<html><body><table class=\"a b\"><tr><td>Maria pagou R$ 10,00</td></tr></table></body></html>";
		String other = "<html><body><table class=\"a b\" id=\"x\"><tr><td>Outro texto</td></tr></table></body></html>";

		assertThat(LayoutSignature.of(one)).isEqualTo(LayoutSignature.of(other)).hasSize(16).matches("[0-9a-f]{16}");
	}

	@Test
	void anExtraTableOrAnotherClassChangesTheSignature() {
		String base = "<body><table class=\"a\"><tr><td>x</td></tr></table></body>";

		assertThat(LayoutSignature.of(base + "<table><tr><td>y</td></tr></table>")).isNotEqualTo(LayoutSignature.of(base));
		assertThat(LayoutSignature.of(base.replace("class=\"a\"", "class=\"b\""))).isNotEqualTo(LayoutSignature.of(base));
	}

	@Test
	void scriptsAndStylesDoNotCountInTheSignature() {
		String base = "<body><p>x</p></body>";

		assertThat(LayoutSignature.of("<body><style>p{}</style><p>x</p><script>1</script></body>"))
			.isEqualTo(LayoutSignature.of(base));
	}

	@Test
	void theMaskKeepsOnlyTheDeclaredLabels() {
		assertThat(LayoutSkeleton.mask("Total R$ 1.234,56 para João Silva em 12/03", LABELS))
			.isEqualTo("Total R$ 9.999,99 aaaa Aaaa Aaaaa aa 99/99");
		assertThat(LayoutSkeleton.mask("Totalizado: Você comprou açúcar", LABELS))
			.isEqualTo("Aaaaaaaaaa: Você comprou aaaaaa");
	}

	@Test
	void theSkeletonHasTheSignatureOfTheOriginalAndNoAttributesButClasses() {
		for (String fixture : FIXTURES) {
			String original = html(fixture);
			String skeleton = LayoutSkeleton.of(original, LABELS);

			assertThat(LayoutSignature.of(skeleton)).as(fixture).isEqualTo(LayoutSignature.of(original));
			assertThat(skeleton).as(fixture).doesNotContain("href=", "src=", "alt=", "title=", "data-", "<script",
					"<style", "<!--");
		}
	}

	@Test
	void noFixtureSkeletonLeaksFourCharactersOfTheOriginalText() {
		for (String fixture : FIXTURES) {
			String original = html(fixture);
			String text = Jsoup.parse(original).body().wholeText();
			String masked0 = Jsoup.parse(LayoutSkeleton.of(original, LABELS)).body().wholeText();
			String masked = masked0;
			String unlabelled = text;
			for (String label : LABELS) {
				unlabelled = unlabelled.replace(label, "\u0000".repeat(label.length()));
				masked = masked.replace(label, "\u0001".repeat(label.length()));
			}
			for (int i = 0; i + 4 <= unlabelled.length(); i++) {
				String window = unlabelled.substring(i, i + 4);
				// só conta o trecho com letra ou dígito que a máscara trocaria (a, A e 9 ficam iguais)
				if (window.codePoints().anyMatch(cp -> Character.isLetterOrDigit(cp) && cp != 'a' && cp != 'A' && cp != '9')) {
					assertThat(masked).as(fixture + ": " + window).doesNotContain(window);
				}
			}
		}
	}

	@Property
	void maskedTextHasOnlyLowerAAndUpperAAndNines(@ForAll String text) {
		Assume.that(!text.contains("Total") && !text.contains("R$"));

		String masked = LayoutSkeleton.mask(text, List.of("Total", "R$"));

		masked.codePoints()
			.filter(Character::isLetterOrDigit)
			.forEach(cp -> assertThat(cp).isIn((int) 'a', (int) 'A', (int) '9'));
		assertThat(masked.codePointCount(0, masked.length())).isEqualTo(text.codePointCount(0, text.length()));
	}
}
