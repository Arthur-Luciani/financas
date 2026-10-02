package dev.financas.presentation.web.statement;

import java.io.IOException;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.statement.ImportStatementUseCase;
import dev.financas.application.statement.ListStatementsUseCase;
import dev.financas.application.statement.ReprocessStatementUseCase;
import dev.financas.presentation.web.ChangeResponse;

/**
 * Adapter HTTP dos extratos: importar, listar e reler (ADR-0010). No import, responde 200 mesmo quando nao grava
 * nada ({@code ALREADY_IMPORTED}, {@code BALANCE_MISMATCH}): o arquivo foi lido e o
 * {@code status} do corpo diz o que aconteceu. Arquivo ilegivel vira 422 (ver
 * {@code GlobalExceptionHandler}).
 */
@RestController
@RequestMapping("/api/statements")
public class StatementController {

	private final ImportStatementUseCase importStatementUseCase;
	private final ListStatementsUseCase listStatementsUseCase;
	private final ReprocessStatementUseCase reprocessStatementUseCase;
	private final ChangeRecorder recorder;

	public StatementController(ImportStatementUseCase importStatementUseCase,
			ListStatementsUseCase listStatementsUseCase, ReprocessStatementUseCase reprocessStatementUseCase,
			ChangeRecorder recorder) {
		this.importStatementUseCase = importStatementUseCase;
		this.listStatementsUseCase = listStatementsUseCase;
		this.reprocessStatementUseCase = reprocessStatementUseCase;
		this.recorder = recorder;
	}

	/** Os meses importados, do mais recente para o mais antigo, e se o PDF esta guardado. */
	@GetMapping
	public List<ListStatementsUseCase.Entry> list() {
		return listStatementsUseCase.execute();
	}

	/** O que reler o mes com o leitor atual mudaria (nada e gravado). */
	@GetMapping("/{id}/reprocess")
	public ReprocessStatementUseCase.Preview previewReprocess(@PathVariable long id) {
		return reprocessStatementUseCase.preview(id);
	}

	/** Rele o mes: fatos novos, decisoes de antes; um lote so no historico (desfazivel). */
	@PostMapping("/{id}/reprocess")
	public ChangeResponse reprocess(@PathVariable long id) {
		int changed = reprocessStatementUseCase.apply(id);
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ImportResultResponse importStatement(@RequestParam("file") MultipartFile file) throws IOException {
		return ImportResultResponse.from(importStatementUseCase.execute(file.getBytes()));
	}
}
