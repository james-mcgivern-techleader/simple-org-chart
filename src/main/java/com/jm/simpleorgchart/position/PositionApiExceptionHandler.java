package com.jm.simpleorgchart.position;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;
import com.jm.simpleorgchart.api.DatabaseConstraint;
import com.jm.simpleorgchart.jobrole.JobRoleNotFoundException;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.user.UserNotFoundException;

@RestControllerAdvice(basePackageClasses = PositionController.class)
public class PositionApiExceptionHandler {

	@ExceptionHandler(PositionNotFoundException.class)
	ResponseEntity<ApiError> handlePositionNotFound(PositionNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "POSITION_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(TeamNotFoundException.class)
	ResponseEntity<ApiError> handleTeamNotFound(TeamNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(JobRoleNotFoundException.class)
	ResponseEntity<ApiError> handleJobRoleNotFound(JobRoleNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "JOB_ROLE_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(UserNotFoundException.class)
	ResponseEntity<ApiError> handleUserNotFound(UserNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionReportingCycleException.class)
	ResponseEntity<ApiError> handlePositionReportingCycle(
			PositionReportingCycleException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "POSITION_REPORTING_CYCLE", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionOccupiedException.class)
	ResponseEntity<ApiError> handlePositionOccupied(PositionOccupiedException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "POSITION_OCCUPIED", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionInUseException.class)
	ResponseEntity<ApiError> handlePositionInUse(PositionInUseException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "POSITION_IN_USE", exception.getMessage(), request);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiError> handleDataIntegrity(
			DataIntegrityViolationException exception,
			HttpServletRequest request) {
		return switch (DatabaseConstraint.name(exception).orElseThrow(() -> exception)) {
			case "ux_app_user_position_id" -> ApiErrors.response(
					HttpStatus.CONFLICT, "POSITION_OCCUPIED", "Position is already occupied", request);
			case "fk_org_position_manager" -> ApiErrors.response(
					HttpStatus.NOT_FOUND, "POSITION_NOT_FOUND", "Manager position does not exist", request);
			case "fk_org_position_team" -> ApiErrors.response(
					HttpStatus.CONFLICT, "TEAM_IN_USE", "Team is assigned to one or more positions", request);
			case "fk_org_position_job_role" -> ApiErrors.response(
					HttpStatus.CONFLICT, "JOB_ROLE_IN_USE", "Job role is assigned to one or more positions", request);
			default -> throw exception;
		};
	}
}
