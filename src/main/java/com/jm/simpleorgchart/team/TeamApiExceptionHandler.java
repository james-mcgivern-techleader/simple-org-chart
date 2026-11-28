package com.jm.simpleorgchart.team;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;
import com.jm.simpleorgchart.api.DatabaseConstraint;

@RestControllerAdvice(basePackageClasses = TeamController.class)
public class TeamApiExceptionHandler {

	@ExceptionHandler(TeamNotFoundException.class)
	ResponseEntity<ApiError> handleTeamNotFound(TeamNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(DuplicateTeamNameException.class)
	ResponseEntity<ApiError> handleDuplicateTeamName(
			DuplicateTeamNameException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "DUPLICATE_TEAM_NAME", exception.getMessage(), request);
	}

	@ExceptionHandler(TeamInUseException.class)
	ResponseEntity<ApiError> handleTeamInUse(TeamInUseException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "TEAM_IN_USE", exception.getMessage(), request);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiError> handleDataIntegrity(
			DataIntegrityViolationException exception,
			HttpServletRequest request) {
		return switch (DatabaseConstraint.name(exception).orElseThrow(() -> exception)) {
			case "ux_team_name_lower" -> ApiErrors.response(
					HttpStatus.CONFLICT, "DUPLICATE_TEAM_NAME", "Team name is already in use", request);
			case "fk_org_position_team" -> ApiErrors.response(
					HttpStatus.CONFLICT, "TEAM_IN_USE", "Team is assigned to one or more positions", request);
			default -> throw exception;
		};
	}
}
