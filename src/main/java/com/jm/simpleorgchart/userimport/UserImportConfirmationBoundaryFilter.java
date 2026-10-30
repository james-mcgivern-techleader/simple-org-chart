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
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

public final class UserImportConfirmationBoundaryFilter extends OncePerRequestFilter {

	private static final PathPatternRequestMatcher CONFIRMATION_REQUEST =
			PathPatternRequestMatcher.pathPattern(
					HttpMethod.POST, "/api/user-import-previews/{previewId}/confirmation");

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
		if (!CONFIRMATION_REQUEST.matches(request)
				|| !localUserAuthorization.hasRole(
						SecurityContextHolder.getContext().getAuthentication(), UserRole.ADMIN)) {
			filterChain.doFilter(request, response);
			return;
		}

		long startedAt = UserImportConfirmationAudit.start();
		if (hasNonEmptyBody(request)) {
			UserImportConfirmationAudit.logFailure("failed", startedAt);
			writeInvalidBody(response, request);
			return;
		}

		try {
			filterChain.doFilter(request, response);
		}
		finally {
			if (!UserImportConfirmationAudit.serviceWasInvoked(request)
					&& response.getStatus() >= HttpStatus.BAD_REQUEST.value()) {
				UserImportConfirmationAudit.logFailure("failed", startedAt);
			}
		}
	}

	private static boolean hasNonEmptyBody(HttpServletRequest request) throws IOException, ServletException {
		if (request.getContentLengthLong() > 0 || request.getInputStream().read() != -1) {
			return true;
		}
		if (request.getContentType() == null
				|| !request.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/")) {
			return false;
		}
		MultipartHttpServletRequest multipartRequest =
				WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
		return (multipartRequest != null && !multipartRequest.getMultiFileMap().isEmpty())
				|| !request.getParts().isEmpty();
	}

	private void writeInvalidBody(HttpServletResponse response, HttpServletRequest request) throws IOException {
		response.setStatus(HttpStatus.BAD_REQUEST.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		jsonMapper.writeValue(response.getOutputStream(), new ApiError(
				HttpStatus.BAD_REQUEST.value(),
				"INVALID_REQUEST",
				"User import confirmation request body must be empty",
				request.getRequestURI()));
	}
}
