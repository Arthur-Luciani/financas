package dev.financas.boot.application.update;

/**
 * Port: dispara a tarefa agendada que atualiza o app (SYSTEM, sob demanda). O serviço não se
 * atualiza de dentro: parar o serviço mata os filhos dele (ADR-0025, item 8).
 */
public interface UpdateLauncher {

	/** Se esta instalação tem a tarefa (o desenvolvimento e o CI não têm). */
	boolean available();

	/**
	 * Inicia a tarefa de atualização.
	 *
	 * @throws IllegalStateException se a tarefa não pôde ser iniciada
	 */
	void launch();
}
