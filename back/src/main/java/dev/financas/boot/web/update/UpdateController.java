package dev.financas.boot.web.update;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.boot.application.update.CheckForUpdateUseCase;
import dev.financas.boot.application.update.RequestUpdateUseCase;
import dev.financas.boot.application.update.UpdateStatus;
import dev.financas.boot.application.update.UpdateStatus.Check;
import dev.financas.boot.domain.update.AppVersion;
import dev.financas.boot.domain.update.ReleaseNotes;
import dev.financas.boot.domain.update.ReleaseSelection.Offer;
import dev.financas.boot.domain.update.ReleaseSelection.VersionNotes;
import dev.financas.boot.domain.update.UpdateProgress.State;
import dev.financas.boot.domain.update.UpdateResult;

/** Atualizar pelo app (ADR-0025, item 8): há versão nova, verificar agora e atualizar para ela. */
@RestController
@RequestMapping("/api/sistema/atualizacao")
class UpdateController {

	private final CheckForUpdateUseCase check;

	private final RequestUpdateUseCase request;

	UpdateController(CheckForUpdateUseCase check, RequestUpdateUseCase request) {
		this.check = check;
		this.request = request;
	}

	@GetMapping
	UpdateView status() {
		return UpdateView.of(check.status());
	}

	/** O botão Verificar atualizações: consulta sem esperar a resposta guardada (uma vez por minuto). */
	@PostMapping("/verificar")
	UpdateView verify() {
		return UpdateView.of(check.refresh());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	UpdateView update(@RequestBody UpdateInput input) {
		if (input.version() == null || input.version().isBlank()) {
			throw new IllegalArgumentException("Informe a versão");
		}
		return UpdateView.of(request.request(AppVersion.parse(input.version())));
	}

	record UpdateInput(@Nullable String version) {
	}

	/**
	 * @param current   a versão no ar
	 * @param available a versão nova, {@code null} se não há (ou se não deu para consultar)
	 * @param notes     as notas das versões acima da atual até a nova, da mais nova para a mais velha
	 * @param state     em que pé está uma atualização pedida
	 * @param reason    por que ela falhou ({@code FAILED})
	 * @param last      o último resultado gravado pela tarefa
	 * @param tokenFile onde fica o token do GitHub
	 * @param checkedAt quando as releases foram consultadas; {@code null} se nunca (ou desligado)
	 * @param dataDir   a pasta dos dados do Cofre que está rodando
	 */
	record UpdateView(String current, @Nullable String available, List<NotesView> notes, Check check, State state,
			@Nullable String reason, @Nullable ResultView last, String tokenFile, @Nullable Instant checkedAt, String dataDir) {

		static UpdateView of(UpdateStatus status) {
			return new UpdateView(status.current(), status.offer().map(offer -> offer.version().toString()).orElse(null),
					status.offer().map(Offer::notes).orElse(List.of()).stream().map(NotesView::of).toList(),
					status.check(), status.progress().state(), status.progress().reason().orElse(null),
					status.progress().last().map(ResultView::of).orElse(null), status.tokenLocation(),
					status.checkedAt().orElse(null), status.dataDir());
		}
	}

	record NotesView(String version, List<ReleaseNotes.Section> sections) {

		static NotesView of(VersionNotes notes) {
			return new NotesView(notes.version().toString(), notes.sections());
		}
	}

	record ResultView(boolean succeeded, String version, @Nullable String reason, Instant finishedAt) {

		static ResultView of(UpdateResult result) {
			return new ResultView(result.succeeded(), result.version().toString(), result.reason().orElse(null),
					result.finishedAt());
		}
	}
}
