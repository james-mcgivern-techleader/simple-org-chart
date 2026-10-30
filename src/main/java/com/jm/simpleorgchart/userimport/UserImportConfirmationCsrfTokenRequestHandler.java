package com.jm.simpleorgchart.userimport;

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

public final class UserImportConfirmationCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

	private static final PathPatternRequestMatcher CONFIRMATION_REQUEST =
			PathPatternRequestMatcher.pathPattern(
					HttpMethod.POST, "/api/user-import-previews/{previewId}/confirmation");

	private final CsrfTokenRequestHandler delegate = new CsrfTokenRequestAttributeHandler();

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			Supplier<CsrfToken> deferredCsrfToken) {
		delegate.handle(request, response, deferredCsrfToken);
	}

	@Override
	public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
		if (CONFIRMATION_REQUEST.matches(request)) {
			return request.getHeader(csrfToken.getHeaderName());
		}
		return delegate.resolveCsrfTokenValue(request, csrfToken);
	}
}
