package com.jm.simpleorgchart.importworkflow;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.orgimport.OrganisationImportWorkflowController;
import com.jm.simpleorgchart.userimport.UserImportWorkflowController;

@RestControllerAdvice(basePackageClasses = {
		UserImportWorkflowController.class,
		OrganisationImportWorkflowController.class
})
public class ImportWorkflowApiExceptionHandler {

	@ExceptionHandler(ImportProtocolException.class)
	ResponseEntity<ImportApiError<Void, Void, Void>> handleImportProtocolFailure(
			ImportProtocolException exception,
			HttpServletRequest request) {
		return switch (exception.failure()) {
			case DRAFT_NOT_FOUND -> response(HttpStatus.NOT_FOUND, "IMPORT_DRAFT_NOT_FOUND", exception, request);
			case PREVIEW_NOT_FOUND -> response(HttpStatus.NOT_FOUND, "IMPORT_PREVIEW_NOT_FOUND", exception, request);
			case WORKFLOW_CHANGED -> response(HttpStatus.CONFLICT, "IMPORT_WORKFLOW_CHANGED", exception, request);
			case PREVIEW_NOT_CONFIRMABLE -> response(
					HttpStatus.CONFLICT, "IMPORT_PREVIEW_NOT_CONFIRMABLE", exception, request);
			case IDEMPOTENCY_KEY_REUSED -> response(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", exception, request);
			case PRECONDITION_FAILED -> response(
					HttpStatus.PRECONDITION_FAILED, "IMPORT_PRECONDITION_FAILED", exception, request);
			case DRAFT_INVALID -> response(
					HttpStatus.UNPROCESSABLE_CONTENT, "IMPORT_DRAFT_INVALID", exception, request);
			case IF_MATCH_REQUIRED -> response(
					HttpStatus.PRECONDITION_REQUIRED, "IF_MATCH_REQUIRED", exception, request);
			case CONFIRMATION_FAILED -> response(
					HttpStatus.INTERNAL_SERVER_ERROR, "IMPORT_CONFIRMATION_FAILED", exception, request);
		};
	}

	private static ResponseEntity<ImportApiError<Void, Void, Void>> response(
			HttpStatus status,
			String code,
			ImportProtocolException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(status)
				.contentType(MediaType.APPLICATION_JSON)
				.body(ImportApiError.basic(
						status.value(), code, exception.getMessage(), request.getRequestURI()));
	}
}
