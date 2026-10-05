package dev.financas.domain.rule;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.NameSource;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/**
 * Resolve o que o cadastro da a uma transacao (ADR-0012, item 2): as regras em ordem de
 * prioridade e o padrao do favorecido. Cada campo e resolvido separadamente, pela primeira
 * fonte que o define:
 *
 * <ul>
 * <li><b>nome:</b> nome manual, 1a regra que casa e da nome, apelido, nome do extrato;</li>
 * <li><b>categoria:</b> 1a regra que casa e da categoria, saida para "sou eu" ("Nao e
 * gasto"), categoria padrao;</li>
 * <li><b>extraordinario:</b> alguma regra que casa o marca.</li>
 * </ul>
 *
 * {@code MANUAL} e {@code AUTO} ficam de fora daqui: quem aplica ({@code Reclassifier}) so
 * mexe em pendentes e nas que seguem o cadastro. Um retrato imutavel, montado uma vez por
 * operacao (o volume de um usuario e pequeno).
 */
public final class Classifier {

	/**
	 * O nome da transacao na tela.
	 *
	 * @param name      o nome mostrado
	 * @param payeeName o nome do favorecido: o apelido ou o do extrato (e a ele que "sempre
	 *                  para" e "lembrar" se referem)
	 * @param source    de onde veio {@code name}
	 */
	public record Name(String name, String payeeName, NameSource source) {
	}

	private static final Classifier EMPTY = new Classifier(PayeeBook.empty(), List.of());

	private final PayeeBook payees;
	private final List<Rule> rules;

	private Classifier(PayeeBook payees, Collection<Rule> rules) {
		this.payees = payees;
		this.rules = rules.stream()
			.sorted(Comparator.comparingInt(Rule::priority)
				.thenComparing(Rule::id, Comparator.nullsLast(Comparator.naturalOrder())))
			.toList();
	}

	public static Classifier of(PayeeBook payees, Collection<Rule> rules) {
		return new Classifier(payees, rules);
	}

	public static Classifier empty() {
		return EMPTY;
	}

	public PayeeBook payees() {
		return payees;
	}

	/** Todas as regras, em ordem de prioridade (inclusive as desligadas). */
	public List<Rule> rules() {
		return rules;
	}

	/** A regra com este id; vazio se nulo ou se ela nao existe mais. */
	public Optional<Rule> rule(Long id) {
		return id == null ? Optional.empty() : rules.stream().filter(r -> id.equals(r.id())).findFirst();
	}

	/** As regras que casam com a transacao, em ordem. */
	public List<Rule> matching(Transaction transaction) {
		Long payeeId = payees.of(transaction).map(Payee::id).orElse(null);
		return rules.stream().filter(r -> r.matches(transaction, payeeId)).toList();
	}

	/** A regra que da o nome: a primeira que casa e define um. */
	public Optional<Rule> nameRule(Transaction transaction) {
		return matching(transaction).stream().filter(r -> r.title() != null).findFirst();
	}

	/**
	 * A regra que da a categoria: a primeira que casa e define uma que nao esta em
	 * {@code skipped} (categorias arquivadas ficam suspensas e a busca continua).
	 */
	public Optional<Rule> categoryRule(Transaction transaction, Set<Long> skipped) {
		return matching(transaction).stream()
			.filter(r -> r.categoryId() != null && !skipped.contains(r.categoryId()))
			.findFirst();
	}

	/** A regra que marca extraordinario: a primeira que casa e marca. */
	public Optional<Rule> extraordinaryRule(Transaction transaction) {
		return matching(transaction).stream().filter(Rule::extraordinary).findFirst();
	}

	/**
	 * A regra que a transacao "segue" na tela (a sidebar edita essa): a da categoria; senao a
	 * do nome; senao a que marca extraordinario.
	 */
	public Optional<Rule> followedRule(Transaction transaction) {
		return categoryRule(transaction, Set.of()).or(() -> nameRule(transaction))
			.or(() -> extraordinaryRule(transaction));
	}

	/**
	 * A categoria que o cadastro da, ou nula: a da regra; senao, saida para "sou eu" vai
	 * para "Nao e gasto"; senao, a categoria padrao. Categoria em {@code skipped}
	 * (arquivada) nao vale.
	 */
	public Long categoryFor(Transaction transaction, long notSpendingId, Set<Long> skipped) {
		Optional<Rule> rule = categoryRule(transaction, skipped);
		if (rule.isPresent()) {
			return rule.get().categoryId();
		}
		Payee payee = payees.of(transaction).orElse(null);
		if (payee == null) {
			return null;
		}
		if (payee.self() && transaction.amount().compareTo(BigDecimal.ZERO) < 0) {
			return notSpendingId;
		}
		Long fallback = payee.defaultCategoryId();
		return fallback == null || skipped.contains(fallback) ? null : fallback;
	}

	/** Alguma regra que casa marca a transacao como extraordinaria? */
	public boolean extraordinary(Transaction transaction) {
		return extraordinaryRule(transaction).isPresent();
	}

	/**
	 * Tudo o que o cadastro resolve para a transacao, para gravar junto dela (ver
	 * {@link Resolution}). As regras que casam sao procuradas uma vez so.
	 */
	public Resolution resolve(Transaction transaction) {
		List<Rule> matching = matching(transaction);
		Optional<Rule> naming = matching.stream().filter(r -> r.title() != null).findFirst();
		Name name = nameOf(transaction, naming);
		return new Resolution(payees.of(transaction).map(Payee::id).orElse(null), name.payeeName(), name.name(),
				name.source(), naming.map(Rule::id).orElse(null),
				matching.stream().filter(r -> r.categoryId() != null).findFirst().map(Rule::id).orElse(null),
				matching.stream().filter(Rule::extraordinary).findFirst().map(Rule::id).orElse(null));
	}

	/**
	 * Nome mostrado: o dado pelo usuario, o da regra que casar, o apelido ou o que o extrato
	 * diz.
	 */
	public Name nameOf(Transaction transaction) {
		return nameOf(transaction, nameRule(transaction));
	}

	private Name nameOf(Transaction transaction, Optional<Rule> naming) {
		Optional<Payee> payee = payees.of(transaction);
		String fromRule = naming.map(Rule::title).orElse(null);
		String nickname = payee.map(Payee::nickname).orElse(null);
		NameSource source = fromRule != null ? NameSource.RULE
				: nickname != null ? NameSource.NICKNAME : NameSource.ORIGINAL;
		String payeeName = nickname != null ? nickname : transaction.originalName();
		if (transaction.title() != null) {
			return new Name(transaction.title(), payeeName, NameSource.MANUAL);
		}
		return new Name(fromRule != null ? fromRule : payeeName, payeeName, source);
	}

	/**
	 * Identidade para agrupar o que se repete (recorrentes): a regra que da nome
	 * ({@code rule:7}), o favorecido cadastrado ({@code payee:3}) ou a chave do extrato
	 * ({@code key:ZAMP S A}). Assim o churrasco nao entra no futebol. Nula sem favorecido.
	 */
	public String groupKeyOf(Transaction transaction) {
		String key = transaction.counterpartyKey();
		if (key == null) {
			return null;
		}
		Optional<Rule> naming = nameRule(transaction);
		if (naming.isPresent()) {
			return "rule:" + naming.get().id();
		}
		return payees.byKey(key).map(p -> "payee:" + p.id()).orElse("key:" + key);
	}

	/** A transacao cai numa regra que da nome? */
	public boolean hasNamingRule(Transaction transaction) {
		return nameRule(transaction).isPresent();
	}

	/**
	 * A regra so identifica um favorecido generico (PIX Marketplace) - e o papel de uma
	 * categoria padrao, que generico nao pode ter (ADR-0002)?
	 */
	public boolean onlyIdentifiesGeneric(Rule rule) {
		if (!rule.onlyIdentifiesPayee()) {
			return false;
		}
		boolean genericPayee = rule.payeeId() != null && payees.all()
			.stream()
			.anyMatch(p -> p.id() != null && p.id().equals(rule.payeeId()) && p.isGeneric());
		boolean genericName = rule.counterparty() != null && rule.counterparty().op() == TextMatch.Op.IS
				&& Counterparty.isGeneric(rule.counterparty().text());
		return genericPayee || genericName;
	}
}
