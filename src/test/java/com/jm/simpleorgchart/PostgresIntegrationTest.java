package com.jm.simpleorgchart;

import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@Isolated("starts a dedicated PostgreSQL container")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public abstract class PostgresIntegrationTest {

	@Container
	protected static final PostgreSQLContainer POSTGRESQL = new PostgreSQLContainer("postgres:17-alpine");

	@DynamicPropertySource
	static void postgresProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRESQL::getUsername);
		registry.add("spring.datasource.password", POSTGRESQL::getPassword);
		registry.add("app.security.oidc.issuer", () -> "https://issuer.example.test");
		registry.add("app.security.oidc.authorization-uri", () -> "https://browser.example.test/authorize");
		registry.add("app.security.oidc.token-uri", () -> "http://oidc:8080/token");
		registry.add("app.security.oidc.user-info-uri", () -> "http://oidc:8080/userinfo");
		registry.add("app.security.oidc.jwk-set-uri", () -> "http://oidc:8080/jwks");
		registry.add("app.security.oidc.end-session-uri", () -> "https://browser.example.test/logout");
		registry.add("app.security.oidc.client-id", () -> "simple-org-chart");
		registry.add("app.security.oidc.client-secret", () -> "test-secret");
		registry.add("app.security.oidc.scopes", () -> "openid,profile,email");
		registry.add("app.security.oidc.redirect-uri", () -> "{baseUrl}/login/oauth2/code/{registrationId}");
		registry.add("server.servlet.session.cookie.secure", () -> "false");
	}
}
