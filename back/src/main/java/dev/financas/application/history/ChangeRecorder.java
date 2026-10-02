package dev.financas.application.history;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import dev.financas.domain.payee.Payee;
import dev.financas.domain.transaction.Transaction;

/**
 * Registrador de mudancas do historico (ADR-0010). Os casos de uso que mudam decisoes
 * abrem um lote com {@link #within}; os repositorios de transacoes e de favorecidos
 * ({@link RecordingTransactionRepository}, {@link RecordingPayeeRepository}) anotam nele
 * o antes e o depois de cada gravacao; ao fim, o lote e gravado no {@link ChangeHistory}
 * na mesma transacao de banco do caso de uso.
 *
 * <ul>
 * <li>Um lote dentro de outro entra no de fora (o import contem a categorizacao
 * automatica).</li>
 * <li>Varias gravacoes da mesma transacao no lote viram uma mudanca so: o primeiro antes e
 * o ultimo depois. O que voltou ao que era nao entra.</li>
 * <li>Lote sem mudanca nao e gravado.</li>
 * <li>Mudar uma decisao fora de um lote e erro: nenhum caminho escapa do historico.</li>
 * </ul>
 */
@Component
public class ChangeRecorder {

	private final ChangeHistory history;
	private final ThreadLocal<Open> current = new ThreadLocal<>();
	/** O lote gravado pela ultima acao desta thread (para a resposta poder oferecer desfazer). */
	private final ThreadLocal<Long> lastBatchId = new ThreadLocal<>();

	public ChangeRecorder(ChangeHistory history) {
		this.history = history;
	}

	/** Roda {@code work} dentro de um lote (ou do lote ja aberto) e grava o lote ao fim. */
	public <T> T within(ChangeCause cause, Supplier<T> work) {
		Open open = current.get();
		boolean outermost = open == null;
		if (outermost) {
			open = new Open(cause);
			current.set(open);
			lastBatchId.remove();
		}
		try {
			T result = work.get();
			if (outermost && !open.isEmpty()) {
				lastBatchId.set(history.save(open.toBatch(Instant.now())));
			}
			return result;
		}
		finally {
			if (outermost) {
				current.remove();
			}
		}
	}

	public void within(ChangeCause cause, Runnable work) {
		within(cause, () -> {
			work.run();
			return null;
		});
	}

	/**
	 * O id do lote gravado pela ultima acao desta thread; nulo se ela nao mudou nada. Os
	 * controllers devolvem na resposta, para a tela oferecer "Desfazer".
	 */
	public Long lastBatchId() {
		return lastBatchId.get();
	}

	/** O lote aberto e o desfazer de {@code batchId}. */
	void markUndoes(long batchId) {
		openFor("desfazer " + batchId).undoes = batchId;
	}

	/** O texto do lote aberto para a tela; a ultima descricao vale. */
	public void describe(String summary) {
		Open open = current.get();
		if (open != null) {
			open.summary = summary;
		}
	}

	/** Anota a mudanca de decisoes de uma transacao ja existente. */
	void transactionChanged(Transaction before, Transaction after) {
		TransactionDecision b = TransactionDecision.of(before);
		TransactionDecision a = TransactionDecision.of(after);
		Open current = this.current.get();
		if (b.equals(a) && (current == null || !current.transactions.containsKey(after.id()))) {
			return; // nada mudou (gravar sem mudar decisao nao precisa de lote)
		}
		Open open = openFor("transacao " + after.id());
		ChangeBatch.TransactionChange earlier = open.transactions.get(after.id());
		TransactionDecision first = earlier != null ? earlier.before() : b;
		if (first.equals(a)) {
			open.transactions.remove(after.id());
		}
		else {
			open.transactions.put(after.id(), new ChangeBatch.TransactionChange(after.id(), first, a));
		}
	}

	/** Anota a mudanca no cadastro de um favorecido (nulo antes = criado; nulo depois = removido). */
	void payeeChanged(long payeeId, Payee before, Payee after) {
		Open current = this.current.get();
		if (sameState(before, after) && (current == null || !current.payees.containsKey(payeeId))) {
			return; // nada mudou
		}
		Open open = openFor("favorecido " + payeeId);
		ChangeBatch.PayeeChange earlier = open.payees.get(payeeId);
		Payee first = earlier != null ? earlier.before() : before;
		if (sameState(first, after)) {
			open.payees.remove(payeeId);
		}
		else {
			open.payees.put(payeeId, new ChangeBatch.PayeeChange(payeeId, first, after));
		}
	}

	private Open openFor(String what) {
		Open open = current.get();
		if (open == null) {
			throw new IllegalStateException(
					"Mudança de decisão fora de um lote do histórico (" + what + "): abra com ChangeRecorder.within");
		}
		return open;
	}

	/** O cadastro do favorecido e o mesmo? (nao conta a data de atualizacao) */
	static boolean sameState(Payee a, Payee b) {
		if (a == null || b == null) {
			return a == b;
		}
		return Objects.equals(a.nickname(), b.nickname()) && Objects.equals(a.defaultCategoryId(), b.defaultCategoryId())
				&& a.self() == b.self() && a.aliases().equals(b.aliases()) && a.rules().equals(b.rules());
	}

	/** O lote aberto nesta thread. */
	private static final class Open {

		private final ChangeCause cause;
		private String summary;
		private Long undoes;
		private final Map<Long, ChangeBatch.TransactionChange> transactions = new LinkedHashMap<>();
		private final Map<Long, ChangeBatch.PayeeChange> payees = new LinkedHashMap<>();

		Open(ChangeCause cause) {
			this.cause = cause;
		}

		boolean isEmpty() {
			return transactions.isEmpty() && payees.isEmpty();
		}

		ChangeBatch toBatch(Instant at) {
			return new ChangeBatch(at, cause, summary != null ? summary : defaultSummary(), undoes,
					List.copyOf(new ArrayList<>(transactions.values())), List.copyOf(new ArrayList<>(payees.values())));
		}

		private String defaultSummary() {
			int n = transactions.size();
			return switch (cause) {
				case IMPORT -> "Import de extrato";
				case STARTUP -> "Categorização automática na subida";
				case REVIEW -> "Revisão";
				case DRAWER -> "Correção";
				case NOTES -> "Anotações";
				case PAYEE -> "Favorecidos";
				case UNDO -> "Desfazer";
			} + (n == 0 ? "" : n == 1 ? " · 1 transação" : " · " + n + " transações");
		}
	}
}
