package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import java.io.IOException;
import java.util.Collections;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.jm.simpleorgchart.api.ApiError;
import com.jm.simpleorgchart.api.ImportEmptyBodyRoute;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

/** Only the organisation confirmation endpoint belongs to this boundary. */
public final class OrganisationImportConfirmationBoundaryFilter extends OncePerRequestFilter {

	private final LocalUserAuthorization authorization;
	private final JsonMapper mapper;

	public OrganisationImportConfirmationBoundaryFilter(LocalUserAuthorization authorization, JsonMapper mapper) {
		this.authorization = authorization;
		this.mapper = mapper;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		var route = ImportEmptyBodyRoute.match(request);
		if (route == null || route.owner() != ImportEmptyBodyRoute.Owner.ORGANISATION || !route.confirmation()
				|| !authorization.hasRole(SecurityContextHolder.getContext().getAuthentication(), UserRole.ADMIN)) {
			chain.doFilter(request, response);
			return;
		}
		try {
			OrganisationImportRequestBoundary.requireEmpty(request);
			String path = request.getRequestURI();
			String prefix = request.getContextPath() + "/api/organisation-import-previews/";
			OrganisationImportRequestBoundary.id(path.substring(prefix.length(), path.length() - "/confirmation".length()));
			StrongEtag.parse(singleHeader(request, "If-Match", true));
			ImportIdempotencyKey.parse(singleHeader(request, "Idempotency-Key", false));
		} catch (OrganisationImportIfMatchRequiredException exception) {
			reject(request, response, 428, "IF_MATCH_REQUIRED", "If-Match header is required");
			return;
		} catch (IllegalArgumentException | ServletException exception) {
			reject(request, response, 400, "INVALID_REQUEST", "Organisation import confirmation request is invalid");
			return;
		}
		chain.doFilter(request, response);
	}

	static String singleHeader(HttpServletRequest request, String name, boolean precondition) {
		var values = Collections.list(request.getHeaders(name));
		if (values.isEmpty() && precondition) {
			throw new OrganisationImportIfMatchRequiredException();
		}
		if (values.size() != 1) {
			throw new IllegalArgumentException("Exactly one request header is required");
		}
		return values.getFirst();
	}

	private void reject(HttpServletRequest request, HttpServletResponse response, int status, String code, String message)
			throws IOException {
		OrganisationImportConfirmationAudit.failure(OrganisationImportConfirmationAudit.Failure.FAILED);
		response.setStatus(status);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		mapper.writeValue(response.getOutputStream(), new ApiError(status, code, message, request.getRequestURI()));
	}
}
