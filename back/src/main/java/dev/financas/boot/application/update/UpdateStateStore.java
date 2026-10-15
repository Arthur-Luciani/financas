package dev.financas.boot.application.update;

import java.util.Optional;

import dev.financas.boot.domain.update.UpdateRequest;
import dev.financas.boot.domain.update.UpdateResult;

/**
 * Port: o estado da atualização, fora do banco do livro (é estado da máquina): o pedido que o app
 * grava para a tarefa e o resultado que a tarefa grava no fim.
 */
public interface UpdateStateStore {

	/** O último pedido, se houver e for legível. */
	Optional<UpdateRequest> request();

	/** O último resultado, se houver e for legível. */
	Optional<UpdateResult> result();

	void save(UpdateRequest request);

	/** Apaga o pedido, se ainda for este (a tarefa não chegou a começar). */
	void discard(UpdateRequest request);
}
