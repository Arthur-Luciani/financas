package dev.financas.boot.domain.demo;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.financas.boot.domain.demo.DemoLife.Category;
import dev.financas.boot.domain.demo.DemoLife.CompanySpec;
import dev.financas.boot.domain.demo.DemoLife.DocumentType;
import dev.financas.boot.domain.demo.DemoLife.Flow;
import dev.financas.boot.domain.demo.DemoLife.Party;
import dev.financas.boot.domain.demo.DemoLife.PayeeSpec;
import dev.financas.boot.domain.demo.DemoLife.Registry;
import dev.financas.boot.domain.demo.DemoLife.RuleSpec;

/**
 * Os nomes da demonstração, num lugar só (ADR-0024, item 3): a pessoa, o banco, as lojas, as empresas e as
 * pessoas do Pix são todos inventados, sem marca real; o usuário revisa esta lista no PR. Os documentos vêm de
 * {@link DemoDocuments} (dígito verificador errado de propósito).
 */
public final class DemoCatalog {

	public static final String PERSON = "Marina Tavares Duarte";

	public static final String BANK = "Banco Aurora";

	/** O banco e a agência que a conta mostra ("Como veio do banco"). */
	public static final String BRANCH = "0457";

	public static final String CHECKING_NUMBER = "0457/31208-5";

	public static final String SAVINGS_NUMBER = "0457/31208-9";

	public static final String CARD_NUMBER = "5530";

	static final String EMPLOYER = "Brisa Digital Serviços Ltda";

	static final String LANDLORD = "Imobiliária Casa Nova";

	static final String SUPERMARKET = "Mercado Girassol";

	/** A padaria que a demonstração reclassifica à mão (as 6 idas por mês dão o que o "pede regra" conta). */
	public static final String BAKERY = "Padaria Trigo Bom";

	static final String PHARMACY = "Farmácia Vida Plena";

	static final String GYM = "Academia Movimento";

	static final String STREAMING = "Tela+ Streaming";

	static final String MUSIC = "Ritmo Música Digital";

	static final String RIDES = "Vai Já Mobilidade";

	static final String DELIVERY = "Entrega Rápida Alimentos";

	static final String RESTAURANT = "Cantina do Porto";

	static final String RESTAURANT_2 = "Sabor de Casa Restaurante";

	static final String FUEL = "Posto Estrela";

	static final String POWER = "Companhia Elétrica Litoral";

	static final String WATER = "Águas do Vale Saneamento";

	static final String INTERNET = "Fibra Ligada Telecom";

	static final String MOBILE = "Nuvem Móvel";

	static final String CARD_ISSUER = "Banco Aurora Cartões";

	static final String CINEMA = "Cine Alameda";

	static final String TRAVEL = "Viagens Horizonte";

	static final String GARAGE = "Oficina Irmãos Lopes";

	static final String GIFTS = "Casa dos Presentes Ouro";

	static final String CLINIC = "Clínica Sorriso Odontologia";

	static final String APPLIANCES = "Eletro Fácil Utilidades";

	static final String FRIEND = "Caio Rezende Prado";

	/**
	 * A cafeteria que a demonstração cadastra sem categoria nem regra (com CNPJ no cadastro de empresas, para a revisão
	 * mostrar "No CNPJ"), classifica à mão (5 visitas antigas, em duas categorias) e deixa uma na fila: é o caso de "pede regra" que a Revisão mostra com a regra proposta (ADR-0039, ADR-0040).
	 * Fora do sorteio de {@link #NEW_STORES}: as visitas dela são fixas.
	 */
	public static final String CAFETERIA = "Cafeteria Grão Dourado";

	/** Lojas que ninguém cadastrou: caem em "A classificar". */
	static final List<String> NEW_STORES = List.of("Brechó da Vila", "Livraria Papel e Prosa", "Feira Sol Nascente",
			"Floricultura Jardim Azul", "Pet Shop Cauda Feliz", "Sorveteria Gelato Mio", "Barbearia Navalha",
			"Papelaria Ponto Final");

	/**
	 * Lojas que ninguém cadastrou, mas cujo nome começa igual ao de um favorecido cadastrado (mercado, padaria,
	 * farmácia, posto): a Revisão tem palpite "de nome parecido" para elas já na carga inicial.
	 */
	static final List<String> SIMILAR_STORES = List.of("Mercado Lua Nova", "Padaria Pão Quente",
			"Farmácia Bom Preço", "Posto Horizonte");

	/** Pessoas do Pix que ninguém cadastrou. */
	static final List<String> NEW_PEOPLE = List.of("Rafael Lemos Barbosa", "Beatriz Quintana Silva",
			"Otávio Brandão Neto", "Priscila Moura Campos", "Gustavo Reis Almeida");

	// categorias de despesa (dois níveis) e de receita
	static final String RENT = "Aluguel";

	static final String POWER_BILL = "Luz";

	static final String WATER_BILL = "Água";

	static final String INTERNET_BILL = "Internet";

	static final String PHONE = "Celular";

	static final String GROCERIES = "Supermercado";

	static final String BAKERY_CAT = "Padaria";

	static final String RESTAURANTS = "Restaurantes";

	static final String DELIVERY_CAT = "Delivery";

	static final String RIDES_CAT = "Aplicativo";

	static final String FUEL_CAT = "Combustível";

	static final String CAR_REPAIR = "Manutenção do carro";

	static final String PHARMACY_CAT = "Farmácia";

	static final String GYM_CAT = "Academia";

	static final String DENTIST = "Dentista";

	static final String SUBSCRIPTIONS = "Assinaturas";

	static final String LEISURE = "Cinema e passeios";

	static final String GIFTS_CAT = "Presentes";

	static final String TICKETS = "Passagens";

	static final String HOME_ITEMS = "Utensílios";

	static final String CARD_BILL = "Fatura do cartão";

	static final String SALARY_CAT = "Salário";

	private DemoCatalog() {
	}

	/** O nome como o banco o informa: maiúsculas, sem acento. */
	public static String bankName(String name) {
		return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
	}

	static Party company(String name) {
		return new Party(bankName(name), companyDocument(name), DocumentType.CNPJ);
	}

	/** O segundo restaurante é a filial 2 do primeiro: o mesmo CNPJ base (a sugestão "mesma empresa"). */
	private static String companyDocument(String name) {
		return RESTAURANT_2.equals(name) ? DemoDocuments.cnpj(RESTAURANT, 2) : DemoDocuments.cnpj(name);
	}

	static Party person(String name) {
		return new Party(bankName(name), DemoDocuments.cpf(name), DocumentType.CPF);
	}

	public static Party holder() {
		return person(PERSON);
	}

	/** O cadastro que a demonstração grava numa alteração só: categorias, favorecidos e regras. */
	static Registry registry() {
		List<Category> categories = List.of(
				new Category("Moradia", Flow.EXPENSE, List.of(RENT, POWER_BILL, WATER_BILL, INTERNET_BILL, PHONE)),
				new Category("Mercado", Flow.EXPENSE, List.of(GROCERIES, BAKERY_CAT)),
				new Category("Alimentação fora", Flow.EXPENSE, List.of(RESTAURANTS, DELIVERY_CAT)),
				new Category("Transporte", Flow.EXPENSE, List.of(RIDES_CAT, FUEL_CAT, CAR_REPAIR)),
				new Category("Saúde", Flow.EXPENSE, List.of(PHARMACY_CAT, GYM_CAT, DENTIST)),
				new Category("Lazer", Flow.EXPENSE, List.of(SUBSCRIPTIONS, LEISURE, GIFTS_CAT)),
				new Category("Viagens", Flow.EXPENSE, List.of(TICKETS)),
				new Category("Casa", Flow.EXPENSE, List.of(HOME_ITEMS)),
				new Category(CARD_BILL, Flow.EXPENSE, List.of()),
				new Category(SALARY_CAT, Flow.INCOME, List.of()));
		List<PayeeSpec> payees = List.of(payee(LANDLORD, RENT), payee(POWER, POWER_BILL), payee(WATER, WATER_BILL),
				payee(INTERNET, INTERNET_BILL), payee(MOBILE, PHONE), payee(SUPERMARKET, GROCERIES),
				payee(BAKERY, BAKERY_CAT), payee(RESTAURANT, RESTAURANTS), payee(RESTAURANT_2, RESTAURANTS),
				payee(DELIVERY, DELIVERY_CAT), payee(RIDES, RIDES_CAT), payee(FUEL, FUEL_CAT),
				payee(GARAGE, CAR_REPAIR), payee(PHARMACY, PHARMACY_CAT), payee(GYM, GYM_CAT),
				payee(CLINIC, DENTIST), payee(STREAMING, SUBSCRIPTIONS), payee(MUSIC, SUBSCRIPTIONS),
				payee(CINEMA, LEISURE), payee(GIFTS, GIFTS_CAT), payee(TRAVEL, TICKETS),
				payee(APPLIANCES, HOME_ITEMS), payee(CARD_ISSUER, CARD_BILL), payee(EMPLOYER, null), payee(CAFETERIA, null),
				new PayeeSpec(FRIEND, List.of(bankName(FRIEND)), person(FRIEND).document(), RESTAURANTS, false),
				new PayeeSpec("Eu mesma (poupança)", List.of(bankName(PERSON)), holder().document(), null, true));
		List<RuleSpec> rules = List.of(
				new RuleSpec("Salário", EMPLOYER, true, null, null, SALARY_CAT, false),
				new RuleSpec("Aluguel", LANDLORD, false, null, null, RENT, false),
				new RuleSpec("Mensalidade da academia", GYM, false, new BigDecimal("129.90"), new BigDecimal("129.90"),
						GYM_CAT, false),
				new RuleSpec("Combustível", FUEL, false, new BigDecimal("100.00"), null, FUEL_CAT, false),
				new RuleSpec("Passagem aérea", TRAVEL, false, null, null, TICKETS, true),
				new RuleSpec("Conserto do carro", GARAGE, false, null, null, CAR_REPAIR, true),
				new RuleSpec("Presente", GIFTS, false, null, null, GIFTS_CAT, true));
		return new Registry(categories, payees, rules, companies(payees));
	}

	/**
	 * Os CNPJs fictícios com nome fantasia e CNAE inventados. Os dois restaurantes e a entrega de comida são da classe
	 * 56112, para o palpite "mesmo ramo" ter o que mostrar; o empregador só tem razão social.
	 */
	private static List<CompanySpec> companies(List<PayeeSpec> payees) {
		Map<String, String> cnaes = Map.of(RESTAURANT, "5611203", RESTAURANT_2, "5611203", DELIVERY, "5611201",
				BAKERY, "1091102", CAFETERIA, "5611205", SUPERMARKET, "4711302", PHARMACY, "4771701", FUEL, "4731800", GYM, "9313100");
		Map<String, String> cnaeDescriptions = Map.of("5611203", "Lanchonetes, casas de chá, de sucos e similares",
				"5611201", "Restaurantes e similares", "1091102", "Fabricação de produtos de padaria e confeitaria",
				"5611205", "Bares e outros estabelecimentos especializados em servir bebidas", "4711302",
				"Comércio varejista de mercadorias em geral, com predominância de produtos alimentícios",
				"4771701", "Comércio varejista de produtos farmacêuticos, sem manipulação de fórmulas", "4731800",
				"Comércio varejista de combustíveis para veículos automotores", "9313100", "Atividades de condicionamento físico");
		return payees.stream()
			.filter(spec -> spec.document().replaceAll("\\D", "").length() == 14)
			.map(spec -> {
				String name = spec.nickname();
				String tradeName = EMPLOYER.equals(name) ? null : name + " Comércio";
				return new CompanySpec(spec.document().replaceAll("\\D", ""), tradeName, name.toUpperCase(Locale.ROOT) + " LTDA",
						cnaes.get(name), cnaes.containsKey(name) ? cnaeDescriptions.get(cnaes.get(name)) : null);
			})
			.toList();
	}

	private static PayeeSpec payee(String name, String category) {
		return new PayeeSpec(name, List.of(bankName(name)), company(name).document(), category, false);
	}
}
