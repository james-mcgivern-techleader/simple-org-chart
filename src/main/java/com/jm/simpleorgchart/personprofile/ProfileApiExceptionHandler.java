package com.jm.simpleorgchart.personprofile;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;

@RestControllerAdvice
public class ProfileApiExceptionHandler {
	@ExceptionHandler(ProfileEtag.MissingPrecondition.class)
	ResponseEntity<ApiError> missing(HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.PRECONDITION_REQUIRED,"PROFILE_PRECONDITION_REQUIRED","Read the profile and send its ETag in If-Match",request);
	}
	@ExceptionHandler(ProfileEtag.StaleProfile.class)
	ResponseEntity<ApiError> stale(HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.PRECONDITION_FAILED,"PROFILE_STALE","The profile changed. Keep your draft and reload the current profile before retrying.",request);
	}
}
