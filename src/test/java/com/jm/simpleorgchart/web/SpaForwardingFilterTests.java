package com.jm.simpleorgchart.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SpaForwardingFilterTests {

	private final SpaForwardingFilter filter = new SpaForwardingFilter();

	@Test
	void forwardsHtmlGetForClientRoute() throws Exception {
		MockHttpServletRequest request = request("GET", "/future/people", "text/html");
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicBoolean chainInvoked = new AtomicBoolean();

		filter.doFilter(request, response, recordingChain(chainInvoked));

		assertThat(response.getForwardedUrl()).isEqualTo("/index.html");
		assertThat(chainInvoked).isFalse();
	}

	@Test
	void passesApiRouteThrough() throws Exception {
		assertPassedThrough(request("GET", "/api/missing", "text/html"));
	}

	@Test
	void passesApiRootThrough() throws Exception {
		assertPassedThrough(request("GET", "/api", "text/html"));
	}

	@Test
	void passesDottedAssetPathThrough() throws Exception {
		assertPassedThrough(request("GET", "/assets/missing.js", "text/html"));
	}

	@Test
	void passesEncodedApiPathThrough() throws Exception {
		assertPassedThrough(request("GET", "/%61pi/missing", "text/html"));
	}

	@Test
	void passesMatrixParameterizedApiPathThrough() throws Exception {
		assertPassedThrough(request("GET", "/api;v=1/missing", "text/html"));
	}

	@Test
	void passesEncodedDottedAssetPathThrough() throws Exception {
		assertPassedThrough(request("GET", "/assets/missing%2Ejs", "text/html"));
	}

	@Test
	void passesNonGetRequestThrough() throws Exception {
		assertPassedThrough(request("POST", "/future/people", "text/html"));
	}

	@Test
	void passesRequestWithoutAcceptHeaderThrough() throws Exception {
		assertPassedThrough(request("GET", "/future/people", null));
	}

	@Test
	void passesMalformedAcceptHeaderThroughWithoutThrowing() {
		MockHttpServletRequest request = request("GET", "/future/people", "not a media type;");

		assertThatCode(() -> assertPassedThrough(request)).doesNotThrowAnyException();
	}

	@Test
	void passesDispatcherForwardThrough() throws Exception {
		MockHttpServletRequest request = request("GET", "/future/people", "text/html");
		request.setDispatcherType(DispatcherType.FORWARD);

		assertPassedThrough(request);
	}

	private void assertPassedThrough(MockHttpServletRequest request) throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicBoolean chainInvoked = new AtomicBoolean();

		filter.doFilter(request, response, recordingChain(chainInvoked));

		assertThat(chainInvoked).isTrue();
		assertThat(response.getForwardedUrl()).isNull();
	}

	private MockHttpServletRequest request(String method, String uri, String accept) {
		MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
		if (accept != null) {
			request.addHeader(HttpHeaders.ACCEPT, accept);
		}
		return request;
	}

	private FilterChain recordingChain(AtomicBoolean invoked) {
		return (request, response) -> invoked.set(true);
	}
}
