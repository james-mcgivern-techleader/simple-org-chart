package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.*;
import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest({OrganisationImportDraftController.class, OrganisationImportWorkflowController.class})
@Import({OrganisationImportDraftService.class, OrganisationImportWorkflowSession.class, OrganisationImportDraftResponseFactory.class, OrganisationImportPreviewService.class, OrganisationImportPreviewResponseFactory.class})
class OrganisationImportDraftControllerTests {
	static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
	static final String JSON = OrganisationImportDraftServiceTests.JSON;
	static final String SETTINGS = "{\"existingEmailStrategy\":\"ERROR\"}";
	static final String RESOLUTIONS = "{\"existingEmailStrategy\":\"SKIP\",\"teamColourDecisions\":[]}";
	@Autowired MockMvc mvc;
	@MockitoBean OrganisationDataSnapshotReader reader;

	@BeforeEach void snapshot() { when(reader.read()).thenReturn(OrganisationImportDraftServiceTests.snapshot()); }

	@Test void returnsOnlyDraftRepresentationAndResumesItWithConditionalGet() throws Exception {
		var session = new MockHttpSession();
		mvc.perform(get("/api/imports/organisation/workflow").session(session).with(login(ACTOR)))
				.andExpect(status().isOk()).andExpect(content().json("{\"kind\":\"empty\"}", true));
		var created = create(session);
		var location = created.getResponse().getHeader("Location");
		var etag = created.getResponse().getHeader("ETag");
		assertThat(location).startsWith("/api/imports/organisation/drafts/");
		assertThat(created.getResponse().getContentAsString()).doesNotContain("actorId", "document", "snapshot", "private-file");
		mvc.perform(get(location).session(session).with(login(ACTOR)).header("If-None-Match", etag))
				.andExpect(status().isNotModified()).andExpect(content().string(""));
		mvc.perform(get(location).session(session).with(login(ACTOR)).header("If-None-Match", "\"other\""))
				.andExpect(status().isOk()).andExpect(header().string("ETag", etag));
		mvc.perform(get("/api/imports/organisation/workflow").session(session).with(login(ACTOR)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("draft"))
				.andExpect(header().string("ETag", etag))
				.andExpect(jsonPath("$.draft.etag").doesNotExist());
	}

	@Test void requiresCurrentValidatorAndReturnsChangedValidator() throws Exception {
		var session = new MockHttpSession(); var created = create(session);
		var location = created.getResponse().getHeader("Location"); var etag = created.getResponse().getHeader("ETag");
		mvc.perform(update(session, location, RESOLUTIONS)).andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"));
		mvc.perform(update(session, location, RESOLUTIONS).header("If-Match", "\"other\""))
				.andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"))
				.andExpect(jsonPath("$.path").value("/api/imports/organisation/drafts/{draftId}"));
		var saved = mvc.perform(update(session, location, RESOLUTIONS).header("If-Match", etag))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.existingEmailStrategy").value("SKIP")).andReturn();
		assertThat(saved.getResponse().getHeader("ETag")).isNotEqualTo(etag);
		mvc.perform(update(session, location, RESOLUTIONS).header("If-Match", etag)).andExpect(status().isPreconditionFailed());
	}

	@ParameterizedTest @ValueSource(strings = {"", " ", "*", "W/\"one\"", "\"one\", \"two\"", "\"bad value\"", "private-value"})
	void rejectsInvalidValidatorsWithoutEchoingValues(String etag) throws Exception {
		var session = new MockHttpSession(); var created = create(session);
		var response = mvc.perform(update(session, created.getResponse().getHeader("Location"), RESOLUTIONS).header("If-Match", etag))
				.andExpect(status().isBadRequest()).andReturn().getResponse();
		assertThat(response.getContentAsString()).doesNotContain("private-value");
	}

	@Test void rejectsRepeatedIfMatchHeaderLines() throws Exception {
		var session = new MockHttpSession(); var created = create(session);
		mvc.perform(update(session, created.getResponse().getHeader("Location"), RESOLUTIONS)
				.header("If-Match", created.getResponse().getHeader("ETag"), created.getResponse().getHeader("ETag")))
				.andExpect(status().isBadRequest());
	}

	@Test void rejectsUnknownDuplicateAndDriftedChoicesAndAcceptsExactTuple() throws Exception {
		var session = new MockHttpSession(); var created = create(session);
		var location = created.getResponse().getHeader("Location"); var etag = created.getResponse().getHeader("ETag");
		String decision = """
				{"teamName":"Engineering","currentColour":"#2563eb","importedColour":"#4f46e5","resolution":"KEEP_CURRENT"}
				""";
		for (String decisions : List.of(decision + "," + decision, decision.replace("Engineering", "Unknown"),
				decision.replace("#2563eb", "#000000"), decision.replace("#4f46e5", "#000000"))) {
			mvc.perform(update(session, location, RESOLUTIONS.replace("[]", "[" + decisions + "]")).header("If-Match", etag))
					.andExpect(status().isBadRequest());
		}
		mvc.perform(update(session, location, RESOLUTIONS.replace("[]", "[" + decision + "]")).header("If-Match", etag))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.resolutionsComplete").value(true))
				.andExpect(jsonPath("$.draft.teamColourDecisions[0].resolution").value("KEEP_CURRENT"))
				.andExpect(jsonPath("$.draft.teamColourDecisions[0].currentColour").value("#2563eb"));
	}

	@Test void fatalUploadPreservesUsableDraftAndSemanticInvalidityReplacesIt() throws Exception {
		var session = new MockHttpSession(); var created = create(session); var location = created.getResponse().getHeader("Location");
		mvc.perform(upload(session, "{" , SETTINGS)).andExpect(status().isUnprocessableContent())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(422))
				.andExpect(jsonPath("$.code").value("IMPORT_DRAFT_INVALID"))
				.andExpect(jsonPath("$.message").value("Organisation import draft is invalid"))
				.andExpect(jsonPath("$.path").value("/api/imports/organisation/drafts"))
				.andExpect(jsonPath("$.issues[0].code").value("MALFORMED_JSON"))
				.andExpect(jsonPath("$.issues[0].location").isEmpty())
				.andExpect(jsonPath("$.issues[0].message").value("Organisation JSON is malformed"));
		mvc.perform(get(location).session(session).with(login(ACTOR))).andExpect(status().isOk());
		mvc.perform(upload(session, JSON.replace("Engineering", ""), SETTINGS)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.draft.issues[0].code").value("BLANK_VALUE"));
		mvc.perform(get(location).session(session).with(login(ACTOR))).andExpect(status().isNotFound());
	}

	@Test void missingForeignAndSupersededIdsAreIndistinguishable() throws Exception {
		var session = new MockHttpSession(); var created = create(session); var location = created.getResponse().getHeader("Location");
		for (var request : List.of(get(location).session(new MockHttpSession()).with(login(ACTOR)),
				get(location).session(session).with(login(UUID.randomUUID())),
				get("/api/imports/organisation/drafts/00000000-0000-0000-0000-000000000099").session(session).with(login(ACTOR)))) {
			mvc.perform(request).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IMPORT_DRAFT_NOT_FOUND"))
					.andExpect(jsonPath("$.path").value("/api/imports/organisation/drafts/{draftId}"));
		}
		mvc.perform(get("/api/imports/organisation/workflow").session(session).with(login(UUID.randomUUID())))
				.andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("empty"));
		create(session);
		mvc.perform(get(location).session(session).with(login(ACTOR))).andExpect(status().isNotFound());
	}

	@ParameterizedTest @ValueSource(strings = {"1-1-1-1-1", "NOT-A-UUID", "00000000-0000-0000-0000-00000000000A", "private@example.com"})
	void requiresCanonicalUuidPaths(String id) throws Exception {
		var result = mvc.perform(get("/api/imports/organisation/drafts/" + id).with(login(ACTOR)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.path").value("/api/imports/organisation/drafts/{draftId}")).andReturn();
		assertThat(result.getResponse().getContentAsString()).doesNotContain(id);
		var invalidBody = mvc.perform(update(new MockHttpSession(), "/api/imports/organisation/drafts/" + id, "{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.path").value("/api/imports/organisation/drafts/{draftId}")).andReturn();
		assertThat(invalidBody.getResponse().getContentAsString()).doesNotContain(id);
		var missingEtag = mvc.perform(update(new MockHttpSession(), "/api/imports/organisation/drafts/" + id, RESOLUTIONS))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.path").value("/api/imports/organisation/drafts/{draftId}")).andReturn();
		assertThat(missingEtag.getResponse().getContentAsString()).doesNotContain(id);
	}

	@Test void rejectedUploadsNeverReflectArbitraryPropertyNames() throws Exception {
		String secret = "private@example.com";
		var cases = List.of(
				Map.entry("{\"private@example.com\":1}", ""),
				Map.entry(JSON.replace("\"colour\":", "\"private@example.com\":1,\"colour\":"), "/teams/0"),
				Map.entry("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[{\"private@example.com\":1}],\"positions\":[],\"people\":[]}", "/jobRoles/0"),
				Map.entry("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[],\"people\":[{\"private@example.com\":1}]}", "/people/0"),
				Map.entry("{\"private@example.com\":1,\"private@example.com\":2}", ""),
				Map.entry("{\"private@example.com\":{\"nested\":", ""),
				Map.entry("{\"orgVersion\":1,\"teams\":[{\"private@example.com\":{\"nested\":", "/teams/0"));
		for (var entry : cases) {
			var response = mvc.perform(upload(new MockHttpSession(), entry.getKey(), SETTINGS))
					.andExpect(status().isUnprocessableContent())
					.andExpect(jsonPath("$.issues[0].location").value(entry.getValue())).andReturn().getResponse();
			assertThat(response.getContentAsString()).doesNotContain(secret, "nested");
		}
	}

	@Test void safeSchemaLocationsRemainUsefulInPublicErrors() throws Exception {
		var cases = List.of(
				Map.entry("{\"orgVersion\":1,\"orgVersion\":1}", "/orgVersion"),
				Map.entry(JSON.replace("\"#4f46e5\"", "42"), "/teams/0/colour"),
				Map.entry("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[],\"people\":[{\"email\":42}]}", "/people/0/email"));
		for (var entry : cases) {
			mvc.perform(upload(new MockHttpSession(), entry.getKey(), SETTINGS))
					.andExpect(status().isUnprocessableContent())
					.andExpect(jsonPath("$.issues[0].location").value(entry.getValue()));
		}
	}

	@Test void requiresExactlyOneFileAndJsonSettingsPart() throws Exception {
		var file = file(JSON); var settings = settings(SETTINGS);
		var extra = new MockPart("extra", "private-value".getBytes(StandardCharsets.UTF_8));
		for (var request : List.of(multipart("/api/imports/organisation/drafts").file(file),
				multipart("/api/imports/organisation/drafts").file(settings),
				multipart("/api/imports/organisation/drafts").file(file).file(file).file(settings),
				multipart("/api/imports/organisation/drafts").file(file).file(settings).file(settings),
				multipart("/api/imports/organisation/drafts").file(file).file(settings).part(extra),
				multipart("/api/imports/organisation/drafts").file(file).file(settings).file(new MockMultipartFile("extra", new byte[]{1})),
				multipart("/api/imports/organisation/drafts").file(file).file(new MockMultipartFile("settings", "", "text/plain", SETTINGS.getBytes(StandardCharsets.UTF_8))))) {
			mvc.perform(request.with(login(ACTOR)).with(csrf())).andExpect(status().isBadRequest());
		}
	}

	@ParameterizedTest @ValueSource(strings = {"{}", "{", "{\"existingEmailStrategy\":null}", "{\"existingEmailStrategy\":\"PRIVATE\"}"})
	void rejectsInvalidSettings(String settings) throws Exception {
		var result = mvc.perform(upload(new MockHttpSession(), JSON, settings)).andExpect(status().isBadRequest()).andReturn();
		assertThat(result.getResponse().getContentAsString()).doesNotContain("PRIVATE");
	}

	@Test void appliesFiveMillionByteBoundaryRegardlessOfMimeType() throws Exception {
		var session = new MockHttpSession();
		String exact = JSON + " ".repeat(5_000_000 - JSON.getBytes(StandardCharsets.UTF_8).length);
		var created = mvc.perform(upload(session, exact, SETTINGS)).andExpect(status().isCreated()).andReturn();
		mvc.perform(upload(session, exact + " ", SETTINGS)).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.issues[0].code").value("FILE_TOO_LARGE"));
		mvc.perform(get(created.getResponse().getHeader("Location")).session(session).with(login(ACTOR))).andExpect(status().isOk());
	}

	private MvcResult create(MockHttpSession session) throws Exception {
		return mvc.perform(upload(session, JSON, SETTINGS)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.draft.capturedOrganisationRevision").value(12))
				.andExpect(jsonPath("$.draft.teamColourConflicts[0].teamName").value("Engineering"))
				.andExpect(jsonPath("$.draft.resolutionsComplete").value(false)).andReturn();
	}
	static MockMultipartHttpServletRequestBuilder upload(MockHttpSession session, String json, String settings) {
		return multipart("/api/imports/organisation/drafts").file(file(json)).file(settings(settings)).session(session).with(login(ACTOR)).with(csrf());
	}
	static MockHttpServletRequestBuilder update(MockHttpSession session, String location, String json) {
		return put(location).session(session).with(login(ACTOR)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json);
	}
	static MockMultipartFile file(String json) { return new MockMultipartFile("file", "private-file.txt", "text/plain", json.getBytes(StandardCharsets.UTF_8)); }
	static MockMultipartFile settings(String json) { return new MockMultipartFile("settings", "", "application/json", json.getBytes(StandardCharsets.UTF_8)); }
	static RequestPostProcessor login(UUID actor) {
		var now = Instant.parse("2026-11-06T10:00:00Z");
		var token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("sub", "draft-admin"));
		var principal = new LocalOidcUser(actor, new DefaultOidcUser(Set.of(), token));
		return request -> { request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart")); return request; };
	}
}
