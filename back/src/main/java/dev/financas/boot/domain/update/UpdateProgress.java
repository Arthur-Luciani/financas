package dev.financas.boot.domain.update;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Em que pé está a atualização, pelo pedido (do app), pelo resultado (da tarefa) e pela versão no ar.
 * Um pedido de versão que já está no ar está resolvido. Um pedido sem o
 * seu resultado está em andamento até o limite da tarefa (30 min); depois, falhou (o PC pode ter
 * desligado no meio). O resultado do pedido o encerra: certo, nada em andamento; errado, falhou com
 * o motivo, até o próximo pedido.
 *
 * @param last o último resultado gravado, do pedido de agora ou de um anterior
 */
public record UpdateProgress(State state, Optional<String> reason, Optional<UpdateResult> last) {

	/** O limite da tarefa agendada: passado ele, um pedido sem resultado não termina mais. */
	public static final Duration LIMIT = Duration.ofMinutes(30);

	public enum State {
		IDLE, RUNNING, FAILED
	}

	/**
	 * Combina o pedido, o resultado e a versão no ar no andamento da atualização.
	 *
	 * @param current a versão no ar ({@code null} se não se sabe, como no desenvolvimento): um pedido
	 *                de versão igual ou abaixo dela está resolvido (a nova já subiu e a tarefa ainda vai
	 *                gravar o resultado, ou ela foi instalada à mão depois de uma falha)
	 */
	public static UpdateProgress of(Optional<UpdateRequest> request, Optional<UpdateResult> result, AppVersion current,
			Instant now) {
		if (request.isEmpty() || (current != null && request.get().version().compareTo(current) <= 0)) {
			return new UpdateProgress(State.IDLE, Optional.empty(), result);
		}
		UpdateRequest asked = request.get();
		Optional<UpdateResult> answer = result.filter(it -> it.answers(asked));
		if (answer.isPresent()) {
			UpdateResult done = answer.get();
			return done.succeeded() ? new UpdateProgress(State.IDLE, Optional.empty(), result)
					: new UpdateProgress(State.FAILED, done.reason(), result);
		}
		if (Duration.between(asked.requestedAt(), now).compareTo(LIMIT) >= 0) {
			return new UpdateProgress(State.FAILED, Optional.of("A atualização para a " + asked.version()
					+ " não terminou em " + LIMIT.toMinutes() + " minutos."), result);
		}
		return new UpdateProgress(State.RUNNING, Optional.empty(), result);
	}
}
