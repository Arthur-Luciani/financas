package dev.financas.boot.infra.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Instantes de registro vão para o SQLite como texto de largura fixa: a ordem do texto é a ordem
 * do tempo ({@code ORDER BY}, {@code MAX}, comparações no SQL), e o valor volta igual.
 */
class InstantAsTextPropertyTest {

	@Property
	void textOrderIsTimeOrder(@ForAll("instants") Instant a, @ForAll("instants") Instant b) {
		String textA = JdbcConfig.InstantToTextConverter.INSTANCE.convert(a);
		String textB = JdbcConfig.InstantToTextConverter.INSTANCE.convert(b);

		assertThat(Integer.signum(textA.compareTo(textB))).isEqualTo(Integer.signum(a.compareTo(b)));
	}

	@Property
	void roundTrips(@ForAll("instants") Instant instant) {
		String text = JdbcConfig.InstantToTextConverter.INSTANCE.convert(instant);

		assertThat(JdbcConfig.TextToInstantConverter.INSTANCE.convert(text)).isEqualTo(instant);
	}

	/** De 2000 a 2100, com segundos inteiros, milissegundos ou nanossegundos. */
	@Provide
	Arbitrary<Instant> instants() {
		Arbitrary<Long> seconds = Arbitraries.longs()
			.between(Instant.parse("2000-01-01T00:00:00Z").getEpochSecond(),
					Instant.parse("2100-01-01T00:00:00Z").getEpochSecond());
		Arbitrary<Integer> nanos = Arbitraries.oneOf(Arbitraries.just(0),
				Arbitraries.integers().between(0, 999).map(ms -> ms * 1_000_000),
				Arbitraries.integers().between(0, 999_999_999));
		return seconds.flatMap(s -> nanos.map(n -> Instant.ofEpochSecond(s, n)));
	}
}
