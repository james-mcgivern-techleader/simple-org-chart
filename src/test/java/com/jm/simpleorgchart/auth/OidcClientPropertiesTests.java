package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

class OidcClientPropertiesTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(TestConfiguration.class);

	@Test
	void bindsCompleteExplicitEndpointConfigurationWithoutDiscovery() {
		contextRunner.withPropertyValues(validProperties()).run(context -> {
			assertThat(context).hasNotFailed();
			OidcClientProperties properties = context.getBean(OidcClientProperties.class);
			assertThat(properties.issuer().toString()).isEqualTo("https://issuer.example.test");
			assertThat(properties.authorizationUri().toString())
					.isEqualTo("https://browser.example.test/oauth2/authorize");
			assertThat(properties.tokenUri().toString()).isEqualTo("http://oidc:8080/oauth2/token");
			assertThat(properties.userInfoUri().toString()).isEqualTo("http://oidc:8080/userinfo");
			assertThat(properties.jwkSetUri().toString()).isEqualTo("http://oidc:8080/oauth2/jwks");
			assertThat(properties.endSessionUri().toString()).isEqualTo("https://browser.example.test/logout");
			assertThat(properties.clientId()).isEqualTo("simple-org-chart");
			assertThat(properties.clientSecret()).isEqualTo("secret");
			assertThat(properties.scopes()).containsExactly("openid", "profile", "email");
			assertThat(properties.redirectUri()).contains("{registrationId}");

			ClientRegistrationRepository registrations =
					new SecurityConfiguration().clientRegistrationRepository(properties);
			ClientRegistration registration = registrations.findByRegistrationId("simple-org-chart");
			assertThat(registration.getProviderDetails().getAuthorizationUri())
					.isEqualTo("https://browser.example.test/oauth2/authorize");
			assertThat(registration.getProviderDetails().getTokenUri()).isEqualTo("http://oidc:8080/oauth2/token");
			assertThat(registration.getProviderDetails().getJwkSetUri()).isEqualTo("http://oidc:8080/oauth2/jwks");
			assertThat(registration.getProviderDetails().getConfigurationMetadata())
					.containsEntry("end_session_endpoint", "https://browser.example.test/logout");
		});
	}

	@Test
	void rejectsMissingBlankRelativeAndInconsistentValuesWithUsefulBindingFailure() {
		contextRunner.withPropertyValues(validProperties())
				.withPropertyValues("app.security.oidc.client-secret= ")
				.run(context -> assertBindingFailure(context, "client-secret"));

		contextRunner.withPropertyValues(validProperties())
				.withPropertyValues("app.security.oidc.token-uri=/oauth2/token")
				.run(context -> assertBindingFailure(context, "token-uri"));

		contextRunner.withPropertyValues(validProperties())
				.withPropertyValues("app.security.oidc.redirect-uri={baseUrl}/login/oauth2/code/provider")
				.run(context -> assertBindingFailure(context, "registrationId"));

		contextRunner.withPropertyValues(validProperties())
				.withPropertyValues("app.security.oidc.scopes=profile,email")
				.run(context -> assertBindingFailure(context, "openid"));

		contextRunner.withPropertyValues(validProperties())
				.withPropertyValues("app.security.oidc.jwk-set-uri=ftp://oidc/jwks")
				.run(context -> assertBindingFailure(context, "jwk-set-uri"));

		contextRunner.withPropertyValues(validProperties()[0])
				.run(context -> assertBindingFailure(context, "authorization-uri"));
	}

	private static void assertBindingFailure(
			org.springframework.boot.test.context.assertj.AssertableApplicationContext context,
			String expectedMessage) {
		assertThat(context).hasFailed();
		assertThat(context.getStartupFailure()).rootCause().hasMessageContaining(expectedMessage);
	}

	private static String[] validProperties() {
		return new String[] {
				"app.security.oidc.issuer=https://issuer.example.test",
				"app.security.oidc.authorization-uri=https://browser.example.test/oauth2/authorize",
				"app.security.oidc.token-uri=http://oidc:8080/oauth2/token",
				"app.security.oidc.user-info-uri=http://oidc:8080/userinfo",
				"app.security.oidc.jwk-set-uri=http://oidc:8080/oauth2/jwks",
				"app.security.oidc.end-session-uri=https://browser.example.test/logout",
				"app.security.oidc.client-id=simple-org-chart",
				"app.security.oidc.client-secret=secret",
				"app.security.oidc.scopes=openid,profile,email",
				"app.security.oidc.redirect-uri={baseUrl}/login/oauth2/code/{registrationId}"
		};
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(OidcClientProperties.class)
	static class TestConfiguration {
	}
}
