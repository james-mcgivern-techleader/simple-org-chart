package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.ServletInputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

class UserImportConfirmationBoundaryFilterTests {

	@ParameterizedTest
	@ValueSource(strings = {
		"/api/organisation-import-drafts/00000000-0000-0000-0000-000000000011/previews",
		"/api/organisation-import-previews/00000000-0000-0000-0000-000000000011/drafts",
		"/api/organisation-import-previews/00000000-0000-0000-0000-000000000011/revalidations",
		"/api/organisation-import-previews/00000000-0000-0000-0000-000000000011/confirmation"
	})
	void organisationRoutesBelongToTheirOwnBoundary(String path) throws Exception {
		var request = new MockHttpServletRequest("POST", path);
		request.setContent(new byte[] {1});
		var response = new MockHttpServletResponse();
		var authorization = mock(LocalUserAuthorization.class);
		var authentication = mock(Authentication.class);
		SecurityContextHolder.getContext().setAuthentication(authentication);
		when(authorization.hasRole(authentication, UserRole.ADMIN)).thenReturn(true);
		var invoked = new AtomicBoolean();
		new UserImportConfirmationBoundaryFilter(authorization, JsonMapper.builder().build())
				.doFilter(request, response, (req, res) -> invoked.set(true));
		assertThat(invoked).isTrue();
		assertThat(response.getStatus()).isEqualTo(200);
	}

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void unknownLengthNonemptyStreamIsReadAndRejectedBeforeTheApplicationChain() throws Exception {
		AtomicBoolean inputStreamRequested = new AtomicBoolean();
		MockHttpServletRequest request = new MockHttpServletRequest() {
			@Override
			public int getContentLength() {
				return -1;
			}

			@Override
			public long getContentLengthLong() {
				return -1;
			}

			@Override
			public ServletInputStream getInputStream() {
				inputStreamRequested.set(true);
				return super.getInputStream();
			}
		};
		request.setMethod("POST");
		request.setRequestURI("/api/user-import-previews/00000000-0000-0000-0000-000000000011/confirmation");
		request.setContent("unknown-length-private-body".getBytes(StandardCharsets.UTF_8));
		request.addHeader("Transfer-Encoding", "chunked");
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicBoolean applicationChainInvoked = new AtomicBoolean();
		LocalUserAuthorization authorization = mock(LocalUserAuthorization.class);
		Authentication authentication = mock(Authentication.class);
		SecurityContextHolder.getContext().setAuthentication(authentication);
		when(authorization.hasRole(authentication, UserRole.ADMIN)).thenReturn(true);
		UserImportConfirmationBoundaryFilter filter = new UserImportConfirmationBoundaryFilter(
				authorization, JsonMapper.builder().build());

		filter.doFilter(request, response, (ignoredRequest, ignoredResponse) ->
				applicationChainInvoked.set(true));

		assertThat(request.getContentLengthLong()).isEqualTo(-1);
		assertThat(inputStreamRequested).isTrue();
		assertThat(applicationChainInvoked).isFalse();
		assertThat(response.getStatus()).isEqualTo(400);
		assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
		assertThat(response.getContentAsString())
				.contains("\"code\":\"INVALID_REQUEST\"")
				.doesNotContain("unknown-length-private-body");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"/api/user-import-drafts/00000000-0000-0000-0000-000000000011/previews",
		"/api/user-import-previews/00000000-0000-0000-0000-000000000011/drafts"
	})
	void transitionUnknownLengthNonemptyStreamsAreRejectedBeforeTheApplicationChain(String path) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest() {
			@Override
			public int getContentLength() {
				return -1;
			}

			@Override
			public long getContentLengthLong() {
				return -1;
			}
		};
		request.setMethod("POST");
		request.setRequestURI(path);
		request.setContent("unknown-length-private-body".getBytes(StandardCharsets.UTF_8));
		request.addHeader("Transfer-Encoding", "chunked");
		MockHttpServletResponse response = new MockHttpServletResponse();
		AtomicBoolean applicationChainInvoked = new AtomicBoolean();
		LocalUserAuthorization authorization = mock(LocalUserAuthorization.class);
		Authentication authentication = mock(Authentication.class);
		SecurityContextHolder.getContext().setAuthentication(authentication);
		when(authorization.hasRole(authentication, UserRole.ADMIN)).thenReturn(true);
		UserImportConfirmationBoundaryFilter filter = new UserImportConfirmationBoundaryFilter(
				authorization, JsonMapper.builder().build());

		filter.doFilter(request, response, (ignoredRequest, ignoredResponse) ->
				applicationChainInvoked.set(true));

		assertThat(applicationChainInvoked).isFalse();
		assertThat(response.getStatus()).isEqualTo(400);
		assertThat(response.getContentAsString())
				.contains("\"code\":\"INVALID_REQUEST\"")
				.doesNotContain("unknown-length-private-body");
	}
}
