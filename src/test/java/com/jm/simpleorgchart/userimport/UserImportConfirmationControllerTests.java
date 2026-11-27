package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserImportPreviewController.class)
@Import(UserImportPreviewResponseFactory.class)
class UserImportConfirmationControllerTests {

	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID PREVIEW_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final String IDEMPOTENCY_KEY = "00000000-0000-0000-0000-000000000021";
	private static final String IF_MATCH = "\"preview-etag\"";
	private static final UserImportConfirmationResult RESULT =
			new UserImportConfirmationResult(PREVIEW_ID, 12, 4, 2, 1, 43);

	@Autowired MockMvc mockMvc;
	@MockitoBean UserImportPreviewService previewService;
	@MockitoBean UserImportConfirmationService confirmationService;

	@Test
	void initialConfirmationAndReplayReturnIdenticalExactJsonAndPassParsedValues() throws Exception {
		when(confirmationService.confirm(
				ACTOR_ID,
				PREVIEW_ID,
				new ImportIdempotencyKey(UUID.fromString(IDEMPOTENCY_KEY)),
				StrongEtag.parse(IF_MATCH)))
				.thenReturn(RESULT);

		MvcResult initial = mockMvc.perform(validConfirmation())
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$").isMap())
				.andExpect(jsonPath("$.*").value(hasSize(6)))
				.andExpect(jsonPath("$.previewId").value(PREVIEW_ID.toString()))
				.andExpect(jsonPath("$.createdUsers").value(12))
				.andExpect(jsonPath("$.updatedUsers").value(4))
				.andExpect(jsonPath("$.createdJobRoles").value(2))
				.andExpect(jsonPath("$.createdTeams").value(1))
				.andExpect(jsonPath("$.organisationRevision").value(43))
				.andExpect(jsonPath("$.applied").doesNotExist())
				.andExpect(jsonPath("$.replayed").doesNotExist())
				.andReturn();
		MvcResult replay = mockMvc.perform(validConfirmation())
				.andExpect(status().isOk())
				.andReturn();

		assertThat(replay.getResponse().getContentAsString())
				.isEqualTo(initial.getResponse().getContentAsString());
		verify(confirmationService, org.mockito.Mockito.times(2)).confirm(
				ACTOR_ID,
				PREVIEW_ID,
				new ImportIdempotencyKey(UUID.fromString(IDEMPOTENCY_KEY)),
				StrongEtag.parse(IF_MATCH));
	}

	@Test
	void missingIfMatchUsesDedicatedPreconditionRequiredEnvelopeWithoutCallingTheService() throws Exception {
		mockMvc.perform(confirmation(PREVIEW_ID.toString()).header("Idempotency-Key", IDEMPOTENCY_KEY))
				.andExpect(status().isPreconditionRequired())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(428))
				.andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value(
						"/api/user-import-previews/" + PREVIEW_ID + "/confirmation"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "not-a-uuid", "00000000-0000-0000-0000-00000000002A", "1-1-1-1-1"})
	void missingBlankMalformedAndNoncanonicalIdempotencyKeysAreInvalidWithoutServiceInvocation(String key)
			throws Exception {
		MockHttpServletRequestBuilder request = confirmation(PREVIEW_ID.toString()).header("If-Match", IF_MATCH);
		if (!key.isEmpty()) {
			request.header("Idempotency-Key", key);
		}

		mockMvc.perform(request)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "W/\"preview-etag\"", "*", "\"one\", \"two\"", "\"unterminated", "\"bad value\""})
	void blankWeakWildcardListAndMalformedIfMatchValuesAreInvalidWithoutServiceInvocation(String ifMatch)
			throws Exception {
		mockMvc.perform(confirmation(PREVIEW_ID.toString())
				.header("Idempotency-Key", IDEMPOTENCY_KEY)
				.header("If-Match", ifMatch))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@Test
	void repeatedIfMatchOrIdempotencyKeyHeadersAreInvalidWithoutServiceInvocation() throws Exception {
		mockMvc.perform(confirmation(PREVIEW_ID.toString())
				.header("Idempotency-Key", IDEMPOTENCY_KEY)
				.header("If-Match", IF_MATCH, "\"second-etag\""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(confirmation(PREVIEW_ID.toString())
				.header("Idempotency-Key", IDEMPOTENCY_KEY, "00000000-0000-0000-0000-000000000022")
				.header("If-Match", IF_MATCH))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@ParameterizedTest
	@ValueSource(strings = {"not-a-uuid", "1-1-1-1-1", "00000000-0000-0000-0000-00000000001A"})
	void malformedAndNoncanonicalPreviewIdsAreInvalidWithoutServiceInvocation(String previewId) throws Exception {
		mockMvc.perform(confirmation(previewId)
				.header("Idempotency-Key", IDEMPOTENCY_KEY)
				.header("If-Match", IF_MATCH))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@ParameterizedTest
	@ValueSource(strings = {" ", "{}", "unexpected"})
	void anyNonemptyBodyIsInvalidRegardlessOfContentType(String body) throws Exception {
		MediaType contentType = body.equals("{}") ? MediaType.APPLICATION_JSON : MediaType.TEXT_PLAIN;

		mockMvc.perform(validConfirmation().contentType(contentType).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(confirmationService, never()).confirm(any(), any(), any(), any());
	}

	@Test
	void mapsEveryConfirmationWorkflowFailureToItsFixedSafeEnvelope() throws Exception {
		when(confirmationService.confirm(any(), any(), any(), any()))
				.thenThrow(com.jm.simpleorgchart.importworkflow.ImportProtocolException.of(
						com.jm.simpleorgchart.importworkflow.ImportType.USERS,
						com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PREVIEW_NOT_FOUND))
				.thenThrow(com.jm.simpleorgchart.importworkflow.ImportProtocolException.of(
						com.jm.simpleorgchart.importworkflow.ImportType.USERS,
						com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE))
				.thenThrow(com.jm.simpleorgchart.importworkflow.ImportProtocolException.of(
						com.jm.simpleorgchart.importworkflow.ImportType.USERS,
						com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE))
				.thenThrow(com.jm.simpleorgchart.importworkflow.ImportProtocolException.of(
						com.jm.simpleorgchart.importworkflow.ImportType.USERS,
						com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.IDEMPOTENCY_KEY_REUSED))
				.thenThrow(com.jm.simpleorgchart.importworkflow.ImportProtocolException.of(
						com.jm.simpleorgchart.importworkflow.ImportType.USERS,
						com.jm.simpleorgchart.importworkflow.ImportProtocolFailure.PRECONDITION_FAILED));

		assertError(404, "USER_IMPORT_PREVIEW_NOT_FOUND");
		assertError(409, "USER_IMPORT_PREVIEW_NOT_CONFIRMABLE");
		assertError(409, "USER_IMPORT_PREVIEW_NOT_CONFIRMABLE");
		assertError(409, "IDEMPOTENCY_KEY_REUSED");
		assertError(412, "USER_IMPORT_PREVIEW_PRECONDITION_FAILED");
	}

	private void assertError(int statusCode, String code) throws Exception {
		mockMvc.perform(validConfirmation())
				.andExpect(status().is(statusCode))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(statusCode))
				.andExpect(jsonPath("$.code").value(code))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value(
						"/api/user-import-previews/" + PREVIEW_ID + "/confirmation"));
	}

	private static MockHttpServletRequestBuilder validConfirmation() {
		return confirmation(PREVIEW_ID.toString())
				.header("Idempotency-Key", IDEMPOTENCY_KEY)
				.header("If-Match", IF_MATCH);
	}

	private static MockHttpServletRequestBuilder confirmation(String previewId) {
		return post("/api/user-import-previews/{previewId}/confirmation", previewId)
				.with(localLogin(ACTOR_ID))
				.with(csrf().asHeader());
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-29T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "confirmation-admin"));
		LocalOidcUser principal = new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
