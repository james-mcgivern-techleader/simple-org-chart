package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserImportPreviewDraftController.class)
@Import(UserImportDraftResponseFactory.class)
class UserImportPreviewDraftControllerTests {

	private static final UUID ACTOR = new UUID(0, 1);
	private static final UUID PREVIEW_ID = new UUID(0, 11);
	private static final UUID DRAFT_ID = new UUID(0, 12);
	private static final String IF_MATCH = "\"preview-etag\"";

	@Autowired MockMvc mockMvc;
	@MockitoBean UserImportPreviewDraftService service;

	@Test
	void returnsCreatedDraftLocationEtagAndRetainedSettings() throws Exception {
		when(service.resume(ACTOR, PREVIEW_ID, StrongEtag.parse(IF_MATCH))).thenReturn(draft());

		mockMvc.perform(validRequest())
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.LOCATION, "/api/user-import-drafts/" + DRAFT_ID))
				.andExpect(header().string(HttpHeaders.ETAG, "\"draft:" + DRAFT_ID + ":0\""))
				.andExpect(jsonPath("$.id").value(DRAFT_ID.toString()))
				.andExpect(jsonPath("$.firstRow").value("HEADER"))
				.andExpect(jsonPath("$.settings.mappings.fullNameTemplate").value("Person: {Name}"))
				.andExpect(jsonPath("$.settings.mappings.fixedIsAdmin").value(false))
				.andExpect(jsonPath("$.settings.existingEmailStrategy").value("SKIP"))
				.andExpect(jsonPath("$.mappingSamples.FULL_NAME[0]").value("Person: Ada"));
	}

	@Test
	void requiresOneStrongIfMatchAndAnEmptyBodyBeforeCallingTheService() throws Exception {
		mockMvc.perform(request().with(csrf()))
				.andExpect(status().isPreconditionRequired())
				.andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"));
		for (String malformed : List.of("", "W/\"weak\"", "*", "\"one\", \"two\"")) {
			mockMvc.perform(request().with(csrf()).header(HttpHeaders.IF_MATCH, malformed))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
		mockMvc.perform(validRequest().content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(service, never()).resume(any(), any(), any());
	}

	@Test
	void mapsPreviewTransitionFailuresToSafeExistingEnvelopes() throws Exception {
		when(service.resume(eq(ACTOR), eq(PREVIEW_ID), any()))
				.thenThrow(new UserImportPreviewNotFoundException())
				.thenThrow(new UserImportPreviewNotRevalidatableException())
				.thenThrow(new UserImportAlreadyConfirmedException())
				.thenThrow(new UserImportConfirmationPreconditionException())
				.thenThrow(new UserImportPreviewChangedException());

		assertError(404, "USER_IMPORT_PREVIEW_NOT_FOUND");
		assertError(409, "USER_IMPORT_PREVIEW_NOT_REVALIDATABLE");
		assertError(409, "USER_IMPORT_PREVIEW_NOT_CONFIRMABLE");
		assertError(412, "USER_IMPORT_PREVIEW_PRECONDITION_FAILED");
		assertError(409, "USER_IMPORT_PREVIEW_CHANGED");
	}

	private void assertError(int statusCode, String code) throws Exception {
		mockMvc.perform(validRequest())
				.andExpect(status().is(statusCode))
				.andExpect(jsonPath("$.code").value(code))
				.andExpect(jsonPath("$.path").value(
						"/api/user-import-previews/" + PREVIEW_ID + "/drafts"));
	}

	private static UserImportDraftView draft() {
		ParsedImportSource source = new ParsedImportSource(
				FirstRow.HEADER, List.of("Name"), 1,
				List.of(new CsvImportRow(2, List.of("Ada"))));
		UserImportDraftSettings settings = new UserImportDraftSettings(
				new UserImportMappings("Person: {Name}", null, null, null, null, null, null, false),
				ExistingEmailStrategy.SKIP);
		StoredUserImportDraft draft = new StoredUserImportDraft(DRAFT_ID, ACTOR, source, settings, 0);
		return new UserImportDraftView(
				draft, new UserImportDraftMappingPreviewer().preview(source, settings));
	}

	private static MockHttpServletRequestBuilder validRequest() {
		return request().with(csrf()).header(HttpHeaders.IF_MATCH, IF_MATCH);
	}

	private static MockHttpServletRequestBuilder request() {
		return post("/api/user-import-previews/{previewId}/drafts", PREVIEW_ID).with(localLogin());
	}

	private static RequestPostProcessor localLogin() {
		Instant now = Instant.parse("2026-11-01T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("sub", "draft-admin"));
		LocalOidcUser principal = new LocalOidcUser(ACTOR, new DefaultOidcUser(Set.of(), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
