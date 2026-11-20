package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class McpServerPropertiesTests {

	private static final String VALID_KEY = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
	private static final String FIRST_DIGEST = "sha256:" + "a".repeat(64);
	private static final String SECOND_DIGEST = "sha256:" + "b".repeat(64);

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(TestConfiguration.class);

	@Test
	void mcpIsDisabledByDefault() {
		contextRunner.run(context -> {
			assertThat(context).hasNotFailed();
			McpServerProperties properties = context.getBean(McpServerProperties.class);
			assertThat(properties.enabled()).isFalse();
			assertThat(properties.allowInsecureLoopback()).isFalse();
			assertThat(properties.cursorTtl()).isEqualTo(Duration.ofMinutes(15));
			assertThat(properties.cursorEncryptionKey()).isNull();
			assertThat(properties.allowedOrigins()).isEmpty();
			assertThat(properties.clients()).isEmpty();
		});
	}

	@Test
	void enabledConfigurationRequiresEncryptionKeyAndOneEnabledClient() {
		contextRunner.withPropertyValues(
				"app.mcp.enabled=true",
				"app.mcp.clients[0].id=codex",
				"app.mcp.clients[0].token-digest=" + FIRST_DIGEST,
				"app.mcp.clients[0].enabled=true")
				.run(context -> assertBindingFailure(context, "cursor-encryption-key"));

		contextRunner.withPropertyValues(
				"app.mcp.enabled=true",
				"app.mcp.cursor-encryption-key=" + VALID_KEY)
				.run(context -> assertBindingFailure(context, "enabled client"));

		contextRunner.withPropertyValues(
				"app.mcp.enabled=true",
				"app.mcp.cursor-encryption-key=" + VALID_KEY,
				"app.mcp.clients[0].id=codex",
				"app.mcp.clients[0].token-digest=" + FIRST_DIGEST,
				"app.mcp.clients[0].enabled=false")
				.run(context -> assertBindingFailure(context, "enabled client"));
	}

	@Test
	void rejectsDuplicateOrBlankClientIds() {
		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues("app.mcp.clients[0].id= ")
				.run(context -> assertBindingFailure(context, "client id"));

		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues(
						"app.mcp.clients[1].id=codex",
						"app.mcp.clients[1].token-digest=" + SECOND_DIGEST,
						"app.mcp.clients[1].enabled=false")
				.run(context -> assertBindingFailure(context, "duplicate client id"));

		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues(
						"app.mcp.clients[1].id=chatgpt",
						"app.mcp.clients[1].token-digest=" + FIRST_DIGEST,
						"app.mcp.clients[1].enabled=false")
				.run(context -> assertBindingFailure(context, "duplicate token digest"));
	}

	@Test
	void rejectsMalformedTokenDigestsAndEncryptionKeys() {
		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues("app.mcp.cursor-encryption-key=not-base64url!")
				.run(context -> assertBindingFailure(context, "cursor-encryption-key"));

		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues("app.mcp.cursor-encryption-key="
						+ Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[31]))
				.run(context -> assertBindingFailure(context, "32 bytes"));

		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues("app.mcp.clients[0].token-digest=sha256:" + "A".repeat(64))
				.run(context -> assertBindingFailure(context, "token digest"));

		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues("app.mcp.clients[0].token-digest=" + "a".repeat(64))
				.run(context -> assertBindingFailure(context, "token digest"));
	}

	@Test
	void rejectsCursorTtlOutsideOneMinuteToTwentyFourHours() {
		contextRunner.withPropertyValues("app.mcp.cursor-ttl=59s")
				.run(context -> assertBindingFailure(context, "cursor-ttl"));

		contextRunner.withPropertyValues("app.mcp.cursor-ttl=86401s")
				.run(context -> assertBindingFailure(context, "cursor-ttl"));

		contextRunner.withPropertyValues("app.mcp.cursor-ttl=1m")
				.run(context -> assertThat(context).hasNotFailed());

		contextRunner.withPropertyValues("app.mcp.cursor-ttl=24h")
				.run(context -> assertThat(context).hasNotFailed());
	}

	@ParameterizedTest
	@ValueSource(strings = { "APP_MCP_CLIENTS_0_TOKEN_DIGEST", "APP_MCP_CLIENTS_0_TOKENDIGEST" })
	void bindsIndexedEnvironmentClientCredentials(String digestVariable) {
		contextRunner.withPropertyValues(
				"app.mcp.enabled=true",
				"app.mcp.cursor-encryption-key=" + VALID_KEY)
				.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
						new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, Map.of(
								"APP_MCP_CLIENTS_0_ID", "codex",
								digestVariable, FIRST_DIGEST,
								"APP_MCP_CLIENTS_0_ENABLED", "true"))))
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context.getBean(McpServerProperties.class).clients()).containsExactly(
							new McpServerProperties.ClientCredential("codex", FIRST_DIGEST, true));
				});
	}

	@Test
	void bindsValidEnabledConfigurationWithoutRawTokenFields() {
		contextRunner.withPropertyValues(validEnabledProperties())
				.withPropertyValues(
						"app.mcp.allow-insecure-loopback=true",
						"app.mcp.cursor-ttl=30m",
						"app.mcp.allowed-origins=https://chatgpt.example.test,http://localhost:5173")
				.run(context -> {
					assertThat(context).hasNotFailed();
					McpServerProperties properties = context.getBean(McpServerProperties.class);
					assertThat(properties.enabled()).isTrue();
					assertThat(properties.allowInsecureLoopback()).isTrue();
					assertThat(properties.cursorTtl()).isEqualTo(Duration.ofMinutes(30));
					assertThat(properties.cursorEncryptionKey()).isEqualTo(VALID_KEY);
					assertThat(properties.allowedOrigins()).containsExactlyInAnyOrder(
							URI.create("https://chatgpt.example.test"), URI.create("http://localhost:5173"));
					assertThat(properties.clients()).containsExactly(
							new McpServerProperties.ClientCredential("codex", FIRST_DIGEST, true));
					assertThat(Arrays.stream(McpServerProperties.ClientCredential.class.getRecordComponents())
							.map(component -> component.getName()))
							.containsExactly("id", "tokenDigest", "enabled")
							.doesNotContain("token", "rawToken");
					assertThat(properties.toString()).doesNotContain("rawToken", FIRST_DIGEST, VALID_KEY);
				});
	}

	private static String[] validEnabledProperties() {
		return new String[] {
				"app.mcp.enabled=true",
				"app.mcp.cursor-encryption-key=" + VALID_KEY,
				"app.mcp.clients[0].id=codex",
				"app.mcp.clients[0].token-digest=" + FIRST_DIGEST,
				"app.mcp.clients[0].enabled=true"
		};
	}

	private static void assertBindingFailure(
			org.springframework.boot.test.context.assertj.AssertableApplicationContext context,
			String expectedMessage) {
		assertThat(context).hasFailed();
		assertThat(context.getStartupFailure()).rootCause().hasMessageContaining(expectedMessage);
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(McpServerProperties.class)
	static class TestConfiguration {
	}
}
