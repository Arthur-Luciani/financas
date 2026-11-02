package dev.financas.classification.domain.order;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Qual dos pedidos lidos é o do gasto (ADR-0042, item 3).
 *
 * Heurística: o pedido casado com o gasto pelo valor e pela data (docs/heuristicas.md). Vale o pedido cujo total
 * (ou parcela) é igual ao valor do gasto, dentre os emails da janela de datas; dois pedidos válidos são ambíguos e
 * nada é dado; o mesmo pedido disputado por duas transações fica com a de data mais perto, e à mesma distância as
 * duas ficam ambíguas.
 */
public final class OrderMatching {

	private OrderMatching() {
	}

	/** O resultado da busca de um gasto de {@code value}, dados os pedidos lidos dos emails achados. */
	public static SearchOutcome match(BigDecimal value, List<ReadOrder> reads) {
		Map<String, ReadOrder> valid = new LinkedHashMap<>();
		for (ReadOrder read : reads) {
			if (read.order().costs(value)) {
				valid.putIfAbsent(read.messageId(), read);
			}
		}
		return switch (valid.size()) {
			case 0 -> new SearchOutcome.Nothing();
			case 1 -> new SearchOutcome.Found(valid.values().iterator().next());
			default -> new SearchOutcome.Ambiguous();
		};
	}

	/** O desempate: o resultado de cada disputa, na ordem das {@code claims}. */
	public static List<SearchOutcome> resolve(List<Claim> claims) {
		Map<String, List<Integer>> byMessage = new LinkedHashMap<>();
		for (int i = 0; i < claims.size(); i++) {
			if (claims.get(i).outcome() instanceof SearchOutcome.Found found) {
				byMessage.computeIfAbsent(found.read().messageId(), key -> new ArrayList<>()).add(i);
			}
		}
		List<SearchOutcome> resolved = new ArrayList<>(claims.stream().map(Claim::outcome).toList());
		for (List<Integer> contenders : byMessage.values()) {
			if (contenders.size() > 1) {
				settle(claims, contenders, resolved);
			}
		}
		return resolved;
	}

	private static void settle(List<Claim> claims, List<Integer> contenders, List<SearchOutcome> resolved) {
		long best = Long.MAX_VALUE;
		int winner = -1;
		boolean tie = false;
		for (int index : contenders) {
			Claim claim = claims.get(index);
			Order order = ((SearchOutcome.Found) claim.outcome()).read().order();
			long distance = Math.abs(ChronoUnit.DAYS.between(order.date(), claim.date()));
			if (distance < best) {
				best = distance;
				winner = index;
				tie = false;
			}
			else if (distance == best) {
				tie = true;
			}
		}
		for (int index : contenders) {
			if (tie || index != winner) {
				resolved.set(index, new SearchOutcome.Ambiguous());
			}
		}
	}
}
