package com.jm.simpleorgchart.personprofile;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import com.jm.simpleorgchart.api.*;
import com.jm.simpleorgchart.user.UserNotFoundException;

@RestControllerAdvice(assignableTypes={AdminPersonProfileController.class,ProfilePhotoController.class})
@org.springframework.core.annotation.Order(-3)
public class AdminPersonProfileApiExceptionHandler {
    @ExceptionHandler(UserNotFoundException.class)
    ResponseEntity<ApiError> missing() {return ResponseEntity.status(404).body(new ApiError(404,"PROFILE_UNAVAILABLE","Profile is unavailable","/api/users/profile"));}
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> invalid(HttpServletRequest r) {return ApiErrors.response(HttpStatus.BAD_REQUEST,"INVALID_REQUEST","Profile request is invalid",r);}
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    ResponseEntity<ApiError> conflict(org.springframework.dao.DataIntegrityViolationException e,HttpServletRequest r) {
        if(!DatabaseConstraint.name(e).orElse("").equals("ux_app_user_email_lower"))throw e;
        return ApiErrors.response(HttpStatus.CONFLICT,"PROFILE_CONFLICT","Profile cannot be saved with these details",r);
    }
}
