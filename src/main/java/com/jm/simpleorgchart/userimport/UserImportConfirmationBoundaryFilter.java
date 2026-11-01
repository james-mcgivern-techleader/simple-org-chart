package com.jm.simpleorgchart.userimport;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import com.jm.simpleorgchart.api.ApiError;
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
		EmptyBodyRoute route = EmptyBodyRoute.match(request);
		if (route == null || !localUserAuthorization.hasRole(
						SecurityContextHolder.getContext().getAuthentication(), UserRole.ADMIN)) {
			filterChain.doFilter(request, response);
			return;
		}

		long startedAt = route.audited() ? UserImportConfirmationAudit.start() : 0;
		if (UserImportEmptyBodyRequest.hasNonEmptyBody(request)) {
			if (route.audited()) {
				UserImportConfirmationAudit.logFailure("failed", startedAt);
			}
			writeInvalidBody(response, request, route.message());
			return;
		}

		try {
			filterChain.doFilter(request, response);
		}
		finally {
			if (route.audited()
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

	private enum EmptyBodyRoute {
		CONFIRMATION(
				"/api/user-import-previews/{previewId}/confirmation",
				"User import confirmation request body must be empty",
				true),
		DRAFT_PREVIEW(
				"/api/user-import-drafts/{draftId}/previews",
				"User import draft preview request body must be empty",
				false),
		PREVIEW_DRAFT(
				"/api/user-import-previews/{previewId}/drafts",
				"User import preview draft request body must be empty",
				false);

		private final PathPatternRequestMatcher matcher;
		private final String message;
		private final boolean audited;

		EmptyBodyRoute(String path, String message, boolean audited) {
			this.matcher = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, path);
			this.message = message;
			this.audited = audited;
		}

		private static EmptyBodyRoute match(HttpServletRequest request) {
			for (EmptyBodyRoute route : values()) {
				if (route.matcher.matches(request)) {
					return route;
				}
			}
			return null;
		}

		private String message() {
			return message;
		}

		private boolean audited() {
			return audited;
		}
	}
}
