package dev.financas.history.application;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;

/**
 * O registrador de mudanças (ADR-0010, ADR-0016). Os casos de uso que mudam decisões abrem uma alteração
 * com {@link #within}; os repositórios que eles recebem anotam aqui o antes e o depois de cada
 * agregado ({@link #changed}); ao fim, a alteração é gravada no {@link ChangeHistory}, na mesma
 * transação de banco do caso de uso.
 *
 * <ul>
 * <li>Uma alteração dentro de outro entra no de fora.</li>
 * <li>As regras de acúmulo são do {@link OpenChangeSet}; alteração sem mudança não é gravada.</li>
 * <li>Mudar algo fora de uma alteração é erro: nenhum caminho escapa do histórico.</li>
 * <li>Antes de gravar a alteração de fora, os {@link ChangeSetClosing} agem sobre ela, e o que eles gravam
 * entra na alteração.</li>
 * </ul>
 */
@Component
public class ChangeRecorder {

	private final ChangeHistory history;

	private final Clock clock;

	/** Pelo provedor: quem fecha a alteração usa repositórios que dependem deste registrador. */
	private final ObjectProvider<ChangeSetClosing> closings;

	// Por instância, não static: cada contexto do Spring (os testes sobem vários na mesma JVM) tem o seu.
	@SuppressWarnings("ThreadLocalUsage")
	private final ThreadLocal<OpenChangeSet> current = new ThreadLocal<>();

	/** A alteração gravada pela última ação desta thread (para a resposta oferecer "Desfazer"). */
	@SuppressWarnings("ThreadLocalUsage")
	private final ThreadLocal<Long> lastChangeSetId = new ThreadLocal<>();

	public ChangeRecorder(ChangeHistory history, Clock clock, ObjectProvider<ChangeSetClosing> closings) {
		this.history = history;
		this.clock = clock;
		this.closings = closings;
	}

	/** Roda {@code work} dentro de uma alteração (ou da alteração já aberta) e grava a alteração ao fim. */
	public <T> T within(ChangeCause cause, Supplier<T> work) {
		boolean outermost = current.get() == null;
		if (outermost) {
			current.set(OpenChangeSet.of(cause));
			lastChangeSetId.remove();
		}
		try {
			T result = work.get();
			if (outermost) {
				if (!current.get().isEmpty()) {
					closings.orderedStream().forEach(closing -> closing.closing(current.get()));
				}
				OpenChangeSet changeSet = current.get();
				if (!changeSet.isEmpty()) {
					lastChangeSetId.set(history.save(clock.instant(), changeSet));
				}
			}
			return result;
		}
		finally {
			if (outermost) {
				current.remove();
			}
		}
	}

	/** Como {@link #within}, devolvendo também a alteração gravada (para a resposta oferecer "Desfazer"). */
	public <T> Recorded<T> recorded(ChangeCause cause, Supplier<T> work) {
		T value = within(cause, work);
		return new Recorded<>(value, lastChangeSetId());
	}

	public void within(ChangeCause cause, Runnable work) {
		within(cause, () -> {
			work.run();
			return null;
		});
	}

	/** O id da alteração gravada pela última ação desta thread; nulo se ela não mudou nada. */
	public Long lastChangeSetId() {
		return lastChangeSetId.get();
	}

	/**
	 * As mudanças anotadas até agora na alteração aberta desta thread (o primeiro antes e o último depois de cada
	 * agregado); nenhuma fora de uma alteração.
	 */
	public List<AggregateChange> openChanges() {
		OpenChangeSet open = current.get();
		return open == null ? List.of() : open.changes();
	}

	/**
	 * A mudança já anotada do agregado na alteração aberta desta thread (o primeiro antes e o último depois); vazia
	 * fora de uma alteração ou se ele ainda não mudou nela. Os repositórios que anotam a usam para não reler do banco o
	 * antes que a alteração já tem (#565): o primeiro antes de cada agregado continua vindo do banco (ADR-0016). O
	 * depois anotado é o último estado que passou por um repositório que anota; uma escrita no banco que não passa por
	 * um deles (a cascata de uma chave estrangeira, o {@code releaseIdentifiersFor} do desfazer) não o atualiza. Para o
	 * registro isso não muda nada (o lote guarda o primeiro antes); só o carimbo de favorecido e regra usa esse estado.
	 */
	public Optional<AggregateChange> openChange(AggregateKey key) {
		OpenChangeSet open = current.get();
		return open == null ? Optional.empty() : open.changeOf(key);
	}

	/** O texto da alteração aberta para a tela; a última descrição vale. */
	public void describe(String summary) {
		OpenChangeSet open = current.get();
		if (open != null) {
			current.set(open.describe(summary));
		}
	}

	/**
	 * Anota que o agregado passou de {@code before} a {@code after} (nulo antes = criado; nulo
	 * depois = apagado).
	 *
	 * @throws IllegalStateException se algo mudou fora de uma alteração
	 */
	public void changed(AggregateKey key, Object before, Object after) {
		OpenChangeSet open = current.get();
		if (open == null) {
			if (Objects.equals(before, after)) {
				return;
			}
			throw new IllegalStateException("Mudança fora de uma alteração do histórico (" + key.type() + " " + key.id()
					+ "): abra com ChangeRecorder.within");
		}
		current.set(open.record(key, before, after));
	}

	/** Marca a alteração aberta como o desfazer de {@code changeSetId}. */
	void undoing(long changeSetId) {
		OpenChangeSet open = current.get();
		if (open == null) {
			throw new IllegalStateException("Desfazer fora de uma alteração do histórico");
		}
		current.set(open.undoing(changeSetId));
	}
}
