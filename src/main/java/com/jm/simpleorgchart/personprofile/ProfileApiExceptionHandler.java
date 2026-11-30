package com.jm.simpleorgchart.personprofile;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;

@RestControllerAdvice
@org.springframework.core.annotation.Order(-2)
public class ProfileApiExceptionHandler {
    @ExceptionHandler(ProfilePhotoProcessor.PhotoTooLarge.class)
    ResponseEntity<ApiError> largePhoto(HttpServletRequest request) {
        return ApiErrors.response(HttpStatus.CONTENT_TOO_LARGE,"PHOTO_TOO_LARGE","Photo upload must not exceed 5 MiB including multipart framing",request);
    }
    @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
    ResponseEntity<ApiError> invalidMultipart(org.springframework.web.multipart.MultipartException exception,HttpServletRequest request) {
        if(request.getRequestURI().substring(request.getContextPath().length()).matches("/api/(?:profile/photo|users/[^/]+/profile/photo)")) {
            return exception instanceof org.springframework.web.multipart.MaxUploadSizeExceededException ? largePhoto(request) : invalidPhoto(request);
        }
        // Preserve the existing shared multipart error contract for import endpoints.
        return ApiErrors.response(HttpStatus.BAD_REQUEST,"INVALID_REQUEST","Request is invalid",request);
    }
    @ExceptionHandler(ProfilePhotoProcessor.InvalidPhoto.class)
    ResponseEntity<ApiError> invalidPhoto(HttpServletRequest request) {
        return ApiErrors.response(HttpStatus.BAD_REQUEST,"INVALID_PHOTO","Photo must be a valid JPEG or PNG within the supported limits",request);
    }
    @ExceptionHandler(ProfilePhotoService.PhotoUnavailable.class)
    ResponseEntity<ApiError> unavailablePhoto() {
        return ResponseEntity.status(404).body(new ApiError(404,"PHOTO_UNAVAILABLE","Photo is unavailable","/api/profile/photo"));
    }
	@ExceptionHandler(ProfileEtag.MissingPrecondition.class)
	ResponseEntity<ApiError> missing(HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.PRECONDITION_REQUIRED,"PROFILE_PRECONDITION_REQUIRED","Read the profile and send its ETag in If-Match",request);
	}
	@ExceptionHandler(ProfileEtag.StaleProfile.class)
	ResponseEntity<ApiError> stale(HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.PRECONDITION_FAILED,"PROFILE_STALE","The profile changed. Keep your draft and reload the current profile before retrying.",request);
	}
}
