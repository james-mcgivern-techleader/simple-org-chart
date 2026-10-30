package com.jm.simpleorgchart.userimport;

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.StringUtils;

public final class UserImportConfirmationCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

	private static final PathPatternRequestMatcher CONFIRMATION_REQUEST =
			PathPatternRequestMatcher.pathPattern(
					HttpMethod.POST, "/api/user-import-previews/{previewId}/confirmation");

	private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
	private final CsrfTokenRequestAttributeHandler xor = new XorCsrfTokenRequestAttributeHandler();

	public UserImportConfirmationCsrfTokenRequestHandler() {
		xor.setCsrfRequestAttributeName(null);
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			Supplier<CsrfToken> deferredCsrfToken) {
		xor.handle(request, response, deferredCsrfToken);
	}

	@Override
	public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
		if (CONFIRMATION_REQUEST.matches(request)) {
			return request.getHeader(csrfToken.getHeaderName());
		}
		if (StringUtils.hasText(request.getHeader(csrfToken.getHeaderName()))) {
			return plain.resolveCsrfTokenValue(request, csrfToken);
		}
		String parameterValue = request.getParameter(csrfToken.getParameterName());
		if (csrfToken.getToken().equals(parameterValue)) {
			return parameterValue;
		}
		return xor.resolveCsrfTokenValue(request, csrfToken);
	}
}
