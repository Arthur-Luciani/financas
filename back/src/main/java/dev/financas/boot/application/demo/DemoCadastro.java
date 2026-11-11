package dev.financas.boot.application.demo;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.boot.domain.demo.DemoLife.Category;
import dev.financas.boot.domain.demo.DemoLife.Flow;
import dev.financas.boot.domain.demo.DemoLife.PayeeSpec;
import dev.financas.boot.domain.demo.DemoLife.Registry;
import dev.financas.boot.domain.demo.DemoLife.RuleSpec;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;

/**
 * Grava o cadastro da demonstração (categorias, favorecidos e regras) numa alteração só, {@link ChangeCause#DEMO},
 * pelos casos de uso de sempre: o histórico guarda o antes e o depois e a alteração se desfaz inteira (ADR-0024,
 * item 3). O cadastro chega depois das transações sincronizadas, então alcança também as já classificadas
 * (as entradas, que o automático já pôs em Receitas).
 */
@Component
@Profile(SeedDemoUseCase.PROFILE)
public class DemoCadastro {

	private final ChangeRecorder recorder;

	private final CreateAccountUseCase createAccount;

	private final EditPayeesUseCase editPayees;

	private final EditRulesUseCase editRules;

	private final Reclassifier reclassifier;

	public DemoCadastro(ChangeRecorder recorder, CreateAccountUseCase createAccount, EditPayeesUseCase editPayees,
			EditRulesUseCase editRules, Reclassifier reclassifier) {
		this.recorder = recorder;
		this.createAccount = createAccount;
		this.editPayees = editPayees;
		this.editRules = editRules;
		this.reclassifier = reclassifier;
	}

	/**
	 * Cria as categorias da demonstração e devolve a alteração e o id de cada uma.
	 *
	 * @return a alteração e o id de cada categoria pelo nome
	 */
	@Transactional
	public Recorded<Map<String, Long>> register(Registry registry) {
		return recorder.recorded(ChangeCause.DEMO, () -> {
			Map<String, Long> categories = categories(registry);
			registry.payees().forEach(spec -> payee(spec, categories));
			registry.rules().forEach(spec -> rule(spec, categories));
			reclassifier.reapplyAll();
			recorder.describe(ChangeCause.DEMO.label());
			return categories;
		});
	}

	private Map<String, Long> categories(Registry registry) {
		Map<String, Long> ids = new LinkedHashMap<>();
		for (Category category : registry.categories()) {
			AccountClass klass = category.flow() == Flow.INCOME ? AccountClass.INCOME : AccountClass.EXPENSE;
			long parentId = createAccount
				.execute(new CreateAccountUseCase.Command(category.name(), AccountType.CATEGORY, klass, null, null, null,
						null))
				.value()
				.id();
			ids.put(category.name(), parentId);
			for (String child : category.children()) {
				long childId = createAccount
					.execute(new CreateAccountUseCase.Command(child, null, null, parentId, null, null, null))
					.value()
					.id();
				ids.put(child, childId);
			}
		}
		return ids;
	}

	private void payee(PayeeSpec spec, Map<String, Long> categories) {
		Set<PayeeIdentifier> identifiers = new LinkedHashSet<>();
		spec.names().forEach(name -> identifiers.add(PayeeIdentifier.name(name)));
		if (spec.document() != null) {
			identifiers.add(PayeeIdentifier.document(spec.document()));
		}
		Payee payee = editPayees.save(Payee.createFor(identifiers).withNickname(spec.nickname()));
		Long account = spec.ownUntracked() ? Long.valueOf(editPayees.ownUntrackedId())
				: spec.category() == null ? null : categories.get(spec.category());
		if (account != null) {
			editPayees.alwaysTo(payee, Optional.empty(), account);
		}
	}

	private void rule(RuleSpec spec, Map<String, Long> categories) {
		Rule.Conditions.Builder when = Rule.Conditions.builder()
			.counterparty(new TextMatch(TextMatch.Op.IS, spec.counterpartyName()))
			.amount(spec.amountMin(), spec.amountMax());
		if (spec.income() != null) {
			when.direction(spec.income() ? Direction.IN : Direction.OUT);
		}
		editRules.create(Rule.of(when.build(),
				new Rule.Actions(spec.title(), categories.get(spec.category()), spec.extraordinary())));
	}
}
