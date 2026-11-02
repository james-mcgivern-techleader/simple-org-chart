package com.jm.simpleorgchart.userimport;

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

public final class UserImportEmptyBodyCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

	private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
	private final CsrfTokenRequestAttributeHandler xor = new XorCsrfTokenRequestAttributeHandler();

	public UserImportEmptyBodyCsrfTokenRequestHandler() {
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
		if (UserImportEmptyBodyRoute.match(request) != null) {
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
