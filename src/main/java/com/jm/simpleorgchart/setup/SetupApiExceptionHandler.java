package com.jm.simpleorgchart.setup;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;

@RestControllerAdvice(basePackageClasses = SetupController.class)
public class SetupApiExceptionHandler {

	@ExceptionHandler(SetupOwnerRequiredException.class)
	ResponseEntity<ApiError> handleSetupOwnerRequired(
			SetupOwnerRequiredException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.FORBIDDEN, "SETUP_OWNER_REQUIRED", exception.getMessage(), request);
	}

	@ExceptionHandler(SetupStepConflictException.class)
	ResponseEntity<ApiError> handleSetupStepConflict(
			SetupStepConflictException exception,
			HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "SETUP_STEP_CONFLICT", exception.getMessage(), request);
	}
}
