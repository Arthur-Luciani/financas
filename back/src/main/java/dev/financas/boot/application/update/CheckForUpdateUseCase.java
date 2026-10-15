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
 * todos). Nunca lança: o que deu errado vira o {@link Check}.
 */
@Component
public class CheckForUpdateUseCase {

	private static final Logger log = LoggerFactory.getLogger(CheckForUpdateUseCase.class);

	static final Duration KEEP_ANSWER = Duration.ofHours(6);

	static final Duration KEEP_FAILURE = Duration.ofMinutes(5);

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
		Instant now = clock.instant();
		UpdateProgress progress = UpdateProgress.of(store.request(), store.result(), now);
		String current = system.version();
		if (!settings.enabled()) {
			return new UpdateStatus(current, Optional.empty(), Check.DISABLED, progress, catalog.tokenLocation());
		}
		Lookup lookup = lookup(now);
		Optional<Offer> offer = lookup.check() == Check.OK ? AppVersion.tryParse(current)
			.flatMap(version -> new ReleaseSelection(settings.installerPrefix()).choose(version, lookup.releases()))
				: Optional.empty();
		return new UpdateStatus(current, offer, lookup.check(), progress, catalog.tokenLocation());
	}

	private synchronized Lookup lookup(Instant now) {
		if (last != null && now.isBefore(last.until())) {
			return last;
		}
		try {
			last = new Lookup(Check.OK, catalog.releases(), now.plus(KEEP_ANSWER));
		}
		catch (CatalogException e) {
			log.warn("Não deu para consultar as versões: {}", e.getMessage());
			last = new Lookup(check(e.kind()), List.of(), now.plus(KEEP_FAILURE));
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

	/** Uma consulta guardada até {@code until}. */
	private record Lookup(Check check, List<Release> releases, Instant until) {
	}
}
