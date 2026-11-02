package dev.financas.classification.domain.order;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Qual dos pedidos lidos é o do gasto (ADR-0042, item 3, e ADR-0044, item 1).
 *
 * Heurística: o pedido casado com o gasto pelo valor no texto e pelo nome (docs/heuristicas.md). Os pedidos que chegam
 * aqui já citam o valor do gasto e o modelo disse que são pedido; se todos dão o mesmo nome, vale o email mais antigo
 * (o mesmo pedido chega em vários emails: compra, nota fiscal, envio), e nomes diferentes são ambíguos; o mesmo
 * pedido disputado por duas transações fica com a de data mais perto, e à mesma distância as duas ficam ambíguas.
 */
public final class OrderMatching {

	private OrderMatching() {
	}

	/** O resultado da busca de um gasto, dados os pedidos lidos dos emails que passaram nas duas provas. */
	public static SearchOutcome match(List<ReadOrder> reads) {
		Map<String, ReadOrder> byMessage = new LinkedHashMap<>();
		for (ReadOrder read : reads) {
			byMessage.putIfAbsent(read.messageId(), read);
		}
		if (byMessage.isEmpty()) {
			return new SearchOutcome.Nothing();
		}
		long names = byMessage.values().stream().map(read -> read.order().name()).distinct().count();
		if (names > 1) {
			return new SearchOutcome.Ambiguous();
		}
		ReadOrder oldest = byMessage.values()
			.stream()
			.min(Comparator.comparing((ReadOrder read) -> read.order().date()).thenComparing(ReadOrder::messageId))
			.orElseThrow();
		return new SearchOutcome.Found(oldest);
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
