package dev.financas.sources.domain.snapshot;

import java.time.LocalDate;
import java.util.Objects;

import dev.financas.ledger.domain.balance.DateRange;

/**
 * O que uma sincronização pede à fonte: as transações a partir de {@link #from} (sem fim, para vir
 * também o que está datado no futuro). Sem webhook, a ausência de algo já visto nesse intervalo é o
 * único aviso de que a fonte o removeu.
 */
public record SyncWindow(LocalDate from) {

	/** Quanto histórico a primeira sincronização pede (o Open Finance libera até 12 meses). */
	public static final int FIRST_MONTHS = 12;

	/** Quanto as sincronizações seguintes releem, para pegar revisões e remoções. */
	public static final int NEXT_DAYS = 30;

	public SyncWindow {
		Objects.requireNonNull(from, "from must not be null");
	}

	public static SyncWindow first(LocalDate today) {
		return new SyncWindow(today.minusMonths(FIRST_MONTHS));
	}

	/**
	 * @param oldestOpenPending a data do pendente mais antigo que ainda não foi efetivado nem removido;
	 *                          nula se não há
	 */
	public static SyncWindow next(LocalDate today, LocalDate oldestOpenPending) {
		LocalDate from = today.minusDays(NEXT_DAYS);
		return new SyncWindow(oldestOpenPending != null && oldestOpenPending.isBefore(from) ? oldestOpenPending : from);
	}

	/**
	 * Onde algo já visto pode ter sumido: a janela sem o primeiro dia, porque a fonte filtra por um
	 * instante e a data pode ter caído no dia anterior pelo fuso.
	 */
	public DateRange removalRange() {
		return new DateRange(from.plusDays(1), LocalDate.MAX);
	}
}
