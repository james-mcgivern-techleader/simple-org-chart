package com.jm.simpleorgchart.api;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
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

import com.jm.simpleorgchart.user.DuplicateEmailException;
import com.jm.simpleorgchart.user.ReportingCycleException;
import com.jm.simpleorgchart.user.AdministratorRequiredException;
import com.jm.simpleorgchart.user.SelfAdminChangeNotAllowedException;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserInUseException;
import com.jm.simpleorgchart.jobrole.DuplicateJobRoleNameException;
import com.jm.simpleorgchart.jobrole.JobRoleNotFoundException;
import com.jm.simpleorgchart.jobrole.JobRoleInUseException;
import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.orgchart.image.OrgChartRenderException;
import com.jm.simpleorgchart.orgimport.OrganisationExportError;
import com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationPreconditionException;
import com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationFailedException;
import com.jm.simpleorgchart.orgimport.OrganisationImportIdempotencyKeyReusedException;
import com.jm.simpleorgchart.orgimport.OrganisationImportAlreadyConfirmedException;
import com.jm.simpleorgchart.orgimport.OrganisationImportDraftChangedException;
import com.jm.simpleorgchart.orgimport.OrganisationImportPreviewNotFoundException;
import com.jm.simpleorgchart.orgimport.OrganisationImportPreviewChangedException;
import com.jm.simpleorgchart.orgimport.OrganisationImportPreviewNotConfirmableException;
import com.jm.simpleorgchart.orgimport.OrganisationImportDraftNotFoundException;
import com.jm.simpleorgchart.orgimport.OrganisationImportIfMatchRequiredException;
import com.jm.simpleorgchart.orgimport.OrganisationImportDraftService;
import com.jm.simpleorgchart.orgimport.OrganisationImportIssue;
import com.jm.simpleorgchart.orgimport.OrganisationExportIncompleteProfilesException;
import com.jm.simpleorgchart.orgimport.OrganisationExportLimitError;
import com.jm.simpleorgchart.orgimport.OrganisationExportLimitExceededException;
import com.jm.simpleorgchart.position.PositionNotFoundException;
import com.jm.simpleorgchart.position.PositionReportingCycleException;
import com.jm.simpleorgchart.team.DuplicateTeamNameException;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.team.TeamInUseException;
import com.jm.simpleorgchart.setup.SetupOwnerRequiredException;
import com.jm.simpleorgchart.setup.SetupStepConflictException;
import com.jm.simpleorgchart.userimport.UserImportAlreadyConfirmedException;
import com.jm.simpleorgchart.userimport.UserImportConfirmationPreconditionException;
import com.jm.simpleorgchart.userimport.UserImportConfirmationFailedException;
import com.jm.simpleorgchart.userimport.UserImportDraftChangedException;
import com.jm.simpleorgchart.userimport.UserImportDraftNotFoundException;
import com.jm.simpleorgchart.userimport.UserImportDraftService.InvalidDraftException;
import com.jm.simpleorgchart.userimport.UserImportIdempotencyKeyReusedException;
import com.jm.simpleorgchart.userimport.UserImportIfMatchRequiredException;
import com.jm.simpleorgchart.userimport.UserImportIssue;
import com.jm.simpleorgchart.userimport.UserImportPreviewChangedException;
import com.jm.simpleorgchart.userimport.UserImportPreviewNotConfirmableException;
import com.jm.simpleorgchart.userimport.UserImportPreviewNotFoundException;
import com.jm.simpleorgchart.userimport.UserImportPreviewNotRevalidatableException;

@RestControllerAdvice
public class ApiExceptionHandler {

	private static final String EMAIL_CONSTRAINT = "ux_app_user_email_lower";
	private static final String JOB_ROLE_NAME_CONSTRAINT = "ux_job_role_name_lower";
	private static final String JOB_ROLE_USER_CONSTRAINT = "fk_app_user_job_role";
	private static final String JOB_ROLE_POSITION_CONSTRAINT = "fk_org_position_job_role";
	private static final String POSITION_MANAGER_CONSTRAINT = "fk_org_position_manager";
	private static final String POSITION_TEAM_CONSTRAINT = "fk_org_position_team";
	private static final String TEAM_NAME_CONSTRAINT = "ux_team_name_lower";
	private static final String USER_MANAGER_CONSTRAINT = "fk_app_user_manager";
	private static final String USER_TEAM_CONSTRAINT = "fk_app_user_team";

	@ExceptionHandler(OrganisationExportLimitExceededException.class)
	ResponseEntity<OrganisationExportLimitError> handleOrganisationExportLimitExceeded(
			OrganisationExportLimitExceededException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new OrganisationExportLimitError(409, "ORGANISATION_EXPORT_LIMIT_EXCEEDED",
						"Organisation export exceeds the portable JSON limits", "/api/organisation-export",
						exception.people(), exception.teams(), exception.jobRoles()));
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

	@ExceptionHandler(UserNotFoundException.class)
	ResponseEntity<ApiError> handleNotFound(UserNotFoundException exception, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(TeamNotFoundException.class)
	ResponseEntity<ApiError> handleTeamNotFound(TeamNotFoundException exception, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(JobRoleNotFoundException.class)
	ResponseEntity<ApiError> handleJobRoleNotFound(JobRoleNotFoundException exception, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "JOB_ROLE_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionNotFoundException.class)
	ResponseEntity<ApiError> handlePositionNotFound(PositionNotFoundException exception, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "POSITION_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(DuplicateEmailException.class)
	ResponseEntity<ApiError> handleDuplicateEmail(DuplicateEmailException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "DUPLICATE_EMAIL", exception.getMessage(), request);
	}

	@ExceptionHandler(ReportingCycleException.class)
	ResponseEntity<ApiError> handleReportingCycle(
			ReportingCycleException exception,
			HttpServletRequest request) {
		return error(
				HttpStatus.CONFLICT,
				"REPORTING_CYCLE",
				"Reporting line would create a cycle",
				request);
	}

	@ExceptionHandler(PositionReportingCycleException.class)
	ResponseEntity<ApiError> handlePositionReportingCycle(
			PositionReportingCycleException exception,
			HttpServletRequest request) {
		return error(
				HttpStatus.CONFLICT,
				"POSITION_REPORTING_CYCLE",
				exception.getMessage(),
				request);
	}

	@ExceptionHandler(SelfAdminChangeNotAllowedException.class)
	ResponseEntity<ApiError> handleSelfAdminChangeNotAllowed(
			SelfAdminChangeNotAllowedException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "SELF_ADMIN_CHANGE_NOT_ALLOWED", exception.getMessage(), request);
	}

	@ExceptionHandler(AdministratorRequiredException.class)
	ResponseEntity<ApiError> handleAdministratorRequired(
			AdministratorRequiredException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "ADMINISTRATOR_REQUIRED", exception.getMessage(), request);
	}

	@ExceptionHandler(DuplicateTeamNameException.class)
	ResponseEntity<ApiError> handleDuplicateTeamName(
			DuplicateTeamNameException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "DUPLICATE_TEAM_NAME", exception.getMessage(), request);
	}

	@ExceptionHandler(DuplicateJobRoleNameException.class)
	ResponseEntity<ApiError> handleDuplicateJobRoleName(
			DuplicateJobRoleNameException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "DUPLICATE_JOB_ROLE_NAME", exception.getMessage(), request);
	}

	@ExceptionHandler(JobRoleInUseException.class)
	ResponseEntity<ApiError> handleJobRoleInUse(JobRoleInUseException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "JOB_ROLE_IN_USE", exception.getMessage(), request);
	}

	@ExceptionHandler(UserInUseException.class)
	ResponseEntity<ApiError> handleUserInUse(UserInUseException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "USER_IN_USE", exception.getMessage(), request);
	}

	@ExceptionHandler(TeamInUseException.class)
	ResponseEntity<ApiError> handleTeamInUse(TeamInUseException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "TEAM_IN_USE", exception.getMessage(), request);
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

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiError> handleDataIntegrity(
			DataIntegrityViolationException exception,
			HttpServletRequest request) {
		if (causeContains(exception, EMAIL_CONSTRAINT)) {
			return error(
					HttpStatus.CONFLICT,
					"DUPLICATE_EMAIL",
					"Email address is already in use",
					request);
		}
		if (causeContains(exception, TEAM_NAME_CONSTRAINT)) {
			return error(
					HttpStatus.CONFLICT,
					"DUPLICATE_TEAM_NAME",
					"Team name is already in use",
					request);
		}
		if (causeContains(exception, JOB_ROLE_NAME_CONSTRAINT)) {
			return error(
					HttpStatus.CONFLICT,
					"DUPLICATE_JOB_ROLE_NAME",
					"Job role name is already in use",
					request);
		}
		if (causeContains(exception, JOB_ROLE_USER_CONSTRAINT)) {
			return error(
					HttpStatus.CONFLICT,
					"JOB_ROLE_IN_USE",
					"Job role is assigned to one or more users",
					request);
		}
		if (causeContains(exception, JOB_ROLE_POSITION_CONSTRAINT)) {
			return error(
					HttpStatus.CONFLICT,
					"JOB_ROLE_IN_USE",
					"Job role is assigned to one or more positions",
					request);
		}
		if (causeContains(exception, POSITION_MANAGER_CONSTRAINT)) {
			return error(HttpStatus.NOT_FOUND, "POSITION_NOT_FOUND", "Manager position does not exist", request);
		}
		if (causeContains(exception, POSITION_TEAM_CONSTRAINT)) {
			return error(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team does not exist", request);
		}
		if (causeContains(exception, USER_MANAGER_CONSTRAINT)) {
			return error(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Manager does not exist", request);
		}
		if (causeContains(exception, USER_TEAM_CONSTRAINT)) {
			return error(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team does not exist", request);
		}
		throw exception;
	}

	@ExceptionHandler(UserImportPreviewNotFoundException.class)
	ResponseEntity<ApiError> handleUserImportPreviewNotFound(
			UserImportPreviewNotFoundException exception,
			HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "USER_IMPORT_PREVIEW_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(OrganisationImportPreviewNotFoundException.class)
	ResponseEntity<ApiError> handleOrganisationPreviewNotFound(OrganisationImportPreviewNotFoundException exception, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "ORGANISATION_IMPORT_PREVIEW_NOT_FOUND", exception.getMessage(), request);
	}
	@ExceptionHandler(OrganisationImportPreviewChangedException.class)
	ResponseEntity<ApiError> handleOrganisationPreviewChanged(OrganisationImportPreviewChangedException exception, HttpServletRequest request) {
		return error(HttpStatus.PRECONDITION_FAILED, "ORGANISATION_IMPORT_PREVIEW_CHANGED", exception.getMessage(), request);
	}
	@ExceptionHandler({OrganisationImportPreviewNotConfirmableException.class, OrganisationImportAlreadyConfirmedException.class})
	ResponseEntity<ApiError> handleOrganisationPreviewNotConfirmable(RuntimeException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "ORGANISATION_IMPORT_PREVIEW_NOT_CONFIRMABLE", exception.getMessage(), request);
	}

	@ExceptionHandler(OrganisationImportConfirmationPreconditionException.class)
	ResponseEntity<ApiError> handleOrganisationConfirmationPrecondition(OrganisationImportConfirmationPreconditionException exception, HttpServletRequest request) {
		return error(HttpStatus.PRECONDITION_FAILED, "ORGANISATION_IMPORT_PREVIEW_PRECONDITION_FAILED", "Organisation import confirmation precondition failed", request);
	}
	@ExceptionHandler(OrganisationImportIdempotencyKeyReusedException.class)
	ResponseEntity<ApiError> handleOrganisationIdempotencyConflict(OrganisationImportIdempotencyKeyReusedException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "Idempotency key was already used for a different request", request);
	}
	@ExceptionHandler(OrganisationImportConfirmationFailedException.class)
	ResponseEntity<ApiError> handleOrganisationConfirmationFailure(OrganisationImportConfirmationFailedException exception, HttpServletRequest request) {
		return error(HttpStatus.INTERNAL_SERVER_ERROR, "ORGANISATION_IMPORT_CONFIRMATION_FAILED", "Organisation import confirmation failed", request);
	}

	@ExceptionHandler(OrganisationImportDraftNotFoundException.class)
	ResponseEntity<ApiError> handleOrganisationImportDraftNotFound(OrganisationImportDraftNotFoundException exception, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "ORGANISATION_IMPORT_DRAFT_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(OrganisationImportDraftChangedException.class)
	ResponseEntity<ApiError> handleOrganisationImportDraftChanged(OrganisationImportDraftChangedException exception, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "ORGANISATION_IMPORT_DRAFT_CHANGED", exception.getMessage(), request);
	}

	@ExceptionHandler(OrganisationImportIfMatchRequiredException.class)
	ResponseEntity<ApiError> handleOrganisationImportIfMatchRequired(OrganisationImportIfMatchRequiredException exception, HttpServletRequest request) {
		return error(HttpStatus.PRECONDITION_REQUIRED, "IF_MATCH_REQUIRED", exception.getMessage(), request);
	}

	@ExceptionHandler(OrganisationImportDraftService.InvalidDraftException.class)
	ResponseEntity<OrganisationImportDraftError> handleInvalidOrganisationImportDraft(
			OrganisationImportDraftService.InvalidDraftException exception, HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new OrganisationImportDraftError(
				422, "ORGANISATION_IMPORT_DRAFT_INVALID", "Organisation import draft is invalid", request.getRequestURI(), exception.issues()));
	}

	private record OrganisationImportDraftError(int status, String code, String message, String path, List<OrganisationImportIssue> issues) {
		private OrganisationImportDraftError {
			path = ApiErrorPath.sanitize(path);
		}
	}

	@ExceptionHandler(UserImportDraftNotFoundException.class)
	ResponseEntity<ApiError> handleUserImportDraftNotFound(
			UserImportDraftNotFoundException exception,
			HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, "USER_IMPORT_DRAFT_NOT_FOUND", "User import draft was not found", request);
	}

	@ExceptionHandler(UserImportDraftChangedException.class)
	ResponseEntity<ApiError> handleUserImportDraftChanged(
			UserImportDraftChangedException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "USER_IMPORT_DRAFT_CHANGED", "User import draft changed", request);
	}

	@ExceptionHandler(InvalidDraftException.class)
	ResponseEntity<UserImportDraftError> handleInvalidUserImportDraft(
			InvalidDraftException exception,
			HttpServletRequest request) {
		List<UserImportIssue> issues = exception.issues().stream()
				.map(issue -> new UserImportIssue(issue.code(), issue.phase(), issue.recordNumber(), issue.field(),
						null, issue.sourceColumn(), issue.code().message()))
				.toList();
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new UserImportDraftError(
				422, "USER_IMPORT_DRAFT_INVALID", "User import draft is invalid", request.getRequestURI(), issues));
	}

	private record UserImportDraftError(int status, String code, String message, String path, List<UserImportIssue> issues) {
	}

	@ExceptionHandler(UserImportPreviewNotRevalidatableException.class)
	ResponseEntity<ApiError> handleUserImportPreviewNotRevalidatable(
			UserImportPreviewNotRevalidatableException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "USER_IMPORT_PREVIEW_NOT_REVALIDATABLE", exception.getMessage(), request);
	}

	@ExceptionHandler(UserImportPreviewChangedException.class)
	ResponseEntity<ApiError> handleUserImportPreviewChanged(
			UserImportPreviewChangedException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "USER_IMPORT_PREVIEW_CHANGED", exception.getMessage(), request);
	}

	@ExceptionHandler({UserImportPreviewNotConfirmableException.class, UserImportAlreadyConfirmedException.class})
	ResponseEntity<ApiError> handleUserImportPreviewNotConfirmable(
			RuntimeException exception,
			HttpServletRequest request) {
		return error(
				HttpStatus.CONFLICT,
				"USER_IMPORT_PREVIEW_NOT_CONFIRMABLE",
				"User import preview is not confirmable",
				request);
	}

	@ExceptionHandler(UserImportIdempotencyKeyReusedException.class)
	ResponseEntity<ApiError> handleUserImportIdempotencyKeyReused(
			UserImportIdempotencyKeyReusedException exception,
			HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", exception.getMessage(), request);
	}

	@ExceptionHandler(UserImportConfirmationPreconditionException.class)
	ResponseEntity<ApiError> handleUserImportConfirmationPrecondition(
			UserImportConfirmationPreconditionException exception,
			HttpServletRequest request) {
		return error(
				HttpStatus.PRECONDITION_FAILED,
				"USER_IMPORT_PREVIEW_PRECONDITION_FAILED",
				exception.getMessage(),
				request);
	}

	@ExceptionHandler(UserImportIfMatchRequiredException.class)
	ResponseEntity<ApiError> handleUserImportIfMatchRequired(
			UserImportIfMatchRequiredException exception,
			HttpServletRequest request) {
		return error(HttpStatus.PRECONDITION_REQUIRED, "IF_MATCH_REQUIRED", exception.getMessage(), request);
	}

	@ExceptionHandler(UserImportConfirmationFailedException.class)
	ResponseEntity<ApiError> handleUserImportConfirmationFailed(
			UserImportConfirmationFailedException exception,
			HttpServletRequest request) {
		return error(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"USER_IMPORT_CONFIRMATION_FAILED",
				"User import confirmation failed",
				request);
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

	private static boolean causeContains(Throwable throwable, String value) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getMessage() != null && current.getMessage().contains(value)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}
}
