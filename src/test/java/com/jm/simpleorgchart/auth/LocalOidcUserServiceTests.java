package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class LocalOidcUserServiceTests {

	@Test
	void provisionsFromExactValidatedClaimsAndReturnsLocalPrincipal() throws Exception {
		OidcUserService delegate = mock(OidcUserService.class);
		AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
		OidcUserRequest request = mock(OidcUserRequest.class);
		OidcUser validatedUser = validatedUser();
		User localUser = User.provision(
				"Ada Lovelace", EmailAddress.of("ada@example.com"), Set.of(UserRole.USER));
		when(delegate.loadUser(request)).thenReturn(validatedUser);
		when(authenticatedUserService.provision(new OidcIdentity(
				"https://issuer.example.test", "subject-123", "Ada@Example.COM", true,
				"Ada Lovelace", "Ada", "Lovelace"))).thenReturn(localUser);

		LocalOidcUser result;
		try (AuthenticationLogCapture logs = new AuthenticationLogCapture()) {
			result = new LocalOidcUserService(delegate, authenticatedUserService).loadUser(request);
			assertThat(logs.events()).isEmpty();
		}

		assertThat(result.localUserId()).isEqualTo(localUser.getId());
		assertThat(result.getSubject()).isEqualTo("subject-123");
		assertThat(result.getClaims()).containsEntry("email", "Ada@Example.COM");
		assertThat(result.getAuthorities()).extracting("authority").containsExactly("OIDC_USER");
		assertThat(result.toString()).doesNotContain("id-token-value", "access-token-value");
		ByteArrayOutputStream serialized = new ByteArrayOutputStream();
		try (ObjectOutputStream output = new ObjectOutputStream(serialized)) {
			output.writeObject(result);
		}
		try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(serialized.toByteArray()))) {
			assertThat(((LocalOidcUser) input.readObject()).localUserId()).isEqualTo(localUser.getId());
		}
		verify(delegate).loadUser(request);
		verify(authenticatedUserService).provision(new OidcIdentity(
				"https://issuer.example.test", "subject-123", "Ada@Example.COM", true,
				"Ada Lovelace", "Ada", "Lovelace"));
		verifyNoMoreInteractions(delegate, authenticatedUserService);
	}

	@Test
	void translatesInvalidIdentityProvisioningFailureToSafeAuthenticationFailure() throws Exception {
		assertSafeProvisioningFailure(new InvalidOidcIdentityException("unverified ada@example.com"), "local_claim_validation_failed");
	}

	@Test
	void translatesIdentityLinkConflictToSafeAuthenticationFailure() throws Exception {
		assertSafeProvisioningFailure(new IdentityLinkConflictException("issuer subject belongs to another user"), "local_identity_linking_failed");
	}

	@Test
	void translatesUnexpectedLocalProvisioningFailureToSafeAuthenticationFailure() throws Exception {
		assertSafeProvisioningFailure(new IllegalStateException("sensitive provisioning detail"), "local_user_provisioning_failed");
	}

	private static void assertSafeProvisioningFailure(RuntimeException provisioningFailure, String expectedCode) throws Exception {
		OidcUserService delegate = mock(OidcUserService.class);
		AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
		OidcUserRequest request = mock(OidcUserRequest.class);
		when(delegate.loadUser(request)).thenReturn(validatedUser());
		when(authenticatedUserService.provision(new OidcIdentity(
				"https://issuer.example.test", "subject-123", "Ada@Example.COM", true,
				"Ada Lovelace", "Ada", "Lovelace"))).thenThrow(provisioningFailure);

		assertThatThrownBy(() -> new LocalOidcUserService(delegate, authenticatedUserService).loadUser(request))
				.isInstanceOfSatisfying(OAuth2AuthenticationException.class, failure -> {
					assertThat(failure.getError().getErrorCode()).isEqualTo(expectedCode);
					assertThat(failure).hasCause(provisioningFailure);
					assertThat(failure.getMessage())
							.doesNotContain("ada@example.com", "issuer subject", provisioningFailure.getMessage());
				});
	}

	@ParameterizedTest
	@MethodSource("persistenceFailures")
	void translatesPersistenceAndTransactionFailuresToSafeAuthenticationFailure(RuntimeException failure) throws Exception {
		assertSafeProvisioningFailure(failure, "local_persistence_failed");
	}

	static Stream<RuntimeException> persistenceFailures() {
		return Stream.of(
				new DataIntegrityViolationException("database constraint: ada@example.com"),
				new DataAccessResourceFailureException("database host secret-db"),
				new TransactionSystemException("transaction failed with secret credentials"),
				new UnexpectedRollbackException("rollback for ada@example.com"));
	}

	@Test
	void persistenceFailureInCallbackRedirectsWithoutAnAuthenticatedSession() throws Exception {
		OidcUserService delegate = mock(OidcUserService.class);
		AuthenticatedUserService provisioning = mock(AuthenticatedUserService.class);
		when(delegate.loadUser(any())).thenReturn(validatedUser());
		when(provisioning.provision(any()))
				.thenThrow(new DataIntegrityViolationException("secret database detail"));
		LocalOidcUserService adapter = new LocalOidcUserService(delegate, provisioning);
		var registration = ClientRegistration
				.withRegistrationId("simple-org-chart").clientId("client").clientSecret("secret")
				.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
				.redirectUri("http://localhost/login/oauth2/code/simple-org-chart")
				.authorizationUri("https://provider.example/authorize").tokenUri("https://provider.example/token")
				.build();
		var registrations = new InMemoryClientRegistrationRepository(registration);
		var filter = new OAuth2LoginAuthenticationFilter(
				registrations, new InMemoryOAuth2AuthorizedClientService(registrations));
		filter.setAuthenticationManager(authentication -> {
			adapter.loadUser(mock(OidcUserRequest.class));
			throw new AssertionError("Provisioning failure must prevent successful authentication");
		});
		filter.setAuthenticationFailureHandler(new OidcAuthenticationFailureHandler());
		var request = new MockHttpServletRequest("GET", "/login/oauth2/code/simple-org-chart");
		request.setServletPath("/login/oauth2/code/simple-org-chart");
		request.setParameter("code", "authorization-code-secret");
		request.setParameter("state", "expected-state");
		var response = new MockHttpServletResponse();
		var authorization = OAuth2AuthorizationRequest.authorizationCode()
				.authorizationUri("https://provider.example/authorize").clientId("client")
				.redirectUri("http://localhost/login/oauth2/code/simple-org-chart").state("expected-state")
				.attributes(attributes -> attributes.put("registration_id", "simple-org-chart")).build();
		new HttpSessionOAuth2AuthorizationRequestRepository()
				.saveAuthorizationRequest(authorization, request, response);
		try {
			filter.doFilter(request, response, new MockFilterChain());
			assertThat(response.getRedirectedUrl()).isEqualTo("/?loginError");
			assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
			assertThat(request.getSession().getAttribute("SPRING_SECURITY_CONTEXT")).isNull();
		}
		finally {
			SecurityContextHolder.clearContext();
		}
	}

	private static OidcUser validatedUser() throws Exception {
		Instant issuedAt = Instant.parse("2026-10-18T10:00:00Z");
		Map<String, Object> claims = Map.of(
				"iss", URI.create("https://issuer.example.test").toURL(),
				"sub", "subject-123",
				"email", "Ada@Example.COM",
				"email_verified", true,
				"name", "Ada Lovelace",
				"given_name", "Ada",
				"family_name", "Lovelace");
		OidcIdToken idToken = new OidcIdToken("id-token-value", issuedAt, issuedAt.plusSeconds(300), claims);
		return new DefaultOidcUser(Set.of(new SimpleGrantedAuthority("OIDC_USER")), idToken);
	}
}
