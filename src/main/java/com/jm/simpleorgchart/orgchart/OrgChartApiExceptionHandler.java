package com.jm.simpleorgchart.orgchart;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ApiErrors;
import com.jm.simpleorgchart.orgchart.image.OrgChartRenderException;
import com.jm.simpleorgchart.position.PositionNotFoundException;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.user.UserNotFoundException;

@RestControllerAdvice(basePackageClasses = OrgChartController.class)
public class OrgChartApiExceptionHandler {

	@ExceptionHandler(UserNotFoundException.class)
	ResponseEntity<ApiError> handleUserNotFound(UserNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(TeamNotFoundException.class)
	ResponseEntity<ApiError> handleTeamNotFound(TeamNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(PositionNotFoundException.class)
	ResponseEntity<ApiError> handlePositionNotFound(PositionNotFoundException exception, HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.NOT_FOUND, "POSITION_NOT_FOUND", exception.getMessage(), request);
	}

	@ExceptionHandler(InvalidOrgChartException.class)
	ResponseEntity<ApiError> handleInvalidOrgChart(HttpServletRequest request) {
		return ApiErrors.response(HttpStatus.CONFLICT, "ORG_CHART_INVALID", "Organisation chart is invalid", request);
	}

	@ExceptionHandler(OrgChartRenderException.class)
	ResponseEntity<ApiError> handleOrgChartRender(
			OrgChartRenderException exception,
			HttpServletRequest request) {
		return switch (exception.reason()) {
			case UNAVAILABLE -> ApiErrors.response(
					HttpStatus.SERVICE_UNAVAILABLE,
					"ORG_CHART_RENDER_UNAVAILABLE",
					"Organisation chart rendering is unavailable",
					request);
			case TIMEOUT -> ApiErrors.response(
					HttpStatus.GATEWAY_TIMEOUT,
					"ORG_CHART_RENDER_TIMEOUT",
					"Organisation chart rendering timed out",
					request);
		};
	}
}
