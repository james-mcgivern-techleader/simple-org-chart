package com.jm.simpleorgchart.orgimport;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.importworkflow.ImportApiError;

@RestControllerAdvice(basePackageClasses = OrganisationImportWorkflowController.class)
public class OrganisationImportApiExceptionHandler {

	@ExceptionHandler(OrganisationImportDraftService.InvalidDraftException.class)
	ResponseEntity<ImportApiError<List<OrganisationImportIssue>, Void, Void>> handleInvalidDraft(
			OrganisationImportDraftService.InvalidDraftException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ImportApiError<>(
						422, "IMPORT_DRAFT_INVALID", "Organisation import draft is invalid",
						request.getRequestURI(), exception.issues(), null));
	}

	@ExceptionHandler(OrganisationExportLimitExceededException.class)
	ResponseEntity<OrganisationExportLimitError> handleExportLimitExceeded(
			OrganisationExportLimitExceededException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new OrganisationExportLimitError(
						409,
						"ORGANISATION_EXPORT_LIMIT_EXCEEDED",
						"Organisation export exceeds the portable JSON limits",
						"/api/organisation-export",
						exception.people(),
						exception.teams(),
						exception.jobRoles(),
						exception.positions()));
	}

	@ExceptionHandler(OrganisationExportIncompleteProfilesException.class)
	ResponseEntity<OrganisationExportError> handleExportIncompleteProfiles(
			OrganisationExportIncompleteProfilesException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new OrganisationExportError(
						409,
						"ORGANISATION_EXPORT_INCOMPLETE_PROFILES",
						"Organisation export requires complete profiles",
						request.getRequestURI(),
						exception.incompleteCount()));
	}
}
