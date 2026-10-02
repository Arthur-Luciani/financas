package dev.financas.application.payee;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.payee.PayeeRule;
import dev.financas.domain.transaction.Counterparty;

/**
 * Casos de uso da tela Favorecidos: cadastrar uma chave do extrato, editar o cadastro e as
 * regras, juntar e separar nomes. Toda mudanca reaplica o cadastro nas transacoes alcancadas
 * ({@link PayeeReclassifier}) e devolve quantas mudaram.
 */
@Component
public class EditPayeeUseCase {

	private final PayeeRepository payeeRepository;
	private final CategoryRepository categoryRepository;
	private final PayeeReclassifier payeeReclassifier;
	private final ChangeRecorder recorder;

	public EditPayeeUseCase(PayeeRepository payeeRepository, CategoryRepository categoryRepository,
			PayeeReclassifier payeeReclassifier,
			ChangeRecorder recorder) {
		this.payeeRepository = payeeRepository;
		this.categoryRepository = categoryRepository;
		this.payeeReclassifier = payeeReclassifier;
		this.recorder = recorder;
	}

	/** Cadastra a chave do extrato (idempotente: devolve o cadastro que ja a tem). */
	@Transactional
	public Payee create(String key) {
		return recorder.within(ChangeCause.PAYEE, () -> createRecorded(key));
	}

	private Payee createRecorded(String key) {
		recorder.describe("Cadastro de favorecido: " + key);
		String normalized = Counterparty.key(key);
		if (normalized == null) {
			throw new IllegalArgumentException("Nome do extrato vazio");
		}
		return payeeRepository.findByKey(normalized)
			.orElseGet(() -> payeeRepository.save(Payee.createFor(normalized, Instant.now())));
	}

	/** @param defaultCategoryId nula = sem categoria padrao */
	public record Changes(String nickname, Long defaultCategoryId, boolean self) {
	}

	@Transactional
	public int update(long payeeId, Changes changes) {
		return recorder.within(ChangeCause.PAYEE, () -> updateRecorded(payeeId, changes));
	}

	private int updateRecorded(long payeeId, Changes changes) {
		if (changes.defaultCategoryId() != null) {
			categoryRepository.findActive(changes.defaultCategoryId());
		}
		Instant now = Instant.now();
		recorder.describe("Favorecido: " + Labels.payee(find(payeeId)));
		Payee payee = payeeRepository.save(find(payeeId).withNickname(changes.nickname(), now)
			.withDefaultCategory(changes.defaultCategoryId(), now)
			.withSelf(changes.self(), now));
		return payeeReclassifier.reapply(payee.aliases()).size();
	}

	/** Troca as regras com condicao (a ordem e a prioridade) e reaplica o cadastro. */
	@Transactional
	public int setRules(long payeeId, List<PayeeRule> rules) {
		return recorder.within(ChangeCause.PAYEE, () -> setRulesRecorded(payeeId, rules));
	}

	private int setRulesRecorded(long payeeId, List<PayeeRule> rules) {
		rules.stream()
			.map(PayeeRule::categoryId)
			.filter(Objects::nonNull)
			.forEach(categoryRepository::findActive);
		recorder.describe("Regras de " + Labels.payee(find(payeeId)));
		Payee payee = payeeRepository.save(find(payeeId).withRules(rules, Instant.now()));
		return payeeReclassifier.reapply(payee.aliases()).size();
	}

	/**
	 * Junta neste favorecido o dono de {@code key}: outro favorecido (que deixa de existir)
	 * ou uma chave ainda sem cadastro.
	 */
	@Transactional
	public int merge(long payeeId, String key) {
		return recorder.within(ChangeCause.PAYEE, () -> mergeRecorded(payeeId, key));
	}

	private int mergeRecorded(long payeeId, String key) {
		Payee payee = find(payeeId);
		String normalized = Counterparty.key(key);
		recorder.describe("Juntei " + key + " em " + Labels.payee(payee));
		if (normalized == null || payee.aliases().contains(normalized)) {
			throw new IllegalArgumentException("Nada para juntar");
		}
		Instant now = Instant.now();
		PayeeBook book = payeeRepository.book();
		Payee merged = book.byKey(normalized).map(other -> {
			payeeRepository.deleteById(other.id());
			return payee.merge(other, now);
		}).orElseGet(() -> payee.withAlias(normalized, now));
		payeeRepository.save(merged);
		return payeeReclassifier.reapply(merged.aliases()).size();
	}

	/** Separa um nome do extrato, que volta a ser uma chave sem cadastro. */
	@Transactional
	public int split(long payeeId, String key) {
		return recorder.within(ChangeCause.PAYEE, () -> splitRecorded(payeeId, key));
	}

	private int splitRecorded(long payeeId, String key) {
		Payee payee = find(payeeId);
		recorder.describe("Separei " + key + " de " + Labels.payee(payee));
		Payee rest = payeeRepository.save(payee.withoutAlias(key, Instant.now()));
		Set<String> keys = new HashSet<>(rest.aliases());
		keys.add(key);
		return payeeReclassifier.reapply(keys).size();
	}

	private Payee find(long id) {
		return payeeRepository.findById(id)
			.orElseThrow(() -> new NoSuchElementException("Favorecido " + id + " não existe"));
	}
}
