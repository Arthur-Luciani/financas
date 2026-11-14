package dev.financas.classification.domain.classifier;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * As candidatas do cadastro para um conjunto de transações (ADR-0052, item 6; #558): o banco filtra, o
 * {@link Classifier} decide. O filtro devolve um superconjunto do que pode casar, e o classificador montado só com ele
 * decide o mesmo que o montado com o cadastro inteiro, para cada uma das transações (a propriedade
 * {@code CandidatesPropertyTest}). O SQL da infra replica {@link #mayMatch}.
 *
 * <ul>
 * <li>os favorecidos donos de algum identificador das contrapartes ({@link PayeeIdentifier#of});</li>
 * <li>todas as regras desses favorecidos, ligadas ou não (a regra do favorecido, {@code PayeeRules}, olha todas
 * elas), e as ligadas sem favorecido que podem casar com algum fato: conta, documento, direção, faixa de valor, dia
 * do mês e texto (por "contém", que cobre "é" e "começa com"); o meio não filtra;</li>
 * <li>as contas de sistema, as que essas regras citam e as dos lançamentos das transações;</li>
 * <li>os nomes de empresa dos CNPJs desses favorecidos e dos documentos informados.</li>
 * </ul>
 */
public final class Candidates {

	private Candidates() {
	}

	/**
	 * O que o filtro das regras sem favorecido olha num lançamento de fato.
	 *
	 * @param document        o documento da contraparte, normalizado; nulo sem ele
	 * @param amount          o valor absoluto
	 * @param day             o dia do mês da data do lançamento
	 * @param counterpartyKey a chave do nome da contraparte ({@link CounterpartyNames#key}); nula sem ele
	 * @param descriptionKey  a chave da descrição; nula sem ela
	 */
	public record Subject(long accountId, String document, Direction direction, BigDecimal amount, int day,
			String counterpartyKey, String descriptionKey) {

		public Subject {
			Objects.requireNonNull(direction, "direction must not be null");
			Objects.requireNonNull(amount, "amount must not be null");
		}

		/** O sujeito do único fato da transação; vazio se ela não tem um fato só (o cadastro não a olha). */
		public static Optional<Subject> of(Transaction tx) {
			return Classifier.theFact(tx).map(Subject::of);
		}

		static Subject of(Entry fact) {
			ReportedCounterparty reported = fact.counterparty();
			return new Subject(fact.account().id(),
					reported == null ? null : PayeeIdentifier.normalizedDocument(reported.document()),
					Direction.of(fact), fact.amount().abs(), fact.postedOn().getDayOfMonth(),
					reported == null ? null : CounterpartyNames.key(reported.name()),
					CounterpartyNames.key(fact.description()));
		}

		/**
		 * A regra sem favorecido pode casar com este fato? Todas as condições, salvo o meio, e o texto por "contém".
		 */
		public boolean admits(Rule rule) {
			Rule.Conditions when = rule.when();
			return (when.accountId() == null || when.accountId() == accountId)
					&& (when.document() == null || when.document().equals(document))
					&& (when.direction() == null || when.direction() == direction)
					&& (when.amountMin() == null || when.amountMin().compareTo(amount) <= 0)
					&& (when.amountMax() == null || when.amountMax().compareTo(amount) >= 0)
					&& (when.dayMin() == null || when.dayMin() <= day) && (when.dayMax() == null || when.dayMax() >= day)
					&& (when.counterparty() == null || contains(counterpartyKey, when.counterparty().text()))
					&& (when.description() == null || contains(descriptionKey, when.description().text()));
		}

		private static boolean contains(String key, String text) {
			return key != null && key.contains(text);
		}
	}

	/** Os identificadores das contrapartes (do primeiro fato de cada transação). */
	public static Set<PayeeIdentifier> identifiers(Collection<Transaction> txs) {
		Set<PayeeIdentifier> identifiers = new LinkedHashSet<>();
		for (Transaction tx : txs) {
			if (!tx.facts().isEmpty()) {
				identifiers.addAll(PayeeIdentifier.of(tx.facts().getFirst().counterparty()));
			}
		}
		return identifiers;
	}

	/** Os sujeitos distintos dos fatos que o cadastro olha. */
	public static Set<Subject> subjects(Collection<Transaction> txs) {
		return txs.stream()
			.map(Subject::of)
			.flatMap(Optional::stream)
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/**
	 * A regra é candidata? A de um favorecido entra se ele está entre os achados; a sem favorecido, se está ligada e
	 * algum sujeito a admite.
	 */
	public static boolean mayMatch(Rule rule, Set<Long> payeeIds, Collection<Subject> subjects) {
		Long payeeId = rule.when().payeeId();
		if (payeeId != null) {
			return payeeIds.contains(payeeId);
		}
		return rule.enabled() && subjects.stream().anyMatch(subject -> subject.admits(rule));
	}

	/** As contas que as regras citam (a da condição e a que dão) e as dos lançamentos das transações. */
	public static Set<Long> accountIds(Collection<Rule> rules, Collection<Transaction> txs) {
		Set<Long> ids = new LinkedHashSet<>();
		for (Rule rule : rules) {
			if (rule.when().accountId() != null) {
				ids.add(rule.when().accountId());
			}
			if (rule.then().counterAccountId() != null) {
				ids.add(rule.then().counterAccountId());
			}
		}
		for (Transaction tx : txs) {
			tx.entries().stream().map(entry -> entry.account().id()).filter(Objects::nonNull).forEach(ids::add);
		}
		return ids;
	}

	/** Os favorecidos que as regras citam na condição. */
	public static Set<Long> payeeIds(Collection<Rule> rules) {
		return rules.stream()
			.map(rule -> rule.when().payeeId())
			.filter(Objects::nonNull)
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** Os documentos cujo nome de empresa o classificador pode mostrar: os CNPJs dos favorecidos e os informados. */
	public static Set<String> cnpjs(Collection<Payee> payees, Collection<Transaction> txs) {
		Set<String> cnpjs = new LinkedHashSet<>();
		for (Payee payee : payees) {
			payee.identifiers()
				.stream()
				.filter(identifier -> identifier.companyBase().isPresent())
				.map(PayeeIdentifier::value)
				.forEach(cnpjs::add);
		}
		for (Transaction tx : txs) {
			if (!tx.facts().isEmpty()) {
				ReportedCounterparty reported = tx.facts().getFirst().counterparty();
				String document = reported == null ? null : PayeeIdentifier.normalizedDocument(reported.document());
				if (document != null) {
					cnpjs.add(document);
				}
			}
		}
		return cnpjs;
	}

	/** Os documentos informados nas contrapartes (os de um agregado, #558), que o classificador pode mostrar. */
	public static Set<String> documents(Collection<ReportedCounterparty> reported) {
		Set<String> documents = new LinkedHashSet<>();
		for (ReportedCounterparty counterparty : reported) {
			String document = counterparty == null ? null : PayeeIdentifier.normalizedDocument(counterparty.document());
			if (document != null) {
				documents.add(document);
			}
		}
		return documents;
	}

	/**
	 * O classificador das transações tirado do cadastro inteiro pelo filtro: o que o banco devolve, feito em memória
	 * (é a referência da propriedade e do teste do SQL).
	 */
	public static Classifier of(Collection<Transaction> txs, Payees payees, Collection<Rule> rules,
			Collection<Account> accounts, Map<String, String> companies) {
		Set<PayeeIdentifier> identifiers = identifiers(txs);
		List<Payee> owners = payees.all()
			.stream()
			.filter(payee -> payee.identifiers().stream().anyMatch(identifiers::contains))
			.toList();
		Set<Long> payeeIds = owners.stream().map(Payee::id).collect(Collectors.toSet());
		Set<Subject> subjects = subjects(txs);
		List<Rule> candidates = rules.stream().filter(rule -> mayMatch(rule, payeeIds, subjects)).toList();
		Set<Long> accountIds = accountIds(candidates, txs);
		Map<Long, Account> chosen = new LinkedHashMap<>();
		accounts.stream()
			.filter(account -> account.system() != null || accountIds.contains(account.id()))
			.forEach(account -> chosen.put(account.id(), account));
		Set<String> cnpjs = cnpjs(owners, txs);
		Map<String, String> names = companies.entrySet()
			.stream()
			.filter(entry -> cnpjs.contains(entry.getKey()))
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		return Classifier.of(new Payees(owners), candidates, chosen.values(), names);
	}
}
