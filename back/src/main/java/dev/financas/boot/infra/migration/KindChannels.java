package dev.financas.boot.infra.migration;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.Channel;

/**
 * Os tipos do app antigo (o vocabulário do Santander) como meios do Livro (ADR-0014, item 5): a
 * tradução da fonte fica na infra, como a do Pluggy. A direção que o tipo trazia ({@code PIX_SENT} é
 * saída) vira a condição de direção quando todos os tipos têm a mesma.
 *
 * @param channels  os meios; vazio = qualquer
 * @param direction a direção que os tipos implicam; nula se nenhuma ou mais de uma
 */
record KindChannels(Set<Channel> channels, Direction direction) {

	public KindChannels {
		channels = Set.copyOf(channels);
	}

	static KindChannels of(Set<String> kinds) {
		Set<Channel> channels = EnumSet.noneOf(Channel.class);
		Set<Direction> directions = new HashSet<>();
		boolean anyDirection = false;
		for (String kind : kinds) {
			channels.add(channel(kind));
			Direction direction = direction(kind);
			if (direction == null) {
				anyDirection = true;
			}
			else {
				directions.add(direction);
			}
		}
		Direction implied = !anyDirection && directions.size() == 1 ? directions.iterator().next() : null;
		return new KindChannels(channels, implied);
	}

	private static Channel channel(String kind) {
		return switch (kind) {
			case "DEBIT_CARD" -> Channel.DEBIT;
			case "PIX_SENT", "PIX_RECEIVED" -> Channel.PIX;
			case "PIX_RETURNED" -> Channel.REVERSAL;
			case "TRANSFER_SENT", "TRANSFER_RECEIVED" -> Channel.TED;
			case "BILL_PAYMENT" -> Channel.BOLETO;
			case "INVESTMENT_YIELD" -> Channel.YIELD;
			default -> Channel.OTHER;
		};
	}

	private static Direction direction(String kind) {
		return switch (kind) {
			case "PIX_SENT", "TRANSFER_SENT", "BILL_PAYMENT" -> Direction.OUT;
			case "PIX_RECEIVED", "PIX_RETURNED", "TRANSFER_RECEIVED", "INVESTMENT_YIELD" -> Direction.IN;
			default -> null;
		};
	}
}
