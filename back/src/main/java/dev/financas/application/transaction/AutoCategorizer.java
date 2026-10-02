package dev.financas.application.transaction;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.payee.PayeeReclassifier;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Categoriza sozinho tudo o que da para categorizar sem perguntar ao usuario, na ordem:
 *
 * <ol>
 * <li><b>Entradas</b> (salario, Pix/TED recebido, rendimento) -> "Nao e gasto".</li>
 * <li><b>Estorno</b>: Pix devolvido + o Pix enviado de mesmo valor e favorecido que ele
 * anula -> os dois em "Nao e gasto" (um cancela o outro).</li>
 * <li><b>Cadastro do favorecido</b> (ADR-0008): saida para "sou eu" -> "Nao e gasto";
 * senao, a categoria padrao (se ela nao estiver arquivada).</li>
 * </ol>
 *
 * Atua so sobre transacoes pendentes e e idempotente: roda depois de cada import e na
 * subida do app (para aplicar a extratos importados antes desta versao).
 */
@Component
public class AutoCategorizer {

	private static final Set<TransactionKind> INCOME = EnumSet.of(TransactionKind.TRANSFER_RECEIVED,
			TransactionKind.PIX_RECEIVED, TransactionKind.INVESTMENT_YIELD);

	private final TransactionRepository transactionRepository;
	private final PayeeReclassifier payeeReclassifier;
	private final ChangeRecorder recorder;

	public AutoCategorizer(TransactionRepository transactionRepository, PayeeReclassifier payeeReclassifier,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.payeeReclassifier = payeeReclassifier;
		this.recorder = recorder;
	}

	/** @return quantas transacoes pendentes foram categorizadas */
	@Transactional
	public int categorizePending() {
		return recorder.within(ChangeCause.STARTUP, () -> categorizePendingRecorded());
	}

	private int categorizePendingRecorded() {
		PayeeReclassifier.Suggester suggester = payeeReclassifier.suggester();
		long notSpending = suggester.notSpendingId();

		Map<Long, Transaction> changed = new LinkedHashMap<>();
		List<Transaction> pending = new ArrayList<>(transactionRepository.findPending());

		for (Transaction t : pending) {
			if (INCOME.contains(t.kind()) && t.amount().signum() > 0) {
				changed.put(t.id(), t.categorize(notSpending, CategorySource.AUTO));
			}
		}
		pairRefunds(pending, changed, notSpending);
		for (Transaction t : pending) {
			if (!changed.containsKey(t.id())) {
				Long category = suggester.categoryFor(t);
				if (category != null) {
					changed.put(t.id(), t.categorize(category, CategorySource.RULE));
				}
			}
		}

		transactionRepository.saveAll(List.copyOf(changed.values()));
		recorder.describe("Categorização automática: " + changed.size()
				+ (changed.size() == 1 ? " transação" : " transações"));
		return changed.size();
	}

	/**
	 * Para cada Pix devolvido pendente, procura o Pix enviado pendente mais recente (ate a
	 * data da devolucao) com o mesmo favorecido e o mesmo valor, ainda nao pareado.
	 */
	private static void pairRefunds(List<Transaction> pending, Map<Long, Transaction> changed, long notSpending) {
		Set<Long> paired = new HashSet<>();
		for (Transaction refund : pending) {
			if (refund.kind() != TransactionKind.PIX_RETURNED || changed.containsKey(refund.id())
					|| refund.counterpartyKey() == null) {
				continue;
			}
			Transaction original = null;
			for (Transaction candidate : pending) {
				boolean matches = candidate.kind() == TransactionKind.PIX_SENT && !paired.contains(candidate.id())
						&& !changed.containsKey(candidate.id())
						&& refund.counterpartyKey().equals(candidate.counterpartyKey())
						&& candidate.amount().negate().compareTo(refund.amount()) == 0
						&& !candidate.date().isAfter(refund.date());
				if (matches && (original == null || !candidate.date().isBefore(original.date()))) {
					original = candidate;
				}
			}
			if (original != null) {
				paired.add(original.id());
				changed.put(refund.id(), refund.categorize(notSpending, CategorySource.AUTO));
				changed.put(original.id(), original.categorize(notSpending, CategorySource.AUTO));
			}
		}
	}
}
