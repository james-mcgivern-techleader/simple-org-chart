package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.csrf.DefaultCsrfToken;

class ImportEmptyBodyCsrfTokenRequestHandlerTests {

	private static final DefaultCsrfToken CSRF_TOKEN =
			new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "token");

	@ParameterizedTest
	@ValueSource(strings = {
			"/api/imports/users/previews/00000000-0000-0000-0000-000000000001/confirmations",
			"/api/imports/users/drafts/00000000-0000-0000-0000-000000000001/previews",
			"/api/imports/users/previews/00000000-0000-0000-0000-000000000001/drafts",
			"/api/imports/organisation/drafts/00000000-0000-0000-0000-000000000001/previews",
			"/api/imports/organisation/previews/00000000-0000-0000-0000-000000000001/drafts",
			"/api/imports/organisation/previews/00000000-0000-0000-0000-000000000001/revalidations",
			"/api/imports/organisation/previews/00000000-0000-0000-0000-000000000001/confirmations"
	})
	void emptyBodyRoutesResolveOnlyTheHeaderWithoutReadingAParameter(String path) {
		TrackingMockHttpServletRequest request = post(path);
		request.addHeader(CSRF_TOKEN.getHeaderName(), "header-token");
		request.addParameter(CSRF_TOKEN.getParameterName(), CSRF_TOKEN.getToken());

		String resolved = new ImportEmptyBodyCsrfTokenRequestHandler()
				.resolveCsrfTokenValue(request, CSRF_TOKEN);

		assertThat(resolved).isEqualTo("header-token");
		assertThat(request.parameterWasRead()).isFalse();

		TrackingMockHttpServletRequest parameterOnlyRequest = post(path);
		parameterOnlyRequest.addParameter(CSRF_TOKEN.getParameterName(), CSRF_TOKEN.getToken());

		String parameterOnlyResolved = new ImportEmptyBodyCsrfTokenRequestHandler()
				.resolveCsrfTokenValue(parameterOnlyRequest, CSRF_TOKEN);

		assertThat(parameterOnlyResolved).isNull();
		assertThat(parameterOnlyRequest.parameterWasRead()).isFalse();
	}

	@Test
	void unrelatedPostStillResolvesAValidPlainFormParameter() {
		TrackingMockHttpServletRequest request = post("/api/unrelated");
		request.addParameter(CSRF_TOKEN.getParameterName(), CSRF_TOKEN.getToken());

		String resolved = new ImportEmptyBodyCsrfTokenRequestHandler()
				.resolveCsrfTokenValue(request, CSRF_TOKEN);

		assertThat(resolved).isEqualTo(CSRF_TOKEN.getToken());
		assertThat(request.parameterWasRead()).isTrue();
	}

	private static TrackingMockHttpServletRequest post(String path) {
		TrackingMockHttpServletRequest request = new TrackingMockHttpServletRequest();
		request.setMethod("POST");
		request.setRequestURI(path);
		return request;
	}

	private static final class TrackingMockHttpServletRequest extends MockHttpServletRequest {

		private boolean parameterRead;

		@Override
		public String getParameter(String name) {
			parameterRead = true;
			return super.getParameter(name);
		}

		private boolean parameterWasRead() {
			return parameterRead;
		}
	}
}
