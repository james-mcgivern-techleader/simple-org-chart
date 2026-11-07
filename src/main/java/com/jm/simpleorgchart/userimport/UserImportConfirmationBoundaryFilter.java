package com.jm.simpleorgchart.userimport;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ImportEmptyBodyRoute;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

public final class UserImportConfirmationBoundaryFilter extends OncePerRequestFilter {

	private final LocalUserAuthorization localUserAuthorization;
	private final JsonMapper jsonMapper;

	public UserImportConfirmationBoundaryFilter(
			LocalUserAuthorization localUserAuthorization,
			JsonMapper jsonMapper) {
		this.localUserAuthorization = localUserAuthorization;
		this.jsonMapper = jsonMapper;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		ImportEmptyBodyRoute route = ImportEmptyBodyRoute.match(request);
		if (route == null || route.owner() != ImportEmptyBodyRoute.Owner.USER || !localUserAuthorization.hasRole(
						SecurityContextHolder.getContext().getAuthentication(), UserRole.ADMIN)) {
			filterChain.doFilter(request, response);
			return;
		}

		long startedAt = route.confirmation() ? UserImportConfirmationAudit.start() : 0;
		if (UserImportEmptyBodyRequest.hasNonEmptyBody(request)) {
			if (route.confirmation()) {
				UserImportConfirmationAudit.logFailure("failed", startedAt);
			}
			writeInvalidBody(response, request, route.invalidBodyMessage());
			return;
		}

		try {
			filterChain.doFilter(request, response);
		}
		finally {
			if (route.confirmation()
					&& !UserImportConfirmationAudit.serviceWasInvoked(request)
					&& response.getStatus() >= HttpStatus.BAD_REQUEST.value()) {
				UserImportConfirmationAudit.logFailure("failed", startedAt);
			}
		}
	}

	private void writeInvalidBody(
			HttpServletResponse response,
			HttpServletRequest request,
			String message) throws IOException {
		response.setStatus(HttpStatus.BAD_REQUEST.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		jsonMapper.writeValue(response.getOutputStream(), new ApiError(
				HttpStatus.BAD_REQUEST.value(),
				"INVALID_REQUEST",
				message,
				request.getRequestURI()));
	}
}
