package dev.financas.insights.web.cycle;

import java.time.Instant;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.web.rule.RuleView;
import dev.financas.insights.application.cycle.GetCycleUseCase;
import dev.financas.insights.domain.cycle.Cycle;
import dev.financas.insights.domain.cycle.Learned;

/** O ciclo da última sincronização com novidade e o que o Cofre aprendeu na semana, para o Início. */
@RestController
class CycleController {

	/** Quantos aprendidos o Início mostra; o total vem junto. */
	static final int LEARNED_SHOWN = 3;

	private final GetCycleUseCase cycle;

	CycleController(GetCycleUseCase cycle) {
		this.cycle = cycle;
	}

	/**
	 * @param missing      das que ficaram para a pessoa, quantas ainda estão pendentes
	 * @param learned      os mais recentes, no máximo {@value #LEARNED_SHOWN}
	 * @param learnedTotal quantos foram aprendidos na semana
	 */
	record CycleView(Cycle.State state, Long batchId, Instant lastNewsAt, Instant lastSyncAt, int arrived,
			int classified, int leftForYou, int missing, List<LearnedView> learned, int learnedTotal) {
	}

	/**
	 * @param rule       a regra, em {@code RULE_NEW} e {@code RULE_EDITED}
	 * @param payeeName  o favorecido da regra, o da categoria padrão ou o que ficou ao juntar
	 * @param accountId  a categoria da regra ou a categoria padrão
	 * @param joinedName em {@code JOINED}, o nome que foi juntado
	 */
	record LearnedView(Learned.Kind kind, Instant at, RuleView rule, Long payeeId, String payeeName, Long accountId,
			String joinedName) {

		static LearnedView of(GetCycleUseCase.Item item) {
			Learned learned = item.learned();
			boolean byRule = item.rule() != null;
			return new LearnedView(learned.kind(), learned.at(), byRule ? RuleView.of(item.rule()) : null,
					byRule ? item.rule().when().payeeId() : Long.valueOf(learned.id()), item.payeeName(),
					item.accountId(), learned.joinedName());
		}
	}

	@GetMapping("/api/cycle")
	CycleView cycle() {
		GetCycleUseCase.View view = cycle.cycle();
		Cycle c = view.cycle();
		return new CycleView(c.state(), c.batchId(), c.lastNewsAt(), c.lastSyncAt(), c.arrived(), c.classified(),
				c.leftForYou(), c.missing(),
				view.learned().stream().limit(LEARNED_SHOWN).map(LearnedView::of).toList(), view.learned().size());
	}
}
