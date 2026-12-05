package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class OidcAuthenticationFailureHandlerTests {

	@ParameterizedTest
	@CsvSource({
			"invalid_id_token, protocol",
			"local_claim_validation_failed, claim-validation",
			"local_identity_linking_failed, linking",
			"local_user_provisioning_failed, provisioning",
			"local_persistence_failed, persistence",
			"attacker-controlled-error, protocol"
	})
	void logsOnlySafeStructuredCategoryAndGeneratedCorrelationId(String errorCode, String category) throws Exception {
		String sensitive = "id-token-secret client-secret complete-claims bootstrap@example.com database-password";
		OAuth2AuthenticationException failure = new OAuth2AuthenticationException(
				new OAuth2Error(errorCode, sensitive, "https://secret.example/"), sensitive,
				new IllegalStateException(sensitive));
		OidcAuthenticationFailureHandler handler = new OidcAuthenticationFailureHandler();
		try (AuthenticationLogCapture logs = new AuthenticationLogCapture()) {
			for (int attempt = 0; attempt < 2; attempt++) {
				MockHttpServletRequest request = new MockHttpServletRequest();
				request.addHeader("X-Correlation-ID", sensitive);
				MockHttpServletResponse response = new MockHttpServletResponse();
				handler.onAuthenticationFailure(request, response, failure);
				assertThat(response.getRedirectedUrl()).isEqualTo("/?loginError");
				assertThat(response.getContentAsString()).isEmpty();
				assertThat(request.getSession(false)).isNull();
			}
			assertThat(logs.events()).hasSize(2);
			java.util.Set<UUID> correlationIds = new java.util.HashSet<>();
			logs.events().forEach(event -> {
				Map<String, Object> fields = event.getKeyValuePairs().stream()
						.collect(Collectors.toMap(pair -> pair.key, pair -> pair.value));
				assertThat(fields).containsOnlyKeys("category", "correlationId").containsEntry("category", category);
				correlationIds.add(UUID.fromString(fields.get("correlationId").toString()));
				// The default console layout renders the message, even without a key/value converter.
				assertThat(event.getFormattedMessage()).contains(
						"category=" + category, "correlationId=" + fields.get("correlationId"));
				assertThat(event.getThrowableProxy()).isNull();
				assertThat(event.getFormattedMessage() + fields).doesNotContain(
						"id-token-secret", "client-secret", "complete-claims", "bootstrap@example.com",
						"database-password", "secret.example", "attacker-controlled-error");
			});
			assertThat(correlationIds).hasSize(2);
		}
	}
}
