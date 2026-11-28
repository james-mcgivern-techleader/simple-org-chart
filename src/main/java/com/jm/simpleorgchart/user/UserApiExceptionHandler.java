package com.jm.simpleorgchart.user;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;
import com.jm.simpleorgchart.api.DatabaseConstraint;
import com.jm.simpleorgchart.position.PositionNotFoundException;
import com.jm.simpleorgchart.position.PositionOccupiedException;

@RestControllerAdvice(basePackageClasses = UserController.class)
public class UserApiExceptionHandler {

	@ExceptionHandler(UserNotFoundException.class)
	ResponseEntity<ApiError> handleUserNotFound(UserNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionNotFoundException.class)
	ResponseEntity<ApiError> handlePositionNotFound(PositionNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "POSITION_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(DuplicateEmailException.class)
	ResponseEntity<ApiError> handleDuplicateEmail(DuplicateEmailException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "DUPLICATE_EMAIL", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionOccupiedException.class)
	ResponseEntity<ApiError> handlePositionOccupied(PositionOccupiedException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "POSITION_OCCUPIED", exception.getMessage(), request);
	}

	@ExceptionHandler(SelfAdminChangeNotAllowedException.class)
	ResponseEntity<ApiError> handleSelfAdminChangeNotAllowed(
			SelfAdminChangeNotAllowedException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "SELF_ADMIN_CHANGE_NOT_ALLOWED", exception.getMessage(), request);
	}

	@ExceptionHandler(AdministratorRequiredException.class)
	ResponseEntity<ApiError> handleAdministratorRequired(
			AdministratorRequiredException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "ADMINISTRATOR_REQUIRED", exception.getMessage(), request);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiError> handleDataIntegrity(
			DataIntegrityViolationException exception,
			HttpServletRequest request) {
		return switch (DatabaseConstraint.name(exception).orElseThrow(() -> exception)) {
			case "ux_app_user_email_lower" -> ApiErrors.response(
					HttpStatus.CONFLICT, "DUPLICATE_EMAIL", "Email address is already in use", request);
			case "ux_app_user_position_id" -> ApiErrors.response(
					HttpStatus.CONFLICT, "POSITION_OCCUPIED", "Position is already occupied", request);
			default -> throw exception;
		};
	}
}
