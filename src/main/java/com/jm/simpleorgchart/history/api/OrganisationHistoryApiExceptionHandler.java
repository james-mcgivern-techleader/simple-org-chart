package com.jm.simpleorgchart.history.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.history.HistoryNotFoundException;
import com.jm.simpleorgchart.history.HistoryControlConflictException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice(assignableTypes=OrganisationHistoryController.class)
@Order(-1)
public class OrganisationHistoryApiExceptionHandler {
    @ExceptionHandler(HistoryNotFoundException.class)
    ResponseEntity<ApiError> missing(HttpServletRequest request){return response(404,"HISTORY_NOT_FOUND","History entry is unavailable",request);}
    @ExceptionHandler({IllegalArgumentException.class,MethodArgumentTypeMismatchException.class,MethodArgumentNotValidException.class,HttpMessageNotReadableException.class})
    ResponseEntity<ApiError> invalid(HttpServletRequest request){return response(400,"INVALID_REQUEST","History request is invalid",request);}
    @ExceptionHandler(HistoryControlConflictException.class)
    ResponseEntity<ApiError> conflict(HttpServletRequest request){return response(409,"HISTORY_CONFLICT","History changed or this action cannot safely be applied",request);}
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unavailable(Exception exception,HttpServletRequest request){if(exception instanceof AccessDeniedException denied)throw denied;return response(503,"HISTORY_UNAVAILABLE","History is unavailable; contact an administrator",request);}
    private static ResponseEntity<ApiError> response(int status,String code,String message,HttpServletRequest request){return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new ApiError(status,code,message,request.getRequestURI()));}
}
