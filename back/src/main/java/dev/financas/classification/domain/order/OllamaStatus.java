package dev.financas.classification.domain.order;

/** Em que pé está o servidor do Ollama, para a pessoa (a tela Sistema) e para a bandeja (ADR-0054). */
public enum OllamaStatus {

	/** Responde no endereço configurado. */
	RUNNING,

	/** Fora do ar, mas a bandeja já recebeu o pedido de ligar ou está subindo o servidor. */
	STARTING,

	/** Fora do ar, instalado, e a bandeja está no ar para ligar. */
	STOPPED,

	/** Fora do ar, e a bandeja não achou o programa: o Ollama não está instalado. */
	NOT_INSTALLED,

	/** Fora do ar, e a bandeja não falou há pouco (ninguém entrou no Windows, ou ela foi fechada): não dá para ligar agora. */
	NO_TRAY
}
