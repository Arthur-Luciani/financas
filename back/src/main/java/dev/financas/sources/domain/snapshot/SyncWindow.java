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

	/**
	 * A janela da primeira sincronização.
	 *
	 * @param since o início do histórico escolhido pelo usuário; nulo = o que a fonte libera
	 */
	public static SyncWindow first(LocalDate today, LocalDate since) {
		LocalDate limit = today.minusMonths(FIRST_MONTHS);
		return new SyncWindow(since != null && since.isAfter(limit) ? since : limit);
	}

	/**
	 * A data cabe no histórico? O que é anterior ao início fica de fora (a fonte filtra por um instante
	 * em UTC, então o fim do dia anterior pode vir).
	 *
	 * @param since o início do histórico; nulo = tudo cabe
	 */
	public static boolean withinHistory(LocalDate date, LocalDate since) {
		return since == null || !date.isBefore(since);
	}

	/**
	 * A janela das sincronizações seguintes.
	 *
	 * @param oldestOpenPending a data do pendente mais antigo que ainda não foi efetivado nem removido (a
	 *                          janela começa um dia antes dele, para ele poder sumir ou ser efetivado);
	 *                          nula se não há
	 */
	public static SyncWindow next(LocalDate today, LocalDate oldestOpenPending) {
		LocalDate from = today.minusDays(NEXT_DAYS);
		if (oldestOpenPending != null && !oldestOpenPending.isAfter(from)) {
			// um dia antes: a faixa de remoção começa no dia seguinte, e o pendente tem de estar nela
			return new SyncWindow(oldestOpenPending.minusDays(1));
		}
		return new SyncWindow(from);
	}

	/**
	 * Onde algo já visto pode ter sumido: a janela sem o primeiro dia, porque a fonte filtra por um
	 * instante e a data pode ter caído no dia anterior pelo fuso.
	 */
	public DateRange removalRange() {
		return new DateRange(from.plusDays(1), LocalDate.MAX);
	}
}
