package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
	void createsAResourceWithLocationEtagAndNoMultipartMetadataEcho() throws Exception {
		when(service.create(eq(ACTOR_ID), any(), any())).thenReturn(view(PREVIEW_ID, true, 7L, 7L));

		mockMvc.perform(validCreate().with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/user-import-previews/" + PREVIEW_ID))
				.andExpect(header().string("ETag", org.hamcrest.Matchers.startsWith("\"")))
				.andExpect(jsonPath("$.id").value(PREVIEW_ID.toString()))
				.andExpect(jsonPath("$.etag").value(org.hamcrest.Matchers.startsWith("\"")))
				.andExpect(jsonPath("$.firstRow").value("HEADER"))
				.andExpect(jsonPath("$.existingEmailStrategy").value("REPLACE"))
				.andExpect(jsonPath("$.filename").doesNotExist())
				.andExpect(jsonPath("$.contentType").doesNotExist())
				.andExpect(jsonPath("$.mappings.isAdminColumn").value("Admin"))
				.andExpect(jsonPath("$.mappings.fixedIsAdmin").isEmpty());

		ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class);
		ArgumentCaptor<UserImportPreviewSettings> settings = ArgumentCaptor.forClass(UserImportPreviewSettings.class);
		verify(service).create(eq(ACTOR_ID), bytes.capture(), settings.capture());
		assertThat(bytes.getValue()).isEqualTo("Name,Email\nAda,ada@example.com\n".getBytes(StandardCharsets.UTF_8));
		assertThat(settings.getValue().firstRow()).isEqualTo(FirstRow.HEADER);
		assertThat(settings.getValue().existingEmailStrategy()).isEqualTo(ExistingEmailStrategy.REPLACE);
		assertThat(settings.getValue().mappings().emailTemplate()).isEqualTo("{Email}");
		assertThat(settings.getValue().mappings().fixedIsAdmin()).isNull();
	}

	@Test
	void acceptsFixedFalseSettingsAndEchoesTheSelectedMode() throws Exception {
		UserImportMappings fixedMappings = new UserImportMappings(
				"{Name}", "{Email}", "{Job}", null, null, null, null, false);
		when(service.create(eq(ACTOR_ID), any(), any()))
				.thenReturn(view(PREVIEW_ID, true, 7L, 7L, fixedMappings));
		MockMultipartFile fixedSettings = new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE, ("""
				{"firstRow":"HEADER","mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
				"jobRoleNameTemplate":"{Job}","managerEmailTemplate":null,"teamNameTemplate":null,
				"supplierNameTemplate":null,"isAdminColumn":null,"fixedIsAdmin":false},"existingEmailStrategy":"REPLACE"}
				""").getBytes(StandardCharsets.UTF_8));

		mockMvc.perform(multipart("/api/user-import-previews").file(file()).file(fixedSettings)
				.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.mappings.isAdminColumn").isEmpty())
				.andExpect(jsonPath("$.mappings.fixedIsAdmin").value(false));

		ArgumentCaptor<UserImportPreviewSettings> settings = ArgumentCaptor.forClass(UserImportPreviewSettings.class);
		verify(service).create(eq(ACTOR_ID), any(), settings.capture());
		assertThat(settings.getValue().mappings().fixedIsAdmin()).isFalse();
	}

	@Test
	void invalidEvaluationStillCreatesAResourceAndRevalidationCreatesAReplacement() throws Exception {
		when(service.create(eq(ACTOR_ID), any(), any())).thenReturn(view(PREVIEW_ID, false, null, null));
		when(service.revalidate(ACTOR_ID, PREVIEW_ID)).thenReturn(view(REVALIDATED_ID, false, 9L, 9L));

		mockMvc.perform(validCreate().with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false));
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/user-import-previews/{previewId}/revalidations", PREVIEW_ID)
				.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/user-import-previews/" + REVALIDATED_ID))
				.andExpect(header().exists("ETag"))
				.andExpect(jsonPath("$.id").value(REVALIDATED_ID.toString()))
				.andExpect(jsonPath("$.valid").value(false));
	}

	@Test
	void getsTheCurrentRepresentationAndUsesSpringConditionalRequestMatching() throws Exception {
		UserImportPreviewView view = view(PREVIEW_ID, true, 7L, 8L);
		when(service.get(ACTOR_ID, PREVIEW_ID)).thenReturn(view);
		String etag = new UserImportPreviewResponseFactory().create(view).etag();

		mockMvc.perform(get("/api/user-import-previews/{previewId}", PREVIEW_ID).with(localLogin(ACTOR_ID)))
				.andExpect(status().isOk())
				.andExpect(header().string("ETag", etag))
				.andExpect(jsonPath("$.stale").value(true))
				.andExpect(jsonPath("$.confirmable").value(false));
		mockMvc.perform(get("/api/user-import-previews/{previewId}", PREVIEW_ID)
				.with(localLogin(ACTOR_ID)).header("If-None-Match", "\"other\", " + etag))
				.andExpect(status().isNotModified())
				.andExpect(header().string("ETag", etag))
				.andExpect(content().string(""));
	}

	@Test
	void rejectsMissingDuplicateAndUnexpectedMultipartPartsBeforeCallingTheService() throws Exception {
		MockMultipartFile file = file();
		MockMultipartFile settings = settings();

		mockMvc.perform(multipart("/api/user-import-previews").file(file)
				.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(multipart("/api/user-import-previews").file(file).file(settings).file(settings)
				.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(multipart("/api/user-import-previews").file(file).file(settings)
				.file(new MockMultipartFile("extra", "value".getBytes(StandardCharsets.UTF_8)))
				.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verify(service, never()).create(any(), any(), any());
	}

	@Test
	void rejectsSettingsWithMissingOrIncorrectContentTypeUsingInvalidRequestEnvelope() throws Exception {
		for (String contentType : new String[] {MediaType.TEXT_PLAIN_VALUE, null}) {
			mockMvc.perform(multipart("/api/user-import-previews").file(file()).file(settings(contentType))
					.with(localLogin(ACTOR_ID)).with(csrf()))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.status").value(400))
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
					.andExpect(jsonPath("$.message", not(blankOrNullString())))
					.andExpect(jsonPath("$.path").value("/api/user-import-previews"));
		}

		verify(service, never()).create(any(), any(), any());
	}

	@Test
	void mapsPreviewWorkflowFailuresToFixedSafeEnvelopes() throws Exception {
		when(service.get(ACTOR_ID, PREVIEW_ID)).thenThrow(new UserImportPreviewNotFoundException());
		when(service.revalidate(ACTOR_ID, PREVIEW_ID))
				.thenThrow(new UserImportPreviewNotRevalidatableException())
				.thenThrow(new UserImportPreviewChangedException());

		mockMvc.perform(get("/api/user-import-previews/{previewId}", PREVIEW_ID).with(localLogin(ACTOR_ID)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"));
		MockHttpServletRequestBuilder revalidate = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/user-import-previews/{previewId}/revalidations", PREVIEW_ID);
		mockMvc.perform(revalidate.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_REVALIDATABLE"));
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/user-import-previews/{previewId}/revalidations", PREVIEW_ID)
				.with(localLogin(ACTOR_ID)).with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_CHANGED"));
	}

	private static org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder validCreate() {
		return multipart("/api/user-import-previews").file(file()).file(settings());
	}

	private static MockMultipartFile file() {
		return new MockMultipartFile("file", "secret.csv", "text/csv",
				"Name,Email\nAda,ada@example.com\n".getBytes(StandardCharsets.UTF_8));
	}

	private static MockMultipartFile settings() {
		return settings(MediaType.APPLICATION_JSON_VALUE);
	}

	private static MockMultipartFile settings(String contentType) {
		return new MockMultipartFile("settings", "", contentType, ("""
				{"firstRow":"HEADER","mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
				"jobRoleNameTemplate":"{Job}","managerEmailTemplate":null,"teamNameTemplate":null,
				"supplierNameTemplate":null,"isAdminColumn":"Admin"},"existingEmailStrategy":"REPLACE"}
				""").getBytes(StandardCharsets.UTF_8));
	}

	private static UserImportPreviewView view(UUID id, boolean valid, Long captured, Long current) {
		return view(id, valid, captured, current,
				new UserImportMappings("{Name}", "{Email}", "{Job}", null, null, null, "Admin"));
	}

	private static UserImportPreviewView view(UUID id, boolean valid, Long captured, Long current,
			UserImportMappings mappings) {
		UserImportPreviewSettings settings = new UserImportPreviewSettings(FirstRow.HEADER,
				mappings,
				ExistingEmailStrategy.REPLACE);
		ParsedImportSource source = captured == null ? null
				: new ParsedImportSource(FirstRow.HEADER, List.of("Name"), 1, List.of());
		Optional<UserImportProposal> proposal = valid
				? Optional.of(new UserImportProposal(new ProposedOrganisation(List.of(), List.of()),
						List.of(), List.of(), List.of(), List.of()))
				: Optional.empty();
		List<UserImportIssue> issues = valid ? List.of() : List.of(new UserImportIssue(
				UserImportIssueCode.EMPTY_FILE, UserImportIssuePhase.FILE, null, null, null,
				UserImportIssueCode.EMPTY_FILE.message()));
		return new UserImportPreviewView(new StoredUserImportPreview(id, ACTOR_ID, settings,
				source, captured, List.of(), issues, List.of(), List.of(),
				0, proposal), current);
	}

	private static LocalOidcUser principal(UUID userId) {
		Instant now = Instant.parse("2026-10-29T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "preview-admin"));
		return new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), token));
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		LocalOidcUser principal = principal(userId);
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
