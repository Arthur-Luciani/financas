package dev.financas.boot.web;

import java.util.List;
import java.util.NoSuchElementException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import dev.financas.classification.application.order.NotAnExpenseException;
import dev.financas.history.application.SourceUnavailableException;
import dev.financas.history.application.UndoConflictException;
import dev.financas.sources.application.sync.SourceException;
import dev.financas.history.web.ChangeSetView;

/**
 * As respostas de erro da API do Cofre, num formato só: {@code {"code": "...", "message": "..."}},
 * com a mensagem em português. O domínio lança {@link IllegalArgumentException} para entrada
 * inválida (400) e {@link IllegalStateException} para estado que não permite (409), já com a
 * mensagem para o usuário. O resto é erro do servidor: 500 com uma mensagem genérica, e o detalhe
 * no log.
 */
@RestControllerAdvice
public class ApiErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

	@ExceptionHandler(IllegalArgumentException.class)
	ResponseEntity<ApiError> invalid(IllegalArgumentException e) {
		return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID, e.getMessage());
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
			MissingServletRequestParameterException.class })
	ResponseEntity<ApiError> unreadable(Exception e) {
		log.debug("Requisição ilegível", e);
		return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID, "Requisição com campo ausente ou em formato inválido");
	}

	@ExceptionHandler(NoSuchElementException.class)
	ResponseEntity<ApiError> notFound(NoSuchElementException e) {
		return error(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, e.getMessage());
	}

	/** Desfazer com conflito: a mensagem e as alterações posteriores a desfazer antes. */
	@ExceptionHandler(UndoConflictException.class)
	ResponseEntity<UndoConflict> undoConflict(UndoConflictException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
			.body(new UndoConflict(ErrorCode.UNDO_CONFLICT, e.getMessage(),
					e.later().stream().map(ChangeSetView::of).toList()));
	}

	/** A caixa do Gmail ou o modelo local está fora no "buscar de novo": 503, com o motivo. */
	@ExceptionHandler(SourceUnavailableException.class)
	ResponseEntity<ApiError> sourceUnavailable(SourceUnavailableException e) {
		log.warn("Fonte fora: {}", e.getMessage());
		return error(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.SOURCE, e.getMessage());
	}

	/** O pedido não cabe nesta transação (não é gasto): 422. */
	@ExceptionHandler(NotAnExpenseException.class)
	ResponseEntity<ApiError> notAnExpense(NotAnExpenseException e) {
		return error(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCode.INVALID, e.getMessage());
	}

	@ExceptionHandler(IllegalStateException.class)
	ResponseEntity<ApiError> conflict(IllegalStateException e) {
		return error(HttpStatus.CONFLICT, ErrorCode.CONFLICT, e.getMessage());
	}

	/** A fonte (o Pluggy) falhou: 502, com a mensagem para o usuário (sem credencial). */
	@ExceptionHandler(SourceException.class)
	ResponseEntity<ApiError> source(SourceException e) {
		log.warn("Fonte falhou: {}", e.getMessage());
		return error(HttpStatus.BAD_GATEWAY, ErrorCode.SOURCE, e.getMessage());
	}

	/**
	 * Restrição do banco (a rede de segurança, como o nome único sem caixa): 409. Outro erro de
	 * banco continua sendo 500.
	 */
	@ExceptionHandler(DataAccessException.class)
	ResponseEntity<ApiError> database(DataAccessException e) {
		if (String.valueOf(e.getMessage()).contains("SQLITE_CONSTRAINT")) {
			log.warn("Restrição do banco", e);
			return error(HttpStatus.CONFLICT, ErrorCode.CONFLICT, "A gravação conflita com dados já gravados");
		}
		return unexpected(e);
	}

	/**
	 * O resto: as respostas de erro do próprio Spring (405, rota inexistente…) mantêm o status; o
	 * que sobra é erro do servidor.
	 */
	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiError> unexpected(Exception e) {
		if (e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
			HttpStatusCode status = response.getStatusCode();
			return status.value() == HttpStatus.NOT_FOUND.value()
					? error(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "Recurso não encontrado")
					: ResponseEntity.status(status).body(new ApiError(ErrorCode.INVALID, "Requisição inválida"));
		}
		log.error("Erro inesperado na API", e);
		return error(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL, "Erro inesperado no servidor");
	}

	private static ResponseEntity<ApiError> error(HttpStatus status, ErrorCode code, String message) {
		return ResponseEntity.status(status).body(new ApiError(code, message));
	}

	/** Os códigos de erro da API. */
	public enum ErrorCode {
		/** Entrada inválida (400). */
		INVALID,
		/** O recurso não existe (404). */
		NOT_FOUND,
		/** O estado não permite (409). */
		CONFLICT,
		/** A alteração não pode ser desfeita: algo dela mudou depois (409, com as alterações). */
		UNDO_CONFLICT,
		/** A fonte (o Pluggy) não respondeu ou recusou (502), ou o Gmail/modelo estão fora (503). */
		SOURCE,
		/** Erro do servidor (500): o detalhe está no log. */
		INTERNAL,
		/** O nome no {@code Host} não é o do Cofre (403; contra DNS rebinding). */
		HOST_NOT_ALLOWED
	}

	public record ApiError(ErrorCode code, String message) {
	}

	public record UndoConflict(ErrorCode code, String message, List<ChangeSetView> conflicts) {
	}
}
