package com.jm.simpleorgchart.api;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class ApiErrors {

	private ApiErrors() {
	}

	public static ResponseEntity<ApiError> response(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request) {
		return ResponseEntity.status(status)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ApiError(status.value(), code, message, request.getRequestURI()));
	}
}
