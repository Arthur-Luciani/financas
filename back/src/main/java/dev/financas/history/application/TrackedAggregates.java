package dev.financas.history.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/** Os tipos de agregado que os contextos registraram no histórico, pelo nome. */
@Component
public class TrackedAggregates {

	private final Map<String, TrackedAggregate<?>> byType = new HashMap<>();

	public TrackedAggregates(List<TrackedAggregate<?>> tracked) {
		for (TrackedAggregate<?> aggregate : tracked) {
			if (byType.put(aggregate.type(), aggregate) != null) {
				throw new IllegalStateException("Tipo de agregado registrado duas vezes: " + aggregate.type());
			}
		}
	}

	/** O tipo registrado com esse nome. */
	@SuppressWarnings("unchecked")
	public <T> TrackedAggregate<T> get(String type) {
		TrackedAggregate<?> aggregate = byType.get(type);
		if (aggregate == null) {
			throw new IllegalStateException("Tipo de agregado sem registro no histórico: " + type);
		}
		return (TrackedAggregate<T>) aggregate;
	}
}
