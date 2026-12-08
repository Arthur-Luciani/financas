package dev.financas.classification.application;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeSetClosing;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A classificação ao fim de cada alteração (ADR-0017), antes de ser gravada (o que ela grava entra no
 * mesma alteração):
 *
 * <ol>
 * <li>se a alteração mexeu no cadastro (favorecido, regra, conta arquivada, restaurada ou encerrada),
 * reaplica nas pendentes; as já classificadas ficam (ADR-0033, item 3);</li>
 * <li>classifica as pendentes com <b>lançamento de fato novo</b> (um id de fato que não estava em nenhum
 * "antes" da alteração): o lançar à mão e a sincronização. Separar não cria fatos, então não reclassifica o
 * que o usuário separou;</li>
 * <li>sempre, refaz a resolução gravada das transações tocadas (de todas, se o cadastro mudou).</li>
 * </ol>
 *
 * Cada coisa lida uma vez (#565, etapa 2): as tocadas saem do último depois de cada uma na alteração (o repositório
 * que anota já o releu do banco; toda gravação de transação numa alteração passa por ele), e o {@link Reclassifier#classifyOnClose} usa o mesmo classificador para classificar
 * e refazer a resolução.
 *
 * O desfazer só restaura a fotografia da alteração (ADR-0016): não reaplica nada, só refaz a resolução.
 *
 * Antes do saldo de abertura do Livro, que confere o que a classificação lançou nas contas suas.
 */
@Component
@Order(0)
public class ClassifyOnChangeSetClose implements ChangeSetClosing {

	private static final Set<String> CADASTRO = Set.of(ClassificationAggregates.PAYEE, ClassificationAggregates.RULE);

	private final Reclassifier reclassifier;

	public ClassifyOnChangeSetClose(Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
	}

	@Override
	public void closing(OpenChangeSet changeSet) {
		boolean cadastroChanged = changeSet.changes().stream().anyMatch(ClassifyOnChangeSetClose::changesTheCadastro);
		Set<Long> touched = new LinkedHashSet<>();
		Map<Long, Transaction> current = new LinkedHashMap<>();
		Set<Long> factsBefore = new HashSet<>();
		for (AggregateChange change : changeSet.changes()) {
			if (change.key().type().equals(LedgerAggregates.TRANSACTION)) {
				touched.add(change.key().id());
				if (change.before() instanceof Transaction before) {
					before.facts().stream().map(Entry::id).forEach(factsBefore::add);
				}
				if (change.after() instanceof Transaction after) {
					current.put(after.id(), after);
				}
			}
		}
		if (changeSet.cause() == ChangeCause.UNDO) {
			reclassifier.refreshResolutions(cadastroChanged ? null : touched);
			return;
		}
		Set<Long> arrived = new LinkedHashSet<>();
		for (AggregateChange change : changeSet.changes()) {
			if (change.after() instanceof Transaction after && after.isPending()
					&& after.facts().stream().anyMatch(fact -> !factsBefore.contains(fact.id()))) {
				arrived.add(after.id());
			}
		}
		reclassifier.classifyOnClose(current.values(), arrived, cadastroChanged);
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
