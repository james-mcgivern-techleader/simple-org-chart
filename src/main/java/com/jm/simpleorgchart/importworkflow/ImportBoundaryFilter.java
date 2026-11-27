package com.jm.simpleorgchart.importworkflow;

import java.io.IOException;
import java.util.function.Consumer;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

public final class ImportBoundaryFilter extends OncePerRequestFilter {

	private final LocalUserAuthorization authorization;
	private final JsonMapper jsonMapper;
	private final Consumer<ImportType> confirmationFailure;

	public ImportBoundaryFilter(
			LocalUserAuthorization authorization,
			JsonMapper jsonMapper,
			Consumer<ImportType> confirmationFailure) {
		this.authorization = authorization;
		this.jsonMapper = jsonMapper;
		this.confirmationFailure = confirmationFailure;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain chain) throws IOException, ServletException {
		ImportRoute route = ImportRoute.match(request);
		if (route == null || !authorization.hasRole(
				SecurityContextHolder.getContext().getAuthentication(), UserRole.ADMIN)) {
			chain.doFilter(request, response);
			return;
		}

		try {
			route.variables(request).values().forEach(ImportRequestBoundary::canonicalId);
			if (route.requiresEmptyBody()) {
				ImportRequestBoundary.requireEmpty(request);
			}
			if (route.requiresIfMatch()) {
				ImportRequestBoundary.ifMatch(request, route.importType());
			}
			if (route.confirmation()) {
				ImportRequestBoundary.idempotencyKey(request);
			}
		}
		catch (ImportProtocolException exception) {
			if (route.confirmation()) {
				confirmationFailure.accept(route.importType());
			}
			write(response, request, HttpStatus.PRECONDITION_REQUIRED,
					"IF_MATCH_REQUIRED", exception.getMessage());
			return;
		}
		catch (IllegalArgumentException | ServletException exception) {
			if (route.confirmation()) {
				confirmationFailure.accept(route.importType());
			}
			write(response, request, HttpStatus.BAD_REQUEST,
					"INVALID_REQUEST", "Import request is invalid");
			return;
		}

		chain.doFilter(request, response);
	}

	private void write(
			HttpServletResponse response,
			HttpServletRequest request,
			HttpStatus status,
			String code,
			String message) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		jsonMapper.writeValue(response.getOutputStream(), ImportApiError.basic(
				status.value(), code, message, request.getRequestURI()));
	}
}
