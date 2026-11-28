package com.jm.simpleorgchart.userimport;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.importworkflow.ImportApiError;
import com.jm.simpleorgchart.userimport.UserImportDraftService.InvalidDraftException;

@RestControllerAdvice(basePackageClasses = UserImportWorkflowController.class)
public class UserImportApiExceptionHandler {

	@ExceptionHandler(InvalidDraftException.class)
	ResponseEntity<ImportApiError<List<UserImportIssue>, Void, Void>> handleInvalidDraft(
			InvalidDraftException exception,
			HttpServletRequest request) {
		List<UserImportIssue> issues = exception.issues().stream()
				.map(issue -> new UserImportIssue(issue.code(), issue.phase(), issue.recordNumber(), issue.field(),
						null, issue.sourceColumn(), issue.code().message()))
				.toList();
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ImportApiError<>(
						422, "IMPORT_DRAFT_INVALID", "User import draft is invalid",
						request.getRequestURI(), issues, null));
	}
}
