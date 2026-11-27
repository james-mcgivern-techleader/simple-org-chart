package com.jm.simpleorgchart.userimport;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserImportPreviewController.class)
@Import(UserImportPreviewResponseFactory.class)
class UserImportPreviewControllerTests {

	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID PREVIEW_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID REVALIDATED_ID = UUID.fromString("00000000-0000-0000-0000-000000000012");

	@Autowired MockMvc mockMvc;
	@MockitoBean UserImportPreviewService service;
	@MockitoBean UserImportConfirmationService confirmationService;

	@Test
	void directPreviewCreationIsNotMapped() throws Exception {
		mockMvc.perform(post("/api/imports/users/previews").with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isNotFound());
	}

	@Test
	void revalidationCreatesAReplacementWithoutARevalidatableFlag() throws Exception {
		when(service.revalidate(eq(ACTOR_ID), eq(PREVIEW_ID), any(StrongEtag.class)))
				.thenReturn(view(REVALIDATED_ID, false, 9, 9));

		mockMvc.perform(post("/api/imports/users/previews/{previewId}/revalidations", PREVIEW_ID)
				.header("If-Match", "\"current\"").with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/imports/users/previews/" + REVALIDATED_ID))
				.andExpect(header().exists("ETag"))
				.andExpect(jsonPath("$.preview.id").value(REVALIDATED_ID.toString()))
				.andExpect(jsonPath("$.preview.valid").value(false))
				.andExpect(jsonPath("$.preview." + "revalid" + "atable").doesNotExist());
	}

	@Test
	void getsTheCurrentRepresentationAndUsesConditionalRequestMatching() throws Exception {
		UserImportPreviewView view = view(PREVIEW_ID, true, 7, 8);
		when(service.get(ACTOR_ID, PREVIEW_ID)).thenReturn(view);
		String etag = new UserImportPreviewResponseFactory().create(view).etag();

		mockMvc.perform(get("/api/imports/users/previews/{previewId}", PREVIEW_ID).with(localLogin(ACTOR_ID)))
				.andExpect(status().isOk())
				.andExpect(header().string("ETag", etag))
				.andExpect(jsonPath("$.preview.stale").value(true))
				.andExpect(jsonPath("$.preview.confirmable").value(false))
				.andExpect(jsonPath("$.preview." + "revalid" + "atable").doesNotExist());
		mockMvc.perform(get("/api/imports/users/previews/{previewId}", PREVIEW_ID)
				.with(localLogin(ACTOR_ID)).header("If-None-Match", "\"other\", " + etag))
				.andExpect(status().isNotModified())
				.andExpect(header().string("ETag", etag))
				.andExpect(content().string(""));
	}

	@Test
	void mapsPreviewWorkflowFailuresToSafeEnvelopes() throws Exception {
		when(service.get(ACTOR_ID, PREVIEW_ID)).thenThrow(failure(ImportProtocolFailure.PREVIEW_NOT_FOUND));
		when(service.revalidate(eq(ACTOR_ID), eq(PREVIEW_ID), any(StrongEtag.class)))
				.thenThrow(failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE))
				.thenThrow(failure(ImportProtocolFailure.PRECONDITION_FAILED));

		mockMvc.perform(get("/api/imports/users/previews/{previewId}", PREVIEW_ID).with(localLogin(ACTOR_ID)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_FOUND"));
		mockMvc.perform(post("/api/imports/users/previews/{previewId}/revalidations", PREVIEW_ID)
				.header("If-Match", "\"current\"").with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_CONFIRMABLE"));
		mockMvc.perform(post("/api/imports/users/previews/{previewId}/revalidations", PREVIEW_ID)
				.header("If-Match", "\"current\"").with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isPreconditionFailed())
				.andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.USERS, failure);
	}

	private static UserImportPreviewView view(UUID id, boolean valid, long captured, long current) {
		UserImportPreviewSettings settings = new UserImportPreviewSettings(
				FirstRow.HEADER,
				new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, "Admin"),
				ExistingEmailStrategy.REPLACE);
		ParsedImportSource source = new ParsedImportSource(FirstRow.HEADER, List.of("Name"), 1, List.of());
		Optional<UserImportProposal> proposal = valid
				? Optional.of(new UserImportProposal(new ProposedOrganisation(List.of(), List.of()),
						List.of(), List.of(), List.of(), List.of()))
				: Optional.empty();
		List<UserImportIssue> issues = valid ? List.of() : List.of(new UserImportIssue(
				UserImportIssueCode.EMPTY_FILE, UserImportIssuePhase.FILE, null, null, null,
				UserImportIssueCode.EMPTY_FILE.message()));
		return new UserImportPreviewView(new StoredUserImportPreview(
				id, ACTOR_ID, settings, source, captured, List.of(), issues,
				List.of(), List.of(), 0, proposal), current);
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-29T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "preview-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				userId, new DefaultOidcUser(Set.of(), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
