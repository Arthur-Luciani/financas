package dev.financas.classification.application.payee;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.resolution.ResolutionRepository;
import dev.financas.classification.application.resolution.ResolutionRepository.PayeeUse;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNames;

/**
 * O seletor de favorecido sob demanda (#573): os mais usados, a busca e os escolhidos pelo id, sem montar a lista de
 * Favorecidos (o {@link ListPayeesUseCase}, com o classificador e as sugestões de juntar). A contagem e o nome
 * informado vêm da resolução gravada; o cadastro, por ids ou em lotes.
 */
@Component
public class PayeeOptionsUseCase {

	/** O tamanho do lote da busca, como o da busca de contas. */
	static final int LOT = 200;

	/** Quantos ids cabem num pedido por ids. */
	public static final int MAX_IDS = 100;

	/** O maior número de opções de uma resposta. */
	public static final int MAX_LIMIT = 50;

	private final PayeeRepository payees;

	private final ResolutionRepository resolutions;

	private final CompanyNames companyNames;

	public PayeeOptionsUseCase(PayeeRepository payees, ResolutionRepository resolutions, CompanyNames companyNames) {
		this.payees = payees;
		this.resolutions = resolutions;
		this.companyNames = companyNames;
	}

	/**
	 * Uma opção: o nome mostrado, o outro nome quando o mostrado é o apelido e quantas transações o favorecido tem.
	 */
	public record Option(long id, String name, String alias, int count) {
	}

	/** As opções e quantos favorecidos o cadastro tem (para a dica "Digite para buscar entre os N"). */
	public record Options(List<Option> items, int total) {
	}

	/** Os mais usados, do mais usado ao menos; até {@code limit}. */
	@Transactional(readOnly = true)
	public Options mostUsed(int limit) {
		List<Long> ids = resolutions.mostUsedPayees(limit);
		Map<Long, Option> byId = options(payees.findByIds(ids)).stream()
			.collect(Collectors.toMap(Option::id, Function.identity()));
		return new Options(ids.stream().map(byId::get).filter(Objects::nonNull).toList(), payees.count());
	}

	/** Os favorecidos com estes ids, na ordem pedida (os que não existem mais não vêm). */
	@Transactional(readOnly = true)
	public Options byIds(Collection<Long> ids) {
		List<Long> wanted = List.copyOf(new LinkedHashSet<>(ids));
		Map<Long, Option> byId = options(payees.findByIds(wanted)).stream()
			.collect(Collectors.toMap(Option::id, Function.identity()));
		return new Options(wanted.stream().map(byId::get).filter(Objects::nonNull).toList(), payees.count());
	}

	/**
	 * A busca por parte do nome mostrado, do apelido ou de um nome do favorecido, sem acento nem caixa; o cadastro em
	 * lotes. Dos mais usados aos menos, e pelo nome; até {@code limit}. Cada lote decide primeiro pelo cadastro (o
	 * apelido, a empresa e os nomes); a resolução gravada só é lida para o favorecido cujo nome mostrado vem dela (o
	 * nome da transação mais recente) e, com a contagem, para os achados.
	 */
	@Transactional(readOnly = true)
	public Options search(String text, int limit) {
		String query = CounterpartyNames.key(text);
		if (query == null) {
			return mostUsed(limit);
		}
		List<Option> hits = new ArrayList<>();
		int total = 0;
		long after = 0;
		while (true) {
			List<Payee> lot = payees.findAfter(after, LOT);
			if (lot.isEmpty()) {
				break;
			}
			total += lot.size();
			after = lot.getLast().id();
			Map<String, String> companies = companyNames.byCnpj(Candidates.cnpjs(lot, List.of()));
			List<Payee> found = new ArrayList<>();
			List<Payee> pending = new ArrayList<>();
			for (Payee payee : lot) {
				if (matchesRegistry(query, payee, companies)) {
					found.add(payee);
				}
				else if (PayeeNames.of(payee, null, companies).isEmpty()) {
					// sem apelido nem empresa: o nome mostrado é o da transação mais recente, que só a resolução tem
					pending.add(payee);
				}
			}
			Map<Long, String> lastNames = resolutions.lastPayeeNames(pending.stream().map(Payee::id).toList());
			for (Payee payee : pending) {
				String lastName = lastNames.get(payee.id());
				if (contains(lastName != null ? lastName : DisplayNames.of(payee.label()), query)) {
					found.add(payee);
				}
			}
			hits.addAll(options(found, companies));
			if (lot.size() < LOT) {
				break;
			}
		}
		hits.sort(Comparator.comparingInt(Option::count).reversed().thenComparing(Option::name, String.CASE_INSENSITIVE_ORDER));
		return new Options(List.copyOf(hits.subList(0, Math.min(limit, hits.size()))), total);
	}

	/**
	 * Casa pelo que o cadastro já diz: o nome mostrado quando é o apelido ou a empresa, o outro nome (com apelido) e os
	 * nomes do favorecido.
	 */
	private static boolean matchesRegistry(String query, Payee payee, Map<String, String> companies) {
		if (PayeeNames.of(payee, null, companies).map(shown -> contains(shown.name(), query)).orElse(false)
				|| contains(alias(payee, companies), query)) {
			return true;
		}
		return payee.identifiers()
			.stream()
			.filter(identifier -> identifier.kind() == PayeeIdentifier.Kind.NAME)
			.anyMatch(identifier -> contains(identifier.value(), query));
	}

	private static boolean contains(String text, String query) {
		String key = CounterpartyNames.key(text);
		return key != null && key.contains(query);
	}

	/** Com apelido, o outro nome: a empresa, senão o nome do cadastro; sem apelido, nulo. */
	private static String alias(Payee payee, Map<String, String> companies) {
		if (payee.nickname() == null) {
			return null;
		}
		Payee unnamed = payee.withNickname(null);
		return PayeeNames.of(unnamed, null, companies)
			.map(PayeeNames.Shown::name)
			.orElseGet(() -> DisplayNames.of(unnamed.label()));
	}

	private List<Option> options(List<Payee> lot) {
		return options(lot, companyNames.byCnpj(Candidates.cnpjs(lot, List.of())));
	}

	/** As opções destes favorecidos, na ordem dada, com uma leitura do uso para todos eles. */
	private List<Option> options(List<Payee> lot, Map<String, String> companies) {
		if (lot.isEmpty()) {
			return List.of();
		}
		Map<Long, PayeeUse> uses = resolutions.payeeUses(lot.stream().map(Payee::id).toList());
		List<Option> options = new ArrayList<>();
		for (Payee payee : lot) {
			PayeeUse use = uses.get(payee.id());
			// o apelido, senão a empresa; senão o nome que a resolução mais recente mostrou; senão o do cadastro
			String name = PayeeNames.of(payee, null, companies)
				.map(PayeeNames.Shown::name)
				.orElseGet(() -> use != null && use.lastName() != null ? use.lastName() : DisplayNames.of(payee.label()));
			options.add(new Option(payee.id(), name, alias(payee, companies), use == null ? 0 : use.count()));
		}
		return options;
	}
}
