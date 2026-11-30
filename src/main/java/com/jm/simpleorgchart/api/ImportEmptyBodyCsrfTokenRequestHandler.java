package com.jm.simpleorgchart.api;

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import com.jm.simpleorgchart.importworkflow.ImportRoute;

public final class ImportEmptyBodyCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

	private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
	private final CsrfTokenRequestAttributeHandler xor = new XorCsrfTokenRequestAttributeHandler();

	public ImportEmptyBodyCsrfTokenRequestHandler() {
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
		ImportRoute route = ImportRoute.match(request);
		// The photo upload contains exactly one file part. Require header CSRF so authentication
        // and CSRF rejection never trigger servlet multipart parsing through getParameter().
        boolean photoUpload="PUT".equals(request.getMethod())
                && (request.getRequestURI().substring(request.getContextPath().length()).matches("/api/(?:profile/photo|users/[^/]+/profile/photo)"));
        if (photoUpload || route != null && route.requiresEmptyBody()) {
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
