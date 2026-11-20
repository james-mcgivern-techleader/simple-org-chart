package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class McpCredentialRegistryTests {

	static final String ABC_DIGEST = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
	static final String TEST_DIGEST = "sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08";

	@Test
	void matchesExactUtf8Sha256AndExposesOnlyStableClientIdentity() {
		McpCredentialRegistry registry = registry(true);
		assertThat(registry.authenticate("abc")).contains(new McpClientPrincipal("codex"));
		assertThat(registry.authenticate("test")).contains(new McpClientPrincipal("other-client"));
		assertThat(registry.authenticate("abc").orElseThrow().toString())
				.isEqualTo("McpClientPrincipal[clientId=codex]")
				.doesNotContain(ABC_DIGEST, "abc");
		assertThat(registry.authenticate("ABC")).isEmpty();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "abc ", " abc", "a bc", "abc\n", "a\tb", "a,b", "a:b", "a=b", "é", "unknown", "Bearer abc" })
	void rejectsMissingMalformedAndUnknownTokens(String token) {
		assertThat(registry(true).authenticate(token)).isEmpty();
	}

	@Test
	void disablingPreviouslyEnabledCredentialRevokesIt() {
		assertThat(registry(true).authenticate("test")).contains(new McpClientPrincipal("other-client"));
		assertThat(registry(false).authenticate("test")).isEmpty();
		assertThat(registry(false).authenticate("abc")).contains(new McpClientPrincipal("codex"));
	}

	private static McpCredentialRegistry registry(boolean otherEnabled) {
		return new McpCredentialRegistry(new McpServerProperties(true, false, Duration.ofMinutes(15),
				"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", Set.of(), List.of(
						new McpServerProperties.ClientCredential("codex", ABC_DIGEST, true),
						new McpServerProperties.ClientCredential("other-client", TEST_DIGEST, otherEnabled))));
	}
}
