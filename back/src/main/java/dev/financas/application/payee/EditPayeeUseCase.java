package dev.financas.application.payee;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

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
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.Counterparty;

/**
 * Casos de uso da tela Favorecidos: cadastrar uma chave do extrato, editar o cadastro e as
 * regras do favorecido, juntar e separar nomes. Toda mudanca reaplica o cadastro nas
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
	 * Troca as regras do favorecido (as que tem ele como condicao), na ordem dada, e reaplica
	 * o cadastro. As que vem com id sao editadas no lugar; as sem id sao criadas; as que
	 * faltam sao excluidas. O bloco do favorecido fica onde estava a primeira regra dele na
	 * lista geral (ou no topo, se ele nao tinha nenhuma), e a lista e renumerada.
	 */
	@Transactional
	public int setRules(long payeeId, List<Rule> rules) {
		return recorder.within(ChangeCause.PAYEE, () -> setRulesRecorded(payeeId, rules));
	}

	private int setRulesRecorded(long payeeId, List<Rule> rules) {
		rules.stream()
			.map(Rule::categoryId)
			.filter(Objects::nonNull)
			.forEach(categoryRepository::findActive);
		Payee payee = find(payeeId);
		recorder.describe("Regras de " + Labels.payee(payee));
		Classifier classifier = reclassifier.classifier();
		List<Rule> own = rules.stream().map(r -> r.withPayee(payeeId)).toList();
		for (Rule rule : own) {
			if (classifier.onlyIdentifiesGeneric(rule)) {
				throw new IllegalArgumentException(
						"Favorecido genérico agrega compras diferentes: acrescente uma condição (valor, descrição…)");
			}
		}

		List<Rule> all = new ArrayList<>(classifier.rules());
		int at = 0;
		for (int i = 0; i < all.size(); i++) {
			if (Objects.equals(all.get(i).payeeId(), payeeId)) {
				at = i;
				break;
			}
		}
		List<Long> kept = own.stream().map(Rule::id).filter(Objects::nonNull).toList();
		for (Rule old : all) {
			if (Objects.equals(old.payeeId(), payeeId) && !kept.contains(old.id())) {
				ruleRepository.deleteById(old.id());
			}
		}
		List<Rule> others = all.stream().filter(r -> !Objects.equals(r.payeeId(), payeeId)).toList();
		List<Rule> ordered = new ArrayList<>(others.subList(0, Math.min(at, others.size())));
		ordered.addAll(own);
		ordered.addAll(others.subList(Math.min(at, others.size()), others.size()));
		for (int i = 0; i < ordered.size(); i++) {
			Rule rule = ordered.get(i);
			// as do favorecido sempre (podem ter mudado); as outras so se mudaram de lugar
			if (Objects.equals(rule.payeeId(), payeeId) || rule.priority() != i + 1) {
				ruleRepository.save(rule.withPriority(i + 1));
			}
		}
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
