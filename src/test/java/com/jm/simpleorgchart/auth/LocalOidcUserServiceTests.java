package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

class LocalOidcUserServiceTests {

	@Test
	void provisionsFromExactValidatedClaimsAndReturnsLocalPrincipal() throws Exception {
		OidcUserService delegate = mock(OidcUserService.class);
		AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
		OidcUserRequest request = mock(OidcUserRequest.class);
		OidcUser validatedUser = validatedUser();
		User localUser = User.create(
				"Ada Lovelace", EmailAddress.of("ada@example.com"), null, null, null, Set.of(UserRole.USER));
		when(delegate.loadUser(request)).thenReturn(validatedUser);
		when(authenticatedUserService.provision(new OidcIdentity(
				"https://issuer.example.test", "subject-123", "Ada@Example.COM", true,
				"Ada Lovelace", "Ada", "Lovelace"))).thenReturn(localUser);

		LocalOidcUser result = new LocalOidcUserService(delegate, authenticatedUserService).loadUser(request);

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
		assertSafeProvisioningFailure(new InvalidOidcIdentityException("unverified ada@example.com"));
	}

	@Test
	void translatesIdentityLinkConflictToSafeAuthenticationFailure() throws Exception {
		assertSafeProvisioningFailure(new IdentityLinkConflictException("issuer subject belongs to another user"));
	}

	private static void assertSafeProvisioningFailure(RuntimeException provisioningFailure) throws Exception {
		OidcUserService delegate = mock(OidcUserService.class);
		AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
		OidcUserRequest request = mock(OidcUserRequest.class);
		when(delegate.loadUser(request)).thenReturn(validatedUser());
		when(authenticatedUserService.provision(new OidcIdentity(
				"https://issuer.example.test", "subject-123", "Ada@Example.COM", true,
				"Ada Lovelace", "Ada", "Lovelace"))).thenThrow(provisioningFailure);

		assertThatThrownBy(() -> new LocalOidcUserService(delegate, authenticatedUserService).loadUser(request))
				.isInstanceOfSatisfying(OAuth2AuthenticationException.class, failure -> {
					assertThat(failure.getError().getErrorCode()).isEqualTo("local_user_provisioning_failed");
					assertThat(failure).hasCause(provisioningFailure);
					assertThat(failure.getMessage())
							.doesNotContain("ada@example.com", "issuer subject", provisioningFailure.getMessage());
				});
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
