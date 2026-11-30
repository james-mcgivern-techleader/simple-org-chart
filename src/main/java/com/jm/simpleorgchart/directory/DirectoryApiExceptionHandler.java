package com.jm.simpleorgchart.directory;

import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import com.jm.simpleorgchart.api.ApiError;

@RestControllerAdvice(assignableTypes = DirectoryController.class)
@Order(-1)
public class DirectoryApiExceptionHandler {
	@ExceptionHandler(DirectoryPersonUnavailableException.class)
	ResponseEntity<ApiError> unavailable() {
		return ResponseEntity.status(404).body(new ApiError(404, "DIRECTORY_PERSON_UNAVAILABLE",
				"Directory person is unavailable", "/api/directory/people"));
	}
	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiError> failed(Exception exception) {
		if (exception instanceof org.springframework.security.access.AccessDeniedException denied) throw denied;
		return ResponseEntity.status(503).body(new ApiError(503, "DIRECTORY_UNAVAILABLE",
				"Directory is temporarily unavailable", "/api/directory/people"));
	}
	@ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class})
	ResponseEntity<ApiError> invalid() {
		return ResponseEntity.badRequest().body(new ApiError(400, "INVALID_REQUEST",
				"Directory request is invalid", "/api/directory/people"));
	}
}
