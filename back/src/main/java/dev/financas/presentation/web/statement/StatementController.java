package dev.financas.presentation.web.statement;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import dev.financas.application.statement.ImportStatementUseCase;

/**
 * Adapter HTTP de importacao de extrato. Responde 200 mesmo quando o import nao grava
 * nada ({@code ALREADY_IMPORTED}, {@code BALANCE_MISMATCH}): o arquivo foi lido e o
 * {@code status} do corpo diz o que aconteceu. Arquivo ilegivel vira 422 (ver
 * {@code GlobalExceptionHandler}).
 */
@RestController
@RequestMapping("/api/statements")
public class StatementController {

	private final ImportStatementUseCase importStatementUseCase;

	public StatementController(ImportStatementUseCase importStatementUseCase) {
		this.importStatementUseCase = importStatementUseCase;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ImportResultResponse importStatement(@RequestParam("file") MultipartFile file) throws IOException {
		return ImportResultResponse.from(importStatementUseCase.execute(file.getBytes()));
	}
}
