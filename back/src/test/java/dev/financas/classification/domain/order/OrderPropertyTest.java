package dev.financas.classification.domain.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Invariante: depois do desempate, cada pedido (Message-ID) fica "achou" para no máximo uma transação. */
class OrderPropertyTest {

	@Property
	void eachOrderEndsWithAtMostOneTransaction(@ForAll("claims") List<Claim> claims) {
		List<SearchOutcome> resolved = OrderMatching.resolve(claims);

		assertThat(resolved).hasSameSizeAs(claims);
		Map<String, Integer> byMessage = new HashMap<>();
		for (SearchOutcome outcome : resolved) {
			if (outcome instanceof SearchOutcome.Found found) {
				byMessage.merge(found.read().messageId(), 1, Integer::sum);
			}
		}
		assertThat(byMessage.values()).allMatch(count -> count == 1);
	}

	@Provide
	Arbitrary<List<Claim>> claims() {
		Arbitrary<Integer> day = Arbitraries.integers().between(0, 6);
		Arbitrary<Integer> message = Arbitraries.integers().between(0, 2);
		Arbitrary<Claim> claim = Arbitraries.integers().between(0, 3).flatMap(kind -> day.flatMap(d -> message.map(m -> {
			LocalDate date = LocalDate.parse("2026-09-25").plusDays(d);
			if (kind == 0) {
				return new Claim(0, date, new SearchOutcome.Nothing());
			}
			Order order = new Order("Loja", null, LocalDate.parse("2026-09-28"), new BigDecimal("10.00"), null,
					List.of("Item"));
			return new Claim(0, date, new SearchOutcome.Found(new ReadOrder(order, "t", "<" + m + ">")));
		})));
		return claim.list().ofMaxSize(8).map(list -> {
			List<Claim> numbered = new ArrayList<>();
			for (int i = 0; i < list.size(); i++) {
				Claim c = list.get(i);
				numbered.add(new Claim(i + 1, c.date(), c.outcome()));
			}
			return numbered;
		});
	}
}
