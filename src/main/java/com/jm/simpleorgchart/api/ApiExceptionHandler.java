package com.jm.simpleorgchart.api;

import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportApiError;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.orgchart.image.OrgChartRenderException;
import com.jm.simpleorgchart.orgimport.OrganisationExportError;
import com.jm.simpleorgchart.orgimport.OrganisationImportDraftService;
import com.jm.simpleorgchart.orgimport.OrganisationImportIssue;
import com.jm.simpleorgchart.orgimport.OrganisationExportIncompleteProfilesException;
import com.jm.simpleorgchart.orgimport.OrganisationExportLimitError;
import com.jm.simpleorgchart.orgimport.OrganisationExportLimitExceededException;
import com.jm.simpleorgchart.setup.SetupOwnerRequiredException;
import com.jm.simpleorgchart.setup.SetupStepConflictException;
import com.jm.simpleorgchart.userimport.UserImportDraftService.InvalidDraftException;
import com.jm.simpleorgchart.userimport.UserImportIssue;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(ImportProtocolException.class)
	ResponseEntity<ImportApiError<Void, Void, Void>> handleImportProtocolFailure(
			ImportProtocolException exception,
			HttpServletRequest request) {
		return switch (exception.failure()) {
			case DRAFT_NOT_FOUND -> importError(HttpStatus.NOT_FOUND, "IMPORT_DRAFT_NOT_FOUND", exception, request);
			case PREVIEW_NOT_FOUND -> importError(HttpStatus.NOT_FOUND, "IMPORT_PREVIEW_NOT_FOUND", exception, request);
			case WORKFLOW_CHANGED -> importError(HttpStatus.CONFLICT, "IMPORT_WORKFLOW_CHANGED", exception, request);
			case PREVIEW_NOT_CONFIRMABLE -> importError(HttpStatus.CONFLICT, "IMPORT_PREVIEW_NOT_CONFIRMABLE", exception, request);
			case IDEMPOTENCY_KEY_REUSED -> importError(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", exception, request);
			case PRECONDITION_FAILED -> importError(HttpStatus.PRECONDITION_FAILED, "IMPORT_PRECONDITION_FAILED", exception, request);
			case DRAFT_INVALID -> importError(HttpStatus.UNPROCESSABLE_CONTENT, "IMPORT_DRAFT_INVALID", exception, request);
			case IF_MATCH_REQUIRED -> importError(HttpStatus.PRECONDITION_REQUIRED, "IF_MATCH_REQUIRED", exception, request);
			case CONFIRMATION_FAILED -> importError(HttpStatus.INTERNAL_SERVER_ERROR, "IMPORT_CONFIRMATION_FAILED", exception, request);
		};
	}

	private static ResponseEntity<ImportApiError<Void, Void, Void>> importError(
			HttpStatus status,
			String code,
			ImportProtocolException exception,
			HttpServletRequest request) {
		return ResponseEntity.status(status).body(ImportApiError.basic(
				status.value(), code, exception.getMessage(), request.getRequestURI()));
	}

	@ExceptionHandler(OrganisationExportLimitExceededException.class)
	ResponseEntity<OrganisationExportLimitError> handleOrganisationExportLimitExceeded(
			OrganisationExportLimitExceededException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new OrganisationExportLimitError(409, "ORGANISATION_EXPORT_LIMIT_EXCEEDED",
						"Organisation export exceeds the portable JSON limits", "/api/organisation-export",
						exception.people(), exception.teams(), exception.jobRoles(), exception.positions()));
	}

	@ExceptionHandler(OrganisationExportIncompleteProfilesException.class)
	ResponseEntity<OrganisationExportError> handleOrganisationExportIncompleteProfiles(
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

	@ExceptionHandler(SetupOwnerRequiredException.class)
	ResponseEntity<ApiError> handleSetupOwnerRequired(
			SetupOwnerRequiredException exception,
			HttpServletRequest request) {
		return error(HttpStatus.FORBIDDEN, "SETUP_OWNER_REQUIRED", exception.getMessage(), request);
	}

	@ExceptionHandler(SetupStepConflictException.class)
	ResponseEntity<ApiError> handleSetupStepConflict(
			SetupStepConflictException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "SETUP_STEP_CONFLICT", exception.getMessage(), request);
	}

	@ExceptionHandler(InvalidOrgChartException.class)
	ResponseEntity<ApiError> handleInvalidOrgChart(
			InvalidOrgChartException exception,
			HttpServletRequest request) {
		return jsonError(HttpStatus.CONFLICT, "ORG_CHART_INVALID", "Organisation chart is invalid", request);
	}

	@ExceptionHandler(OrgChartRenderException.class)
	ResponseEntity<ApiError> handleOrgChartRender(
			OrgChartRenderException exception,
			HttpServletRequest request) {
		return switch (exception.reason()) {
			case UNAVAILABLE -> jsonError(
					HttpStatus.SERVICE_UNAVAILABLE,
					"ORG_CHART_RENDER_UNAVAILABLE",
					"Organisation chart rendering is unavailable",
					request);
			case TIMEOUT -> jsonError(
					HttpStatus.GATEWAY_TIMEOUT,
					"ORG_CHART_RENDER_TIMEOUT",
					"Organisation chart rendering timed out",
					request);
		};
	}

	private static ResponseEntity<ApiError> jsonError(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request) {
		return ResponseEntity.status(status)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ApiError(status.value(), code, message, request.getRequestURI()));
	}

	@ExceptionHandler(OrganisationImportDraftService.InvalidDraftException.class)
	ResponseEntity<ImportApiError<List<OrganisationImportIssue>, Void, Void>> handleInvalidOrganisationImportDraft(
			OrganisationImportDraftService.InvalidDraftException exception, HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new ImportApiError<>(
				422, "IMPORT_DRAFT_INVALID", "Organisation import draft is invalid",
				request.getRequestURI(), exception.issues(), null));
	}

	@ExceptionHandler(InvalidDraftException.class)
	ResponseEntity<ImportApiError<List<UserImportIssue>, Void, Void>> handleInvalidUserImportDraft(
			InvalidDraftException exception,
			HttpServletRequest request) {
		List<UserImportIssue> issues = exception.issues().stream()
				.map(issue -> new UserImportIssue(issue.code(), issue.phase(), issue.recordNumber(), issue.field(),
						null, issue.sourceColumn(), issue.code().message()))
				.toList();
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new ImportApiError<>(
				422, "IMPORT_DRAFT_INVALID", "User import draft is invalid",
				request.getRequestURI(), issues, null));
	}

	@ExceptionHandler({
			IllegalArgumentException.class,
			MethodArgumentNotValidException.class,
			MissingServletRequestParameterException.class,
			MissingServletRequestPartException.class,
			MultipartException.class,
			HttpMediaTypeNotSupportedException.class,
			HttpMessageNotReadableException.class,
			MethodArgumentTypeMismatchException.class
	})
	ResponseEntity<ApiError> handleInvalidRequest(Exception exception, HttpServletRequest request) {
		return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", invalidMessage(exception), request);
	}

	private static ResponseEntity<ApiError> error(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request) {
		return ResponseEntity.status(status).body(new ApiError(status.value(), code, message, request.getRequestURI()));
	}

	private static String invalidMessage(Exception exception) {
		if (exception instanceof IllegalArgumentException && exception.getMessage() != null) {
			return exception.getMessage();
		}
		return "Request is invalid";
	}

}
