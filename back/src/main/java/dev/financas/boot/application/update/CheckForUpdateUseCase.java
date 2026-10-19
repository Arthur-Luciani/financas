package dev.financas.boot.application.update;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.health.SystemStatus;
import dev.financas.boot.application.update.ReleaseCatalog.CatalogException;
import dev.financas.boot.application.update.UpdateStatus.Check;
import dev.financas.boot.domain.update.AppVersion;
import dev.financas.boot.domain.update.Release;
import dev.financas.boot.domain.update.ReleaseSelection;
import dev.financas.boot.domain.update.ReleaseSelection.Offer;
import dev.financas.boot.domain.update.UpdateProgress;

/**
 * Caso de uso: há versão nova? (ADR-0025, item 8). A lista de releases fica guardada em memória por
 * 6 h, e uma falha por 5 min (a bandeja e o app perguntam a cada 30 min; o GitHub não precisa ouvir
 * todos). Uma release nova ainda sem o instalador também segura a lista só 5 min: o job do instalador
 * termina minutos depois dela. Verificar ({@link #refresh}) pergunta de novo sem esperar, mas no
 * máximo uma vez por minuto. Nunca lança: o que deu errado vira o {@link Check}.
 */
@Component
public class CheckForUpdateUseCase {

	private static final Logger log = LoggerFactory.getLogger(CheckForUpdateUseCase.class);

	static final Duration KEEP_ANSWER = Duration.ofHours(6);

	static final Duration KEEP_FAILURE = Duration.ofMinutes(5);

	/** O intervalo mínimo entre duas consultas pedidas pelo botão Verificar. */
	static final Duration MIN_REFRESH = Duration.ofSeconds(60);

	private final ReleaseCatalog catalog;

	private final UpdateStateStore store;

	private final UpdateSettings settings;

	private final SystemStatus system;

	private final Clock clock;

	private Lookup last;

	public CheckForUpdateUseCase(ReleaseCatalog catalog, UpdateStateStore store, UpdateSettings settings,
			SystemStatus system, Clock clock) {
		this.catalog = catalog;
		this.store = store;
		this.settings = settings;
		this.system = system;
		this.clock = clock;
	}

	public UpdateStatus status() {
		return status(false);
	}

	/**
	 * Verificar agora: consulta as releases mesmo com uma resposta guardada, e guarda a nova. Dentro
	 * de {@link #MIN_REFRESH} desde a última consulta (com sucesso ou não), fica a guardada.
	 */
	public UpdateStatus refresh() {
		return status(true);
	}

	private UpdateStatus status(boolean refresh) {
		Instant now = clock.instant();
		String current = system.version();
		Optional<AppVersion> running = AppVersion.tryParse(current);
		UpdateProgress progress = UpdateProgress.of(store.request(), store.result(), running.orElse(null), now);
		if (!settings.enabled()) {
			return new UpdateStatus(current, Optional.empty(), Check.DISABLED, Optional.empty(), progress,
					catalog.tokenLocation(), system.dataDir());
		}
		ReleaseSelection selection = new ReleaseSelection(settings.installerPrefix());
		Lookup lookup = lookup(now, selection, running, refresh);
		Optional<Offer> offer = lookup.check() == Check.OK
				? running.flatMap(version -> selection.choose(version, lookup.releases())) : Optional.empty();
		return new UpdateStatus(current, offer, lookup.check(), Optional.of(lookup.at()), progress,
				catalog.tokenLocation(), system.dataDir());
	}

	private synchronized Lookup lookup(Instant now, ReleaseSelection selection, Optional<AppVersion> running,
			boolean refresh) {
		if (last != null && now.isBefore(refresh ? last.at().plus(MIN_REFRESH) : last.until())) {
			return last;
		}
		try {
			List<Release> releases = catalog.releases();
			boolean pending = running.map(version -> selection.pending(version, releases)).orElse(false);
			last = new Lookup(Check.OK, releases, now, now.plus(pending ? KEEP_FAILURE : KEEP_ANSWER));
		}
		catch (CatalogException e) {
			log.warn("Não deu para consultar as versões: {}", e.getMessage());
			last = new Lookup(check(e.kind()), List.of(), now, now.plus(KEEP_FAILURE));
		}
		return last;
	}

	private static Check check(CatalogException.Kind kind) {
		return switch (kind) {
			case NO_TOKEN -> Check.NO_TOKEN;
			case TOKEN_REJECTED -> Check.TOKEN_REJECTED;
			case UNAVAILABLE -> Check.UNAVAILABLE;
		};
	}

	/** Uma consulta feita em {@code at}, guardada até {@code until}. */
	private record Lookup(Check check, List<Release> releases, Instant at, Instant until) {
	}
}
