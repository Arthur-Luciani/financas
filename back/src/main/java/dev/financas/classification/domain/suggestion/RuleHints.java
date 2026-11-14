package dev.financas.classification.domain.suggestion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Os favorecidos que pedem uma regra (ADR-0039): nos últimos {@value #WINDOW_DAYS} dias, {@value #MIN_MANUAL}
 * ou mais transações classificadas à mão e um destes sinais, o primeiro que valer sendo o motivo:
 *
 * <ol>
 * <li><b>Categorias diferentes</b> ({@link Signal#MIXED_CATEGORIES}): as classificadas à mão foram para 2 ou
 * mais contas.</li>
 * <li><b>Mesmo valor repetido</b> ({@link Signal#REPEATED_AMOUNT}): {@value #MIN_MANUAL} ou mais com o mesmo
 * valor, e outra do favorecido na janela com valor diferente.</li>
 * <li><b>Muitas trocas à mão</b> ({@link Signal#OVERRIDDEN}): o favorecido tem regra de categoria, e
 * {@value #MIN_MANUAL} ou mais foram trocadas à mão para outra conta.</li>
 * </ol>
 *
 * Não pede regra o "sou eu", nem o caso em que as regras de hoje já dão a conta que a pessoa escolheu a todas
 * as transações contadas; o motivo dispensado deixa o próximo sinal valer.
 *
 * <p>
 * Heurística: os três sinais e os limiares de 3 transações e 90 dias (docs/heuristicas.md).
 */
public final class RuleHints {

	/** A janela, em dias, contando hoje e os anteriores. */
	public static final int WINDOW_DAYS = 90;

	/** Transações classificadas à mão a partir das quais vale olhar os sinais. */
	public static final int MIN_MANUAL = 3;

	public enum Signal {
		MIXED_CATEGORIES, REPEATED_AMOUNT, OVERRIDDEN
	}

	/**
	 * O que o motivo precisa dizer.
	 *
	 * @param identity  o favorecido ({@code payee:3}) ou o nome sem cadastro ({@code key:ZAMP S A})
	 * @param count     quantas transações o sinal contou
	 * @param categories em quantas contas elas estão
	 * @param amount    o valor repetido, no sinal {@link Signal#REPEATED_AMOUNT}; nulo nos outros
	 * @param signature identifica o motivo para "não sugerir de novo"
	 */
	public record Hint(Signal signal, String identity, int count, int categories, BigDecimal amount,
			String signature) {
	}

	private RuleHints() {
	}

	/** O motivo de o favorecido da identidade pedir regra, se pede. */
	public static Optional<Hint> forIdentity(String identity, Collection<Transaction> all, Classifier classifier,
			LocalDate today, Set<String> dismissed) {
		return of(identity, inWindow(all, today).filter(tx -> identity.equals(classifier.identityOf(tx))).toList(),
				classifier, dismissed);
	}

	/** O motivo de cada favorecido que pede regra, pela identidade. */
	public static Map<String, Hint> all(Collection<Transaction> all, Classifier classifier, LocalDate today,
			Set<String> dismissed) {
		Map<String, List<Transaction>> byIdentity = inWindow(all, today)
			.filter(tx -> classifier.identityOf(tx) != null)
			.collect(Collectors.groupingBy(classifier::identityOf));
		Map<String, Hint> found = new HashMap<>();
		byIdentity.forEach((identity, own) -> of(identity, own, classifier, dismissed)
			.ifPresent(hint -> found.put(identity, hint)));
		return found;
	}

	/**
	 * Com {@code manual} escolhas à mão da identidade na janela (ou um número maior que elas), ela pode pedir regra? Sem
	 * isso nenhum sinal vale: quem lê a janela para uma identidade pode deixar de ler (#558, etapa 4).
	 */
	public static boolean mayHint(int manual) {
		return manual >= MIN_MANUAL;
	}

	/** O primeiro dia da janela que termina em {@code today}: o período que a consulta lê (#558, etapa 4). */
	public static LocalDate windowStart(LocalDate today) {
		return today.minusDays(WINDOW_DAYS);
	}

	/** As transações da janela com um fato só. */
	static Stream<Transaction> inWindow(Collection<Transaction> all, LocalDate today) {
		LocalDate from = windowStart(today);
		return all.stream()
			.filter(tx -> !tx.date().isBefore(from) && !tx.date().isAfter(today))
			.filter(tx -> Classifier.theFact(tx).isPresent());
	}

	private static Optional<Hint> of(String identity, List<Transaction> own, Classifier classifier,
			Set<String> dismissed) {
		List<Transaction> manual = own.stream()
			.filter(tx -> tx.source() == ClassificationSource.MANUAL && RuleSuggestions.accountOf(tx) != null)
			.toList();
		if (!mayHint(manual.size()) || ownAccount(identity, classifier)) {
			return Optional.empty();
		}
		for (Signal signal : Signal.values()) {
			Hint hint = counted(signal, identity, own, manual, classifier);
			// o motivo dispensado deixa o próximo valer
			if (hint != null && !dismissed.contains(hint.signature())) {
				return Optional.of(hint);
			}
		}
		return Optional.empty();
	}

	/** O favorecido "sou eu": tem regra para uma conta sua. */
	private static boolean ownAccount(String identity, Classifier classifier) {
		return identity.startsWith("payee:") && classifier.hasRuleToOwnAccount(Long.parseLong(identity.substring(6)));
	}

	/** O sinal vale e não está coberto pelas regras de hoje? Devolve o motivo; nulo se não. */
	private static Hint counted(Signal signal, String identity, List<Transaction> own, List<Transaction> manual,
			Classifier classifier) {
		List<Transaction> counted = List.of();
		BigDecimal amount = null;
		switch (signal) {
			case MIXED_CATEGORIES -> {
				if (accounts(manual) >= 2) {
					counted = manual;
				}
			}
			case REPEATED_AMOUNT -> {
				Map<BigDecimal, List<Transaction>> byValue = manual.stream()
					.collect(Collectors.groupingBy(RuleHints::value));
				for (Map.Entry<BigDecimal, List<Transaction>> group : byValue.entrySet()) {
					boolean otherValue = own.stream().anyMatch(tx -> value(tx).compareTo(group.getKey()) != 0);
					// no empate, o maior valor (a ordem do mapa não decide)
					boolean larger = group.getValue().size() > counted.size()
							|| (group.getValue().size() == counted.size() && amount != null
									&& group.getKey().compareTo(amount) > 0);
					if (group.getValue().size() >= MIN_MANUAL && otherValue && larger) {
						counted = group.getValue();
						amount = group.getKey();
					}
				}
			}
			case OVERRIDDEN -> {
				if (identity.startsWith("payee:")) {
					long payeeId = Long.parseLong(identity.substring(6));
					counted = manual.stream().filter(tx -> {
						Long chosen = RuleSuggestions.accountOf(tx);
						return RuleSuggestions.categoryOf(classifier, payeeId, Direction.of(Classifier.theFact(tx).get()))
							.map(category -> !category.equals(chosen))
							.orElse(false);
					}).toList();
				}
			}
		}
		if (counted.size() < MIN_MANUAL || covered(counted, classifier)) {
			return null;
		}
		return new Hint(signal, identity, counted.size(), (int) accounts(counted), amount,
				"NEEDS_RULE:" + identity + ":" + signal.name());
	}

	/** As regras de hoje já dão a cada uma a conta que a pessoa escolheu à mão? */
	private static boolean covered(List<Transaction> counted, Classifier classifier) {
		return counted.stream()
			.allMatch(tx -> classifier.matching(tx)
				.stream()
				.filter(rule -> rule.then().counterAccountId() != null)
				.findFirst()
				.map(rule -> rule.then().counterAccountId().equals(RuleSuggestions.accountOf(tx)))
				.orElse(false));
	}

	private static long accounts(List<Transaction> txs) {
		return txs.stream().map(RuleSuggestions::accountOf).distinct().count();
	}

	/** O valor absoluto do fato, sem zeros à direita (para agrupar). */
	static BigDecimal value(Transaction tx) {
		return Classifier.theFact(tx).get().amount().abs().stripTrailingZeros();
	}
}
