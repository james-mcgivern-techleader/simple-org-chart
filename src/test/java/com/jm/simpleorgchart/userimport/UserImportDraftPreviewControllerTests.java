package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserImportDraftPreviewController.class)
@Import({UserImportDraftResponseFactory.class, UserImportPreviewResponseFactory.class})
class UserImportDraftPreviewControllerTests {

	private static final UUID ACTOR = id(1);
	private static final UUID DRAFT_ID = id(11);
	private static final UUID PREVIEW_ID = id(12);
	private static final String DRAFT_ETAG = "\"draft:" + DRAFT_ID + ":3\"";

	@Autowired MockMvc mockMvc;
	@MockitoBean UserImportDraftPreviewService service;

	@Test
	void createdPreviewHasExactLocationEtagStatusAndResponseBody() throws Exception {
		UserImportPreviewView view = previewView();
		String previewEtag = UserImportPreviewEtag.from(view);
		when(service.generate(ACTOR, DRAFT_ID, new UserImportDraftEtag(DRAFT_ID, 3)))
				.thenReturn(new UserImportDraftPreviewResult.Created(view));

		mockMvc.perform(post("/api/imports/users/drafts/{draftId}/previews", DRAFT_ID)
				.header("If-Match", DRAFT_ETAG).with(localLogin()).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/imports/users/previews/" + PREVIEW_ID))
				.andExpect(header().string("ETag", previewEtag))
				.andExpect(jsonPath("$.preview.id").value(PREVIEW_ID.toString()))
				.andExpect(jsonPath("$.preview.etag").doesNotExist())
				.andExpect(jsonPath("$.preview.valid").value(true))
				.andExpect(jsonPath("$.preview.capturedOrganisationRevision").value(7))
				.andExpect(jsonPath("$.preview.currentOrganisationRevision").value(8));
	}

	@Test
	void mappingRejectionReturnsTheUnchangedDraftAndDiagnosticsWithNoLocation() throws Exception {
		UserImportDraftView draft = rejectedDraftView();
		when(service.generate(ACTOR, DRAFT_ID, new UserImportDraftEtag(DRAFT_ID, 3)))
				.thenReturn(new UserImportDraftPreviewResult.MappingRejected(draft));

		mockMvc.perform(post("/api/imports/users/drafts/{draftId}/previews", DRAFT_ID)
				.header("If-Match", DRAFT_ETAG).with(localLogin()).with(csrf()))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(header().doesNotExist("Location"))
				.andExpect(header().string("ETag", DRAFT_ETAG))
				.andExpect(jsonPath("$.workflow.draft.id").value(DRAFT_ID.toString()))
				.andExpect(jsonPath("$.workflow.draft.etag").doesNotExist())
				.andExpect(jsonPath("$.workflow.draft.mappingErrors[0].code").value("MISSING_MAPPING"))
				.andExpect(jsonPath("$.workflow.draft.mappingErrors[0].phase").value("MAPPING"))
				.andExpect(jsonPath("$.workflow.draft.mappingErrors[0].field").value("FULL_NAME"));
	}

	@Test
	void oneStrongDraftIfMatchAndAnEmptyBodyAreRequired() throws Exception {
		for (String ifMatch : new String[] {
				null,
				"W/" + DRAFT_ETAG,
				DRAFT_ETAG + ", " + DRAFT_ETAG,
				"\"draft:" + DRAFT_ID + ":03\""
		}) {
			var request = post("/api/imports/users/drafts/{draftId}/previews", DRAFT_ID)
					.with(localLogin()).with(csrf());
			if (ifMatch != null) {
				request.header("If-Match", ifMatch);
			}
			mockMvc.perform(request)
					.andExpect(status().is(ifMatch == null ? 428 : 400));
		}
		mockMvc.perform(post("/api/imports/users/drafts/{draftId}/previews", DRAFT_ID)
				.header("If-Match", DRAFT_ETAG)
				.contentType(MediaType.APPLICATION_JSON).content("{}")
				.with(localLogin()).with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(service, never()).generate(any(), any(), any());
	}

	@Test
	void workflowFailuresUseExistingSafeDraftEnvelopes() throws Exception {
		when(service.generate(eq(ACTOR), eq(DRAFT_ID), any()))
				.thenThrow(ImportProtocolException.of(ImportType.USERS, ImportProtocolFailure.DRAFT_NOT_FOUND))
				.thenThrow(ImportProtocolException.of(ImportType.USERS, ImportProtocolFailure.PRECONDITION_FAILED));

		mockMvc.perform(post("/api/imports/users/drafts/{draftId}/previews", DRAFT_ID)
				.header("If-Match", DRAFT_ETAG).with(localLogin()).with(csrf()))
				.andExpect(status().isNotFound())
				.andExpect(header().doesNotExist("ETag"))
				.andExpect(jsonPath("$.code").value("IMPORT_DRAFT_NOT_FOUND"));
		mockMvc.perform(post("/api/imports/users/drafts/{draftId}/previews", DRAFT_ID)
				.header("If-Match", DRAFT_ETAG).with(localLogin()).with(csrf()))
				.andExpect(status().isPreconditionFailed())
				.andExpect(header().doesNotExist("ETag"))
				.andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
	}

	private static UserImportPreviewView previewView() {
		UserImportPreviewSettings settings = new UserImportPreviewSettings(
				FirstRow.HEADER,
				new UserImportMappings("{Name}", "{Email}", "Engineer", null, null, null, null, true),
				ExistingEmailStrategy.ERROR);
		StoredUserImportPreview preview = new StoredUserImportPreview(
				PREVIEW_ID, ACTOR, settings, source(), 7L, List.of(), List.of(), List.of(), List.of(),
				0,
				Optional.of(new UserImportProposal(
						new ProposedOrganisation(List.of(), List.of()), List.of(), List.of(), List.of(), List.of())));
		return new UserImportPreviewView(preview, 8L);
	}

	private static UserImportDraftView rejectedDraftView() {
		StoredUserImportDraft draft = new StoredUserImportDraft(
				DRAFT_ID, ACTOR, source(), UserImportDraftSettings.blank(), 3);
		UserImportIssue issue = new UserImportIssue(
				UserImportIssueCode.MISSING_MAPPING,
				UserImportIssuePhase.MAPPING,
				null,
				UserImportField.FULL_NAME,
				null,
				UserImportIssueCode.MISSING_MAPPING.message());
		return new UserImportDraftView(
				draft, new UserImportDraftMappingPreview(Map.of(), List.of(issue)));
	}

	private static ParsedImportSource source() {
		return new ParsedImportSource(
				FirstRow.HEADER, List.of("Name", "Email"), 2,
				List.of(new CsvImportRow(2, List.of("Ada", "ada@example.com"))));
	}

	private static RequestPostProcessor localLogin() {
		Instant now = Instant.parse("2026-11-01T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "draft-preview-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				ACTOR, new DefaultOidcUser(Set.of(), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}

	private static UUID id(int value) {
		return new UUID(0, value);
	}
}
