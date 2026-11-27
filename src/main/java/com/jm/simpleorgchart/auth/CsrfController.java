package com.jm.simpleorgchart.auth;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.DeferredCsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
public class CsrfController {
	private final CookieCsrfTokenRepository csrfTokenRepository;

	CsrfController(CookieCsrfTokenRepository csrfTokenRepository) {
		this.csrfTokenRepository = csrfTokenRepository;
	}

	@GetMapping("/api/csrf")
	@Operation(operationId = "getCsrf")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = CsrfResponse.class)))
	public CsrfResponse csrf(HttpServletRequest request, HttpServletResponse response) {
		Object existing = request.getAttribute(DeferredCsrfToken.class.getName());
		if (existing instanceof DeferredCsrfToken deferredCsrfToken) {
			return csrf(deferredCsrfToken.get());
		}
		return csrf(csrfTokenRepository.loadDeferredToken(request, response).get());
	}

	private static CsrfResponse csrf(CsrfToken csrfToken) {
		return new CsrfResponse(csrfToken.getParameterName(), csrfToken.getHeaderName(), csrfToken.getToken());
	}
}
