package dev.financas.classification.application;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.history.application.BatchClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenBatch;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A classificação ao fim de cada lote (ADR-0017), antes de ele ser gravado (o que ela grava entra no
 * mesmo lote):
 *
 * <ol>
 * <li>o favorecido que mudou de identidade (virou ou deixou de ser "sou eu", perdeu um nome ao separar ou
 * ao juntar) leva o cadastro a todas as transações daqueles nomes, inclusive as já classificadas;</li>
 * <li>se o lote mexeu no cadastro (favorecido, regra, conta arquivada, restaurada ou encerrada),
 * reaplica nas pendentes; as já classificadas ficam (ADR-0033, item 3);</li>
 * <li>classifica as pendentes com <b>lançamento de fato novo</b> (um id de fato que não estava em nenhum
 * "antes" do lote): o lançar à mão e a sincronização. Separar não cria fatos, então não reclassifica o
 * que o usuário separou;</li>
 * <li>sempre, refaz a resolução gravada das transações tocadas (de todas, se o cadastro mudou).</li>
 * </ol>
 *
 * O desfazer só restaura a fotografia do lote (ADR-0016): não reaplica nada, só refaz a resolução.
 *
 * Antes do saldo de abertura do Livro, que confere o que a classificação lançou nas contas suas.
 */
@Component
@Order(0)
public class ClassifyOnBatchClose implements BatchClosing {

	private static final Set<String> CADASTRO = Set.of(ClassificationAggregates.PAYEE, ClassificationAggregates.RULE);

	private final Reclassifier reclassifier;

	public ClassifyOnBatchClose(Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
	}

	@Override
	public void closing(OpenBatch batch) {
		boolean cadastroChanged = batch.changes().stream().anyMatch(ClassifyOnBatchClose::changesTheCadastro);
		Set<Long> touched = new LinkedHashSet<>();
		Set<Long> factsBefore = new HashSet<>();
		for (AggregateChange change : batch.changes()) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION)) {
				touched.add(change.key().id());
				if (change.before() instanceof Transaction before) {
					before.facts().stream().map(Entry::id).forEach(factsBefore::add);
				}
			}
		}
		if (batch.cause() == ChangeCause.UNDO) {
			reclassifier.refreshResolutions(cadastroChanged ? null : touched);
			return;
		}
		payeesBeforeAnIdentityChange(batch).ifPresent(before -> touched.addAll(reclassifier.reapplyTo(before)));
		if (cadastroChanged) {
			touched.addAll(reclassifier.reapply());
		}
		Set<Long> arrived = new LinkedHashSet<>();
		for (AggregateChange change : batch.changes()) {
			if (change.after() instanceof Transaction after && after.isPending()
					&& after.facts().stream().anyMatch(fact -> !factsBefore.contains(fact.id()))) {
				arrived.add(after.id());
			}
		}
		touched.addAll(reclassifier.classifyArrived(arrived));
		reclassifier.refreshResolutions(cadastroChanged ? null : touched);
	}

	/**
	 * Os favorecidos de antes do lote, se ele mudou a identidade de algum ({@link Payee#identityChange});
	 * vazio se não.
	 */
	private Optional<Payees> payeesBeforeAnIdentityChange(OpenBatch batch) {
		Map<Long, Payee> before = new LinkedHashMap<>();
		boolean identityChanged = false;
		for (AggregateChange change : batch.changes()) {
			if (change.key().type().equals(ClassificationAggregates.PAYEE)) {
				Payee was = change.before() instanceof Payee payee ? payee : null;
				Payee is = change.after() instanceof Payee payee ? payee : null;
				identityChanged |= !Payee.identityChange(was, is).isEmpty();
				before.put(change.key().id(), was);
			}
		}
		if (!identityChanged) {
			return Optional.empty();
		}
		Map<Long, Payee> all = new LinkedHashMap<>();
		reclassifier.payees().all().forEach(payee -> all.put(payee.id(), payee));
		before.forEach((id, was) -> {
			if (was == null) {
				all.remove(id);
			}
			else {
				all.put(id, was);
			}
		});
		return Optional.of(new Payees(all.values()));
	}

	/**
	 * O que muda o que o cadastro decide: favorecido e regra; de uma conta, só arquivar, restaurar e
	 * encerrar (renomear ou mudar de lugar não muda nada).
	 */
	private static boolean changesTheCadastro(AggregateChange change) {
		if (CADASTRO.contains(change.key().type())) {
			return true;
		}
		if (!change.key().type().equals(LedgerAggregates.ACCOUNT)) {
			return false;
		}
		if (!(change.before() instanceof Account before) || !(change.after() instanceof Account after)) {
			return false;
		}
		return before.archived() != after.archived() || !Objects.equals(before.closedOn(), after.closedOn());
	}
}
