package dev.financas.insights.domain.coverage;

/** Quanto de um mês tem lançamentos conferidos (ADR-0019). */
public enum CoverageLevel {
	/** Todos os dias até ontem (no mês corrente) ou o mês inteiro. */
	COVERED,
	/** Só parte dos dias: aparece marcado e fica fora das médias. */
	PARTIAL,
	/** Nenhum dia: o mês não tem dados. */
	NONE
}
