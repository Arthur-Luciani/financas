package dev.financas.boot.application.demo;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.boot.domain.demo.DemoCatalog;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.review.ReviewUseCase;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.application.transaction.EditTransactionUseCase;
import dev.financas.insights.application.search.SearchTransactionsUseCase;
import dev.financas.insights.domain.search.TransactionFilter;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.sources.application.connection.ConnectionsUseCase;
import dev.financas.sources.application.sync.SyncConnectionUseCase;
import dev.financas.sources.domain.connection.Connection;

/**
 * Enche a demonstração (ADR-0024, item 3), só num banco recém-criado: conecta a fonte da demonstração e
 * sincroniza (os fatos chegam todos em "A classificar"), grava o cadastro numa alteração {@code DEMO} (o fim da alteração
 * classifica) e faz algumas decisões à mão, cada uma na sua alteração, para a Atividade e a linha do tempo terem o que
 * mostrar. Tudo pelos casos de uso de sempre. Por fim arma o segundo retrato da fonte, para o "Sincronizar agora".
 */
@Service
@Profile(SeedDemoUseCase.PROFILE)
public class SeedDemoUseCase {

	static final String PROFILE = "demo";

	private static final Logger log = LoggerFactory.getLogger(SeedDemoUseCase.class);

	private final ConnectionsUseCase connections;

	private final SyncConnectionUseCase sync;

	private final DemoCadastro cadastro;

	private final ReviewUseCase review;

	private final EditTransactionUseCase edit;

	private final CorrectTransactionUseCase correct;

	private final CreateAccountUseCase createAccount;

	private final SearchTransactionsUseCase search;

	private final DemoSource source;

	private final Clock clock;

	public SeedDemoUseCase(ConnectionsUseCase connections, SyncConnectionUseCase sync, DemoCadastro cadastro,
			ReviewUseCase review, EditTransactionUseCase edit, CorrectTransactionUseCase correct,
			CreateAccountUseCase createAccount, SearchTransactionsUseCase search, DemoSource source, Clock clock) {
		this.connections = connections;
		this.sync = sync;
		this.cadastro = cadastro;
		this.review = review;
		this.edit = edit;
		this.correct = correct;
		this.createAccount = createAccount;
		this.search = search;
		this.source = source;
		this.clock = clock;
	}

	/**
	 * Semeia a demonstração num banco ainda sem conexão.
	 *
	 * @return se semeou; num banco que já tem conexão, não faz nada
	 */
	public boolean seedIfEmpty() {
		if (connections.any()) {
			return false;
		}
		Instant started = clock.instant();
		DemoLife life = source.life();
		Connection connection = connections.create(DemoSource.ITEM_ID);
		sync.sync(connection.id(), true);
		Map<String, Long> categories = cadastro.register(life.registry()).value();
		decisions(life);
		source.advance();
		log.info("Demonstração semeada em {} ms: {} lançamentos, {} categorias",
				Duration.between(started, clock.instant()).toMillis(),
				life.facts().stream().filter(fact -> fact.visibleIn(1)).count(), categories.size());
		return true;
	}

	/**
	 * Decisões à mão, depois do cadastro, cada uma na sua alteração: um extraordinário com anotação e um nome, em
	 * saídas do mês anterior que o cadastro deixou em "A classificar". Assim a alteração {@code DEMO} continua
	 * desfazível (desfazer confere que ninguém mexeu depois no que ele mudou, nem usou uma categoria dele). As duas
	 * saídas ficam fora das idas à padaria e à cafeteria que vão para uma categoria à mão logo depois: senão, conforme a
	 * data, a anotada sai de "Sem categoria" (#589).
	 */
	private void decisions(DemoLife life) {
		List<Transaction> bakery = bakeryVisits(life.today());
		List<Transaction> cafeteria = cafeteriaVisits(life.today());
		Set<Long> byHand = Stream.concat(bakery.stream(), cafeteria.stream())
			.map(Transaction::id)
			.collect(Collectors.toSet());
		List<Transaction> queue = review.queue(YearMonth.from(life.today()).minusMonths(1))
			.stream()
			.map(ReviewUseCase.Item::transaction)
			.filter(tx -> !byHand.contains(tx.id()))
			.toList();
		if (queue.size() >= 2) {
			edit.execute(queue.get(0).id(), null, "Dividido com a Bia", true);
			edit.execute(queue.get(1).id(), "Compra do mês", null, null);
		}
		long snacks = createAccount.execute(category("Lanches")).value().id();
		long coffee = createAccount.execute(category("Café")).value().id();
		bakeryByHand(bakery, snacks, coffee);
		cafeteriaByHand(cafeteria, snacks, coffee);
	}

	/**
	 * Três idas à padaria, nos últimos 90 dias, trocadas à mão para duas categorias que a alteração {@code DEMO} não
	 * criou (desfazer a alteração confere que nenhuma categoria dela foi usada depois). A padaria tem o sinal de "pedir
	 * regra" (ADR-0039), mas 2 em Lanches e 1 em Café não são base para regra nenhuma: o Cofre não sugere (ADR-0040).
	 */
	private void bakeryByHand(List<Transaction> visits, long snacks, long coffee) {
		long[] targets = { snacks, snacks, coffee };
		for (int i = 0; i < targets.length && i < visits.size(); i++) {
			correct.correct(new CorrectTransactionUseCase.Command(visits.get(i).id(),
					CorrectTransactionUseCase.Scope.ONLY_THIS, targets[i], null, null, null, null, null, null));
		}
	}

	/**
	 * As idas à cafeteria trocadas à mão, menos a mais nova (fica em "A classificar"): os lanches para "Lanches" e os
	 * cafés para "Café". Duas categorias fazem a cafeteria "pedir regra", e os 3 cafés dão base à regra proposta para
	 * o café que ficou na fila (ADR-0039, item 3; ADR-0040).
	 */
	private void cafeteriaByHand(List<Transaction> visits, long snacks, long coffee) {
		for (Transaction visit : visits) {
			boolean snack = visit.facts().getFirst().amount().abs().compareTo(BigDecimal.TEN) > 0;
			correct.correct(new CorrectTransactionUseCase.Command(visit.id(), CorrectTransactionUseCase.Scope.ONLY_THIS,
					snack ? snacks : coffee, null, null, null, null, null, null));
		}
	}

	/** As idas à padaria que vão para uma categoria à mão: as 3 primeiras já lançadas dos últimos 60 dias. */
	private List<Transaction> bakeryVisits(LocalDate today) {
		return search.search(today.minusDays(60), today, TransactionFilter.query(DemoCatalog.BAKERY))
			.search()
			.transactions()
			.stream()
			.filter(tx -> !tx.isPending())
			.limit(3)
			.toList();
	}

	/** As idas à cafeteria dos últimos 60 dias que vão para uma categoria à mão: todas menos a mais nova. */
	private List<Transaction> cafeteriaVisits(LocalDate today) {
		List<Transaction> visits = search
			.search(today.minusDays(60), today, TransactionFilter.query(DemoCatalog.bankName(DemoCatalog.CAFETERIA)))
			.search()
			.transactions()
			.stream()
			.sorted(Comparator.comparing(Transaction::date))
			.toList();
		return visits.subList(0, Math.max(0, visits.size() - 1));
	}

	private static CreateAccountUseCase.Command category(String name) {
		return new CreateAccountUseCase.Command(name, AccountType.CATEGORY, AccountClass.EXPENSE, null, null, null,
				null);
	}
}
