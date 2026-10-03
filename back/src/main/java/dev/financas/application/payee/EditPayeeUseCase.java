package dev.financas.application.payee;

import java.time.Instant;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.application.rule.Reclassifier;
import dev.financas.application.rule.RuleRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.Counterparty;

/**
 * Casos de uso da tela Favorecidos: cadastrar uma chave do extrato, editar o cadastro,
 * juntar e separar nomes (as regras ficam na tela Regras, ADR-0012). Toda mudanca reaplica o cadastro nas
 * transacoes alcancadas ({@link Reclassifier}) e devolve quantas mudaram.
 */
@Component
public class EditPayeeUseCase {

	private final PayeeRepository payeeRepository;
	private final CategoryRepository categoryRepository;
	private final RuleRepository ruleRepository;
	private final Reclassifier reclassifier;
	private final ChangeRecorder recorder;

	public EditPayeeUseCase(PayeeRepository payeeRepository, CategoryRepository categoryRepository,
			RuleRepository ruleRepository, Reclassifier reclassifier, ChangeRecorder recorder) {
		this.payeeRepository = payeeRepository;
		this.categoryRepository = categoryRepository;
		this.ruleRepository = ruleRepository;
		this.reclassifier = reclassifier;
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
		payeeRepository.save(find(payeeId).withNickname(changes.nickname(), now)
			.withDefaultCategory(changes.defaultCategoryId(), now)
			.withSelf(changes.self(), now));
		return reclassifier.reapply().size();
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
			// as regras do outro passam a ser deste
			for (Rule rule : ruleRepository.findAll()) {
				if (other.id().equals(rule.payeeId())) {
					ruleRepository.save(rule.withPayee(payee.id()));
				}
			}
			payeeRepository.deleteById(other.id());
			return payee.merge(other, now);
		}).orElseGet(() -> payee.withAlias(normalized, now));
		payeeRepository.save(merged);
		return reclassifier.reapply().size();
	}

	/** Separa um nome do extrato, que volta a ser uma chave sem cadastro. */
	@Transactional
	public int split(long payeeId, String key) {
		return recorder.within(ChangeCause.PAYEE, () -> splitRecorded(payeeId, key));
	}

	private int splitRecorded(long payeeId, String key) {
		Payee payee = find(payeeId);
		recorder.describe("Separei " + key + " de " + Labels.payee(payee));
		payeeRepository.save(payee.withoutAlias(key, Instant.now()));
		return reclassifier.reapply().size();
	}

	private Payee find(long id) {
		return payeeRepository.findById(id)
			.orElseThrow(() -> new NoSuchElementException("Favorecido " + id + " não existe"));
	}
}
