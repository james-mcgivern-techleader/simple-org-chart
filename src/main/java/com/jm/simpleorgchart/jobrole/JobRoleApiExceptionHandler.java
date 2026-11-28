package com.jm.simpleorgchart.jobrole;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;
import com.jm.simpleorgchart.api.DatabaseConstraint;

@RestControllerAdvice(basePackageClasses = JobRoleController.class)
public class JobRoleApiExceptionHandler {

	@ExceptionHandler(JobRoleNotFoundException.class)
	ResponseEntity<ApiError> handleJobRoleNotFound(JobRoleNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "JOB_ROLE_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(DuplicateJobRoleNameException.class)
	ResponseEntity<ApiError> handleDuplicateJobRoleName(
			DuplicateJobRoleNameException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "DUPLICATE_JOB_ROLE_NAME", exception.getMessage(), request);
	}

	@ExceptionHandler(JobRoleInUseException.class)
	ResponseEntity<ApiError> handleJobRoleInUse(JobRoleInUseException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "JOB_ROLE_IN_USE", exception.getMessage(), request);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiError> handleDataIntegrity(
			DataIntegrityViolationException exception,
			HttpServletRequest request) {
		return switch (DatabaseConstraint.name(exception).orElseThrow(() -> exception)) {
			case "ux_job_role_name_lower" -> ApiErrors.response(
					HttpStatus.CONFLICT, "DUPLICATE_JOB_ROLE_NAME", "Job role name is already in use", request);
			case "fk_org_position_job_role" -> ApiErrors.response(
					HttpStatus.CONFLICT, "JOB_ROLE_IN_USE", "Job role is assigned to one or more positions", request);
			default -> throw exception;
		};
	}
}
