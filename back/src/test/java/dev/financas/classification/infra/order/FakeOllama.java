package dev.financas.classification.infra.order;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import dev.financas.classification.application.order.OrderModel;

/**
 * O Ollama falso dos testes (ADR-0044): responde por trecho do texto ({@link #when}) e conta as chamadas; {@link #down}
 * faz o modelo "não responder". Teste nenhum chama o Ollama.
 */
public class FakeOllama implements OrderModel {

	private record Rule(String fragment, boolean order, List<String> items) {
	}

	public final AtomicInteger calls = new AtomicInteger();

	/** Quando verdadeiro, o Ollama "está fora do ar". */
	public volatile boolean down;

	private final List<Rule> rules = new ArrayList<>();

	/** O texto que contém {@code fragment} é (ou não) pedido, com esses itens. */
	public FakeOllama when(String fragment, boolean order, String... items) {
		rules.add(new Rule(fragment, order, List.of(items)));
		return this;
	}

	@Override
	public String name() {
		return "fake-ollama";
	}

	@Override
	public Result extract(String text) {
		calls.incrementAndGet();
		if (down) {
			return new Result.Failed("o Ollama não está no ar");
		}
		return rules.stream()
			.filter(rule -> text.contains(rule.fragment()))
			.findFirst()
			.<Result>map(rule -> new Result.Extracted(rule.order(), rule.items()))
			.orElseGet(() -> new Result.Extracted(false, List.of()));
	}
}
