package dev.financas.boot.domain.demo;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;

/**
 * A vida fictícia da demonstração (ADR-0024, item 3): as contas e os fatos de uma pessoa inventada, 6 meses
 * fechados mais o corrente, e o cadastro que a demonstração grava por cima. Função pura da semente e de hoje:
 * mesma entrada, mesma vida. Nada aqui conhece o Pluggy; quem entrega isto à sincronização é o gateway.
 *
 * Há dois "retratos" da fonte. No primeiro (a subida) os fatos vão até hoje só com os pendentes; no segundo (o
 * "Sincronizar agora") chegam os de hoje e os pendentes voltam efetivados com outro id.
 *
 * @param historyStart o primeiro dia do 6º mês antes do corrente
 * @param facts        só os da conta corrente, por data
 */
public record DemoLife(LocalDate today, LocalDate historyStart, List<Account> accounts, List<Fact> facts,
		Registry registry) {

	/** Quantos meses fechados antes do corrente. */
	static final int CLOSED_MONTHS = 6;

	static final String CHECKING_ID = "demo-conta-corrente";

	public enum AccountKind {
		CHECKING, SAVINGS, CREDIT_CARD
	}

	/**
	 * A conta que a fonte da demonstração informa.
	 *
	 * @param opening na conta corrente, o saldo antes do primeiro fato; nas outras, o saldo que a fonte informa
	 */
	public record Account(String id, AccountKind kind, String name, String number, BigDecimal opening) {
	}

	public enum DocumentType {
		CPF, CNPJ
	}

	/** A contraparte como o banco a informa: nome em maiúsculas sem acento e documento. */
	public record Party(String name, String document, DocumentType type) {
	}

	/** O que o banco diz que foi a operação (vira o {@code operationType} da fonte). */
	public enum Operation {
		PIX, SALARY, BILL, DEBIT, YIELD
	}

	/**
	 * Como o fato aparece nos retratos: {@code SETTLED} efetivado nos dois; {@code PENDING} pendente no
	 * primeiro e efetivado, com outro id, no segundo; {@code NEW} só no segundo.
	 */
	public enum Phase {
		SETTLED, PENDING, NEW
	}

	/**
	 * O fato (lançamento) que a fonte da demonstração entrega.
	 *
	 * @param amount     no sinal do livro
	 * @param note       a mensagem que veio com o Pix
	 * @param toClassify de propósito sem favorecido nem regra: cai em "A classificar"
	 */
	public record Fact(String id, String accountId, LocalDate date, BigDecimal amount, Operation operation,
			String description, Party counterparty, String note, Phase phase, boolean toClassify) {

		public boolean visibleIn(int snapshot) {
			return phase != Phase.NEW || snapshot >= 2;
		}

		public boolean pendingIn(int snapshot) {
			return phase == Phase.PENDING && snapshot < 2;
		}

		/** O pendente volta efetivado com outro id. */
		public String idIn(int snapshot) {
			return phase == Phase.PENDING && snapshot >= 2 ? id + "-b" : id;
		}
	}

	public enum Flow {
		EXPENSE, INCOME
	}

	/** Uma categoria de topo e as filhas (dois níveis). */
	public record Category(String name, Flow flow, List<String> children) {
	}

	/**
	 * O favorecido que a demonstração cadastra.
	 *
	 * @param names    os nomes com que a fonte o informa
	 * @param category a categoria do favorecido; nula quando só as regras decidem
	 * @param ownUntracked o favorecido leva para "Contas próprias não acompanhadas" (uma conta sua fora do Cofre)
	 */
	public record PayeeSpec(String nickname, List<String> names, String document, String category, boolean ownUntracked) {
	}

	/**
	 * A regra que a demonstração cadastra.
	 *
	 * @param counterpartyName o nome da contraparte, "é"
	 * @param income           a direção: entrada, saída, ou nula = qualquer
	 * @param amountMin        o piso do valor absoluto, ou nulo
	 */
	public record RuleSpec(String title, String counterpartyName, Boolean income, BigDecimal amountMin,
			BigDecimal amountMax, String category, boolean extraordinary) {
	}

	/**
	 * O que o cadastro de empresas fictício responde por um CNPJ da demonstração (sem rede; ADR-0041).
	 *
	 * @param document  o CNPJ só com dígitos
	 * @param tradeName o nome fantasia, ou nulo
	 * @param cnae      o CNAE principal (7 dígitos), ou nulo
	 * @param cnaeDescription a descrição do CNAE (o ramo), ou nula
	 */
	public record CompanySpec(String document, String tradeName, String legalName, String cnae, String cnaeDescription) {
	}

	public record Registry(List<Category> categories, List<PayeeSpec> payees, List<RuleSpec> rules,
			List<CompanySpec> companies) {
	}

	public static DemoLife generate(long seed, LocalDate today) {
		return new Generator(seed, today).build();
	}

	public Account checking() {
		return accounts.stream().filter(account -> account.kind() == AccountKind.CHECKING).findFirst().orElseThrow();
	}

	/** O saldo que a fonte informa da conta corrente no retrato: a abertura mais o efetivado que ela mostra. */
	public BigDecimal balance(int snapshot) {
		return facts.stream()
			.filter(fact -> fact.visibleIn(snapshot) && !fact.pendingIn(snapshot))
			.map(Fact::amount)
			.reduce(checking().opening(), BigDecimal::add);
	}

	/** O saldo que a fonte informa de uma conta no retrato. */
	public BigDecimal balanceOf(Account account, int snapshot) {
		return account.kind() == AccountKind.CHECKING ? balance(snapshot) : account.opening();
	}

	private static final class Generator {

		private final SplittableRandom random;

		private final LocalDate today;

		private final LocalDate start;

		private final YearMonth current;

		private final List<Draft> drafts = new ArrayList<>();

		Generator(long seed, LocalDate today) {
			this.random = new SplittableRandom(seed);
			this.today = Objects.requireNonNull(today, "today must not be null");
			this.current = YearMonth.from(today);
			this.start = current.minusMonths(CLOSED_MONTHS).atDay(1);
		}

		/** Um fato ainda sem id, fase nem ordem. */
		private record Draft(LocalDate date, BigDecimal amount, Operation operation, String description, Party party,
				String note, Phase phase, boolean toClassify) {
		}

		DemoLife build() {
			for (YearMonth month = YearMonth.from(start); !month.isAfter(current); month = month.plusMonths(1)) {
				routine(month);
			}
			oneOffs();
			unclassified(current, 10 + random.nextInt(6), true);
			unclassified(current.minusMonths(1), 2 + random.nextInt(3), false);
			recent();

			List<Draft> ordered = drafts.stream().sorted(Comparator.comparing(Draft::date)).toList();
			List<Fact> facts = new ArrayList<>();
			for (int i = 0; i < ordered.size(); i++) {
				Draft draft = ordered.get(i);
				facts.add(new Fact("demo-tx-%04d".formatted(i + 1), CHECKING_ID, draft.date(), draft.amount(),
						draft.operation(), draft.description(), draft.party(), draft.note(), phaseOf(draft),
						draft.toClassify()));
			}
			List<Account> accounts = List.of(
					new Account(CHECKING_ID, AccountKind.CHECKING, DemoCatalog.BANK, DemoCatalog.CHECKING_NUMBER,
							money(300000)),
					new Account("demo-poupanca", AccountKind.SAVINGS, "Poupança " + DemoCatalog.BANK,
							DemoCatalog.SAVINGS_NUMBER, money(1845000)),
					new Account("demo-cartao", AccountKind.CREDIT_CARD, "Cartão " + DemoCatalog.BANK,
							DemoCatalog.CARD_NUMBER, money(0)));
			return new DemoLife(today, start, accounts, List.copyOf(facts), DemoCatalog.registry());
		}

		private Phase phaseOf(Draft draft) {
			if (draft.phase() != null) {
				return draft.phase();
			}
			if (!draft.date().equals(today)) {
				return Phase.SETTLED;
			}
			// o que cai hoje só chega no segundo retrato, salvo o que precisa estar na fila desde a subida
			return draft.toClassify() ? Phase.PENDING : Phase.NEW;
		}

		/** O que se repete todo mês. */
		private void routine(YearMonth month) {
			LocalDate salaryDay = weekdayOnOrAfter(day(month, 5));
			in(salaryDay, 820000, Operation.SALARY, DemoCatalog.company(DemoCatalog.EMPLOYER), null);
			in(day(month, 2), between(1800, 6400), Operation.YIELD, null, null);

			bill(day(month, 10), 185000, DemoCatalog.LANDLORD);
			bill(day(month, 15), between(14000, 23000), DemoCatalog.POWER);
			bill(day(month, 18), between(6800, 11200), DemoCatalog.WATER);
			bill(day(month, 8), 11990, DemoCatalog.INTERNET);
			bill(day(month, 21), between(90000, 140000), DemoCatalog.CARD_ISSUER);
			debit(day(month, 12), 5990, DemoCatalog.MOBILE);
			debit(day(month, 3), 3990, DemoCatalog.STREAMING);
			debit(day(month, 20), 2190, DemoCatalog.MUSIC);
			debit(day(month, 6), 12990, DemoCatalog.GYM);
			out(day(month, 7), 80000, Operation.PIX, DemoCatalog.holder(), null);

			for (int trip : new int[] { 3, 10, 17, 24 }) {
				debit(day(month, trip + random.nextInt(3)), between(9500, 26500), DemoCatalog.SUPERMARKET);
			}
			for (int i = 0; i < 6; i++) {
				debit(day(month, 1 + random.nextInt(28)), between(1200, 3900), DemoCatalog.BAKERY);
			}
			for (int i = 0; i < 3; i++) {
				debit(day(month, 1 + random.nextInt(28)), between(5800, 14200),
						i % 2 == 0 ? DemoCatalog.RESTAURANT : DemoCatalog.RESTAURANT_2);
			}
			for (int i = 0, n = 2 + random.nextInt(2); i < n; i++) {
				debit(day(month, 1 + random.nextInt(28)), between(3800, 8600), DemoCatalog.DELIVERY);
			}
			for (int i = 0, n = 6 + random.nextInt(4); i < n; i++) {
				debit(day(month, 1 + random.nextInt(28)), between(1300, 4900), DemoCatalog.RIDES);
			}
			for (int i = 0, n = 1 + random.nextInt(2); i < n; i++) {
				debit(day(month, 1 + random.nextInt(28)), between(2400, 13800), DemoCatalog.PHARMACY);
			}
			for (int i = 0; i < 2; i++) {
				debit(day(month, 5 + i * 14 + random.nextInt(4)), between(14800, 21200), DemoCatalog.FUEL);
			}
			for (int i = 0, n = 1 + random.nextInt(2); i < n; i++) {
				debit(day(month, 1 + random.nextInt(28)), between(2800, 6400), DemoCatalog.CINEMA);
			}
		}

		/** Os fatos que acontecem uma vez: o reembolso, o estorno e os extraordinários. */
		private void oneOffs() {
			YearMonth dinner = current.minusMonths(2);
			debit(day(dinner, 14), 17200, DemoCatalog.RESTAURANT);
			in(day(dinner, 15), 8600, Operation.PIX, DemoCatalog.person(DemoCatalog.FRIEND), "Metade do jantar");

			YearMonth refund = current.minusMonths(1);
			out(day(refund, 12), 18990, Operation.PIX, DemoCatalog.company(DemoCatalog.APPLIANCES), null);
			add(day(refund, 14), BigDecimal.valueOf(18990, 2), Operation.PIX,
					"PIX DEVOLVIDO   " + DemoCatalog.bankName(DemoCatalog.APPLIANCES),
					DemoCatalog.company(DemoCatalog.APPLIANCES), null, null, false);

			out(day(current.minusMonths(4), 9), 148000, Operation.PIX, DemoCatalog.company(DemoCatalog.TRAVEL),
					"Passagens da viagem");
			out(day(current.minusMonths(3), 17), 48000, Operation.PIX, DemoCatalog.company(DemoCatalog.CLINIC), null);
			out(day(current.minusMonths(2), 21), 92000, Operation.PIX, DemoCatalog.company(DemoCatalog.GARAGE), null);
			debit(day(current.minusMonths(1), 27), 34000, DemoCatalog.GIFTS);
		}

		/** As saídas que ninguém cadastrou, de propósito, para a Revisão ter o que mostrar. */
		private void unclassified(YearMonth month, int count, boolean isCurrent) {
			int lastDay = isCurrent ? Math.max(1, today.getDayOfMonth() - 1) : month.lengthOfMonth();
			for (int i = 0; i < count; i++) {
				LocalDate date = day(month, 1 + random.nextInt(lastDay));
				boolean similar = isCurrent && i < DemoCatalog.SIMILAR_STORES.size();
				if (similar || random.nextInt(10) < 7) {
					String store = similar ? DemoCatalog.SIMILAR_STORES.get(i)
							: DemoCatalog.NEW_STORES.get(random.nextInt(DemoCatalog.NEW_STORES.size()));
					add(date, BigDecimal.valueOf(-between(2500, 21000), 2), Operation.DEBIT,
							debitDescription(date, store), DemoCatalog.company(store), null, null, true);
				}
				else {
					String person = DemoCatalog.NEW_PEOPLE.get(random.nextInt(DemoCatalog.NEW_PEOPLE.size()));
					add(date, BigDecimal.valueOf(-between(3000, 30000), 2), Operation.PIX,
							"PIX ENVIADO   " + DemoCatalog.bankName(person), DemoCatalog.person(person), null, null,
							true);
				}
			}
		}

		/** Ontem e hoje: o que ficou pendente e o que só chega na próxima sincronização. */
		private void recent() {
			LocalDate yesterday = today.minusDays(1);
			pending(yesterday, 14327, DemoCatalog.SUPERMARKET);
			pending(today, 2240, DemoCatalog.RIDES);
			pending(today, 7450, DemoCatalog.RESTAURANT_2);
			fresh(1890, DemoCatalog.BAKERY);
			fresh(3110, DemoCatalog.RIDES);
			cafeteria();
		}

		/**
		 * Seis idas à cafeteria, sem cadastro: as cinco mais antigas a demonstração classifica à mão, os cafés (8,50 a
		 * 9,00) em "Café" e os lanches (21,00 e 24,50) em "Lanches"; a última, um café de 9,00, fica na fila. Os 3
		 * cafés são a base da regra que a Revisão propõe: "esse valor vai para Café" (ADR-0040).
		 */
		private void cafeteria() {
			debit(today.minusDays(26), 2100, DemoCatalog.CAFETERIA);
			debit(today.minusDays(20), 850, DemoCatalog.CAFETERIA);
			debit(today.minusDays(14), 900, DemoCatalog.CAFETERIA);
			debit(today.minusDays(9), 2450, DemoCatalog.CAFETERIA);
			debit(today.minusDays(6), 850, DemoCatalog.CAFETERIA);
			debit(today.minusDays(2), 900, DemoCatalog.CAFETERIA);
		}

		private void pending(LocalDate date, int cents, String store) {
			add(date, BigDecimal.valueOf(-cents, 2), Operation.DEBIT, debitDescription(date, store),
					DemoCatalog.company(store), null, Phase.PENDING, false);
		}

		private void fresh(int cents, String store) {
			add(today, BigDecimal.valueOf(-cents, 2), Operation.DEBIT, debitDescription(today, store),
					DemoCatalog.company(store), null, Phase.NEW, false);
		}

		private void bill(LocalDate date, int cents, String company) {
			out(date, cents, Operation.BILL, DemoCatalog.company(company), null);
		}

		private void debit(LocalDate date, int cents, String store) {
			add(date, BigDecimal.valueOf(-cents, 2), Operation.DEBIT, debitDescription(date, store),
					DemoCatalog.company(store), null, null, false);
		}

		private void out(LocalDate date, int cents, Operation operation, Party party, String note) {
			add(date, BigDecimal.valueOf(-cents, 2), operation, describe(operation, party, false), party, note, null,
					false);
		}

		private void in(LocalDate date, int cents, Operation operation, Party party, String note) {
			add(date, BigDecimal.valueOf(cents, 2), operation, describe(operation, party, true), party, note, null,
					false);
		}

		private void add(LocalDate date, BigDecimal amount, Operation operation, String description, Party party,
				String note, Phase phase, boolean toClassify) {
			if (!date.isBefore(start) && !date.isAfter(today)) {
				drafts.add(new Draft(date, amount, operation, description, party, note, phase, toClassify));
			}
		}

		private static String describe(Operation operation, Party party, boolean income) {
			return switch (operation) {
				case PIX -> (income ? "PIX RECEBIDO   " : "PIX ENVIADO   ") + party.name();
				case SALARY -> "TED CONTA SALARIO   " + party.name();
				case BILL -> "PAGAMENTO BOLETO   " + party.name();
				case DEBIT -> throw new IllegalArgumentException("A compra no débito leva a data");
				case YIELD -> "REMUNERACAO APLICACAO AUTOMATICA";
			};
		}

		private static String debitDescription(LocalDate date, String store) {
			return "COMPRA NO DEBITO   %02d/%02d %s".formatted(date.getDayOfMonth(), date.getMonthValue(),
					DemoCatalog.bankName(store));
		}

		private static LocalDate day(YearMonth month, int day) {
			return month.atDay(Math.min(day, month.lengthOfMonth()));
		}

		private static LocalDate weekdayOnOrAfter(LocalDate date) {
			LocalDate result = date;
			while (result.getDayOfWeek() == DayOfWeek.SATURDAY || result.getDayOfWeek() == DayOfWeek.SUNDAY) {
				result = result.plusDays(1);
			}
			return result;
		}

		/** Centavos entre os limites, inclusive. */
		private int between(int minCents, int maxCents) {
			return minCents + random.nextInt(maxCents - minCents + 1);
		}

		private static BigDecimal money(int cents) {
			return BigDecimal.valueOf(cents, 2);
		}
	}
}
