package dev.financas.sources.application.sync;

import java.util.List;

import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.sources.domain.connection.Connection;

/**
 * O que uma sincronização fez.
 *
 * @param read              leu as transações da fonte (falso quando a fonte não tinha nada novo)
 * @param anchors           a âncora gravada em cada conta, conferida com o saldo calculado
 * @param removedFromJoined lançamentos que a fonte removeu de transações juntadas: o dinheiro
 *                          "some" entre as contas, e o usuário precisa olhar
 * @param changeSetId           a alteração do histórico; nulo se nada mudou no Livro
 */
public record SyncResult(Connection connection, boolean read, int created, int revised, int removed,
		List<AccountAnchor> anchors, List<Long> removedFromJoined, Long changeSetId) {

	public SyncResult {
		anchors = List.copyOf(anchors);
		removedFromJoined = List.copyOf(removedFromJoined);
	}

	/** A fonte não tinha nada novo: só o estado da conexão foi lido. */
	static SyncResult unread(Connection connection) {
		return new SyncResult(connection, false, 0, 0, 0, List.of(), List.of(), null);
	}

	SyncResult withChangeSetId(Long newChangeSetId) {
		return new SyncResult(connection, read, created, revised, removed, anchors, removedFromJoined, newChangeSetId);
	}

	/** A âncora gravada numa conta do Livro. */
	public record AccountAnchor(long accountId, BalanceCheck check) {
	}
}
