package dev.financas.ledger.domain.transaction;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.account.SystemAccount;

/**
 * Deriva as partes de uma transação e a natureza de cada uma (ADR-0014, item 5):
 * <ul>
 * <li>cada contrapartida é uma parte, pela classe da sua conta;</li>
 * <li>o que os fatos trocam entre si (o menor entre o que entra e o que sai) é outra: estorno na
 * mesma conta, pagamento de dívida do ativo para o passivo, transferência nos demais casos.</li>
 * </ul>
 */
final class NatureRules {

	private NatureRules() {
	}

	static List<NaturePart> partsOf(List<Entry> facts, List<Entry> counters) {
		List<NaturePart> parts = new ArrayList<>();
		for (Entry counter : counters) {
			parts.add(new NaturePart(natureOfCounter(counter, facts), counter.amount().abs()));
		}
		BigDecimal in = Money.ZERO;
		BigDecimal out = Money.ZERO;
		for (Entry fact : facts) {
			if (fact.amount().signum() > 0) {
				in = in.add(fact.amount());
			}
			else {
				out = out.subtract(fact.amount());
			}
		}
		BigDecimal between = in.min(out);
		if (between.signum() > 0) {
			parts.add(new NaturePart(natureBetweenFacts(facts), between));
		}
		return parts;
	}

	private static Nature natureOfCounter(Entry counter, List<Entry> facts) {
		AccountRef account = counter.account();
		if (account.isSystem(SystemAccount.SUSPENSE)) {
			return Nature.PENDING;
		}
		return switch (account.klass()) {
			case EXPENSE -> counter.amount().signum() > 0 ? Nature.EXPENSE : Nature.REFUND;
			case INCOME -> Nature.INCOME;
			case EQUITY -> Nature.ADJUSTMENT;
			case LIABILITY -> counter.amount().signum() > 0 && anyIn(facts, AccountClass.ASSET) ? Nature.DEBT_PAYMENT
					: Nature.TRANSFER;
			case ASSET -> Nature.TRANSFER;
		};
	}

	private static Nature natureBetweenFacts(List<Entry> facts) {
		long accounts = facts.stream().map(fact -> fact.account().id()).distinct().count();
		if (accounts == 1) {
			return Nature.REVERSAL;
		}
		boolean liabilityPaid = facts.stream()
			.anyMatch(fact -> fact.account().klass() == AccountClass.LIABILITY && fact.amount().signum() > 0);
		return liabilityPaid && anyIn(facts, AccountClass.ASSET) ? Nature.DEBT_PAYMENT : Nature.TRANSFER;
	}

	private static boolean anyIn(List<Entry> facts, AccountClass klass) {
		return facts.stream().anyMatch(fact -> fact.account().klass() == klass);
	}
}
