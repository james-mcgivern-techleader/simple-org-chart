package com.jm.simpleorgchart.profilefield;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import com.jm.simpleorgchart.api.*;

@RestControllerAdvice(assignableTypes=ProfileFieldDefinitionController.class)
@org.springframework.core.annotation.Order(-3)
public class ProfileFieldApiExceptionHandler {
    @ExceptionHandler(ProfileFieldDefinitionApiService.MissingPrecondition.class)
    ResponseEntity<ApiError> missing(HttpServletRequest r) {return error(HttpStatus.PRECONDITION_REQUIRED,"PROFILE_FIELD_PRECONDITION_REQUIRED","Read the definition and send its ETag in If-Match",r);}
    @ExceptionHandler(ProfileFieldDefinitionApiService.Stale.class)
    ResponseEntity<ApiError> stale(HttpServletRequest r) {return error(HttpStatus.PRECONDITION_FAILED,"PROFILE_FIELD_STALE","The definition changed. Reload before retrying.",r);}
    @ExceptionHandler(ProfileFieldDefinitionApiService.ConfirmationRequired.class)
    ResponseEntity<ApiError> confirmation(HttpServletRequest r) {return error(HttpStatus.CONFLICT,"VISIBILITY_CONFIRMATION_REQUIRED","Confirm that existing hidden values will become visible in the directory",r);}
    @ExceptionHandler(ProfileFieldDefinitionApiService.Unavailable.class)
    ResponseEntity<ApiError> unavailable(HttpServletRequest r) {return error(HttpStatus.NOT_FOUND,"PROFILE_FIELD_UNAVAILABLE","Profile field is unavailable",r);}
    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<ApiError> conflict(HttpServletRequest r) {return error(HttpStatus.CONFLICT,"PROFILE_FIELD_CONFLICT","Field is in use or the active field limit has been reached",r);}
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    ResponseEntity<ApiError> duplicate(org.springframework.dao.DataIntegrityViolationException e,HttpServletRequest r) {
        String constraint=DatabaseConstraint.name(e).orElse("");
        if(!constraint.startsWith("ux_profile_field_"))throw e;
        return error(HttpStatus.CONFLICT,"PROFILE_FIELD_CONFLICT","A field or option with that key or label already exists",r);
    }
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> invalid(HttpServletRequest r) {return error(HttpStatus.BAD_REQUEST,"INVALID_REQUEST","Profile field request is invalid",r);}
    private static ResponseEntity<ApiError> error(HttpStatus status,String code,String message,HttpServletRequest r) {return ApiErrors.response(status,code,message,r);}
}
