package dev.financas.domain.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import dev.financas.domain.statement.StatementLine;

/**
 * Uma movimentacao da conta (gasto ou entrada), originada de uma linha de extrato
 * importado. Comeca pendente (sem categoria) e e categorizada pelo sistema, por uma regra
 * aprendida ou pelo usuario na revisao ({@link CategorySource}).
 *
 * Entidade de dominio pura, imutavel: as mudancas devolvem uma nova instancia.
 */
public final class Transaction {

	/** Tamanho maximo do nome dado pelo usuario. */
	public static final int MAX_TITLE_LENGTH = 60;

	private final Long id;
	private final long statementId;
	private final int sequence;
	private final LocalDate date;
	private final LocalDate purchaseDate;
	private final TransactionKind kind;
	private final String description;
	private final String counterparty;
	private final String documentNumber;
	private final BigDecimal amount;
	private final Long categoryId;
	private final CategorySource categorySource;
	private final boolean extraordinary;
	private final String note;
	private final String title;
	private final String rawText;
	private final Instant createdAt;
	private final Resolution resolution;

	private Transaction(Long id, long statementId, int sequence, LocalDate date, LocalDate purchaseDate,
			TransactionKind kind, String description, String counterparty, String documentNumber, BigDecimal amount,
			Long categoryId, CategorySource categorySource, boolean extraordinary, String note, String title,
			String rawText, Instant createdAt, Resolution resolution) {
		this.id = id;
		this.statementId = statementId;
		this.sequence = sequence;
		this.date = Objects.requireNonNull(date, "date must not be null");
		this.purchaseDate = purchaseDate;
		this.kind = Objects.requireNonNull(kind, "kind must not be null");
		this.description = Objects.requireNonNull(description, "description must not be null");
		this.counterparty = counterparty;
		this.documentNumber = documentNumber;
		this.amount = Objects.requireNonNull(amount, "amount must not be null");
		if (!kind.accepts(amount)) {
			throw new IllegalArgumentException("Lançamento incoerente: " + kind + " (\"" + description
					+ "\") não pode ter valor " + amount.toPlainString());
		}
		if ((categoryId == null) != (categorySource == null)) {
			throw new IllegalArgumentException("categoryId e categorySource devem vir juntos");
		}
		this.categoryId = categoryId;
		this.categorySource = categorySource;
		this.extraordinary = extraordinary;
		this.note = note == null || note.isBlank() ? null : note.strip();
		this.title = title == null || title.isBlank() ? null : title.strip();
		if (this.title != null && this.title.length() > MAX_TITLE_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + MAX_TITLE_LENGTH + " caracteres");
		}
		this.rawText = rawText;
		this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
		this.resolution = resolution;
	}

	/**
	 * Cria a transacao (pendente) a partir da linha {@code sequence} (base 0, ordem do
	 * extrato) de um extrato ja persistido.
	 */
	public static Transaction fromStatementLine(long statementId, int sequence, StatementLine line, Instant now) {
		return new Transaction(null, statementId, sequence, line.postingDate(), line.purchaseDate(), line.kind(),
				line.description(), line.counterparty(), line.documentNumber(), line.amount(), null, null, false, null, null,
				line.rawText(), now, null);
	}

	/** Reconstroi uma transacao ja existente (vinda da persistencia), ainda sem resolucao. */
	public static Transaction reconstruct(Long id, long statementId, int sequence, LocalDate date,
			LocalDate purchaseDate, TransactionKind kind, String description, String counterparty,
			String documentNumber, BigDecimal amount, Long categoryId, CategorySource categorySource,
			boolean extraordinary, String note, String title, String rawText, Instant createdAt) {
		return reconstruct(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt, null);
	}

	/** Reconstroi uma transacao ja existente (vinda da persistencia), com a resolucao gravada. */
	public static Transaction reconstruct(Long id, long statementId, int sequence, LocalDate date,
			LocalDate purchaseDate, TransactionKind kind, String description, String counterparty,
			String documentNumber, BigDecimal amount, Long categoryId, CategorySource categorySource,
			boolean extraordinary, String note, String title, String rawText, Instant createdAt,
			Resolution resolution) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt,
				resolution);
	}

	public Transaction categorize(long categoryId, CategorySource source) {
		Objects.requireNonNull(source, "source must not be null");
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, source, extraordinary, note, title, rawText, createdAt, resolution);
	}

	/**
	 * Volta as decisoes a um estado gravado no historico (desfazer, ADR-0010). Os fatos do
	 * extrato nao mudam.
	 */
	public Transaction withDecisions(Long categoryId, CategorySource source, boolean extraordinary, String title,
			String note) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, source, extraordinary, note, title, rawText, createdAt, resolution);
	}

	/**
	 * Os fatos relidos do extrato (reprocessar, ADR-0010), na posicao {@code sequence}. As
	 * decisoes (categoria, nome, anotacao, extraordinario) ficam como estao.
	 */
	public Transaction withFacts(int sequence, StatementLine line) {
		return new Transaction(id, statementId, sequence, line.postingDate(), line.purchaseDate(), line.kind(),
				line.description(), line.counterparty(), line.documentNumber(), line.amount(), categoryId, categorySource,
				extraordinary, note, title, line.rawText(), createdAt, resolution);
	}

	/** Os fatos (e a posicao) de outra fotografia desta transacao; as decisoes ficam (desfazer releitura). */
	public Transaction withFactsOf(Transaction other) {
		return new Transaction(id, other.statementId, other.sequence, other.date, other.purchaseDate, other.kind,
				other.description, other.counterparty, other.documentNumber, other.amount, categoryId, categorySource,
				extraordinary, note, title, other.rawText, createdAt, resolution);
	}

	/** A mesma transacao em outra posicao do extrato. */
	public Transaction withSequence(int sequence) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt, resolution);
	}

	/** Os fatos desta transacao sao os desta linha do extrato? */
	public boolean hasFactsOf(StatementLine line) {
		return date.equals(line.postingDate()) && Objects.equals(purchaseDate, line.purchaseDate())
				&& kind == line.kind() && description.equals(line.description())
				&& Objects.equals(counterparty, line.counterparty())
				&& Objects.equals(documentNumber, line.documentNumber()) && amount.compareTo(line.amount()) == 0
				&& Objects.equals(rawText, line.rawText());
	}

	/** Volta a ser pendente (desfazer na revisao). */
	public Transaction uncategorize() {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, null, null, false, note, title, rawText, createdAt, resolution);
	}

	public Transaction withExtraordinary(boolean extraordinary) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt, resolution);
	}

	/** A anotacao do usuario ("aula de bateria"); vazia remove. */
	public Transaction withNote(String note) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt, resolution);
	}

	/**
	 * O nome que o usuario deu a esta transacao ("Churrasco"); vazio remove e a tela volta
	 * a mostrar o favorecido. Vale so para ela: nenhuma regra o sobrescreve.
	 */
	public Transaction withTitle(String title) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt, resolution);
	}

	public boolean isPending() {
		return categoryId == null;
	}

	/**
	 * O que o extrato diz desta transacao: o favorecido ou, sem ele, a descricao. Rendimento
	 * nao tem favorecido e vira "Rendimento da aplicacao".
	 */
	public String originalName() {
		if (kind == TransactionKind.INVESTMENT_YIELD) {
			return "Rendimento da aplicação";
		}
		return counterparty != null ? counterparty : description;
	}

	/** Chave do favorecido para as regras aprendidas (ver {@link Counterparty#key}). */
	public String counterpartyKey() {
		return Counterparty.key(counterparty);
	}

	/**
	 * Padrao do "lembrar para as proximas" na revisao: sim para estabelecimento/empresa;
	 * nao para favorecido generico (PIX Marketplace) e para Pix/TED que parece ir para uma
	 * pessoa - cada pagamento a uma pessoa pode ser uma coisa diferente.
	 */
	public boolean remembersByDefault() {
		String key = counterpartyKey();
		if (key == null || Counterparty.isGeneric(key)) {
			return false;
		}
		boolean personToPerson = kind == TransactionKind.PIX_SENT || kind == TransactionKind.PIX_RECEIVED
				|| kind == TransactionKind.TRANSFER_SENT || kind == TransactionKind.TRANSFER_RECEIVED;
		return !(personToPerson && Counterparty.looksLikePerson(key));
	}

	public Long id() {
		return id;
	}

	public long statementId() {
		return statementId;
	}

	public int sequence() {
		return sequence;
	}

	public LocalDate date() {
		return date;
	}

	public LocalDate purchaseDate() {
		return purchaseDate;
	}

	public TransactionKind kind() {
		return kind;
	}

	public String description() {
		return description;
	}

	public String counterparty() {
		return counterparty;
	}

	public String documentNumber() {
		return documentNumber;
	}

	public BigDecimal amount() {
		return amount;
	}

	public Long categoryId() {
		return categoryId;
	}

	public CategorySource categorySource() {
		return categorySource;
	}

	public boolean extraordinary() {
		return extraordinary;
	}

	/** Anotacao do usuario; nula se nao ha. */
	public String note() {
		return note;
	}

	/**
	 * Completa o texto original de uma transacao importada antes de ele ser guardado
	 * (ADR-0010). Os outros fatos nao mudam por aqui.
	 */
	public Transaction withRawText(String rawText) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt, resolution);
	}

	/** As linhas do extrato desta movimentacao, como sairam do PDF; nulo se nao guardado. */
	public String rawText() {
		return rawText;
	}

	/** Nome dado pelo usuario; nulo se nao ha (a tela mostra o favorecido). */
	public String title() {
		return title;
	}

	public Instant createdAt() {
		return createdAt;
	}

	/**
	 * O que o cadastro resolveu para esta transacao (nome, favorecido, regras), gravado
	 * junto dela; nulo numa transacao nova ate o fim do lote que a criou.
	 */
	public Resolution resolution() {
		return resolution;
	}

	/** A mesma transacao com o que o cadastro resolveu para ela (ver {@link Resolution}). */
	public Transaction withResolution(Resolution resolution) {
		return new Transaction(id, statementId, sequence, date, purchaseDate, kind, description, counterparty,
				documentNumber, amount, categoryId, categorySource, extraordinary, note, title, rawText, createdAt,
				resolution);
	}
}
