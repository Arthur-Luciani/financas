package dev.financas.classification.application.order;

import java.util.List;

/**
 * O modelo local que lê o email (port, ADR-0044): diz se o texto é um pedido e o que foi comprado. A implementação
 * fala com o Ollama na própria máquina; sem ele, a busca fica esperando.
 */
public interface OrderModel {

	/** O nome do modelo, que fica no resultado guardado como o leitor. */
	String name();

	/** Lê o texto (o assunto na primeira linha, depois o corpo). */
	Result extract(String text);

	/** O Ollama responde no endereço configurado? (a tela de configuração) */
	SettingsCheck checkServer();

	/** O modelo configurado está baixado no Ollama? (a tela de configuração) */
	SettingsCheck checkModel();

	sealed interface Result {

		/** O modelo respondeu: {@code order} é o "é pedido" e {@code items} o que foi comprado. */
		record Extracted(boolean order, List<String> items) implements Result {
		}

		/** Não deu para saber agora (Ollama fora, modelo ausente, tempo esgotado). */
		record Failed(String reason) implements Result {
		}
	}
}
