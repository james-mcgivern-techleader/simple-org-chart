package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(UserImportDraftController.class)
@Import({UserImportDraftService.class, UserImportWorkflowSession.class,
		UserImportDraftMappingPreviewer.class, UserImportDraftResponseFactory.class})
class UserImportDraftControllerTests {

	private static final UUID ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final String CSV = "Name,Email\nAda,ada@example.com\n";
	private static final String BLANK_SETTINGS = "{\"mappings\":{},\"existingEmailStrategy\":\"ERROR\"}";

	@Autowired MockMvc mockMvc;
	@Autowired JsonMapper jsonMapper;

	@Test
	void structuralFailureUsesTheUserImportIssueEnvelope() throws Exception {
		mockMvc.perform(upload(new MockHttpSession(), "", "{\"firstRow\":\"HEADER\"}"))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(422))
				.andExpect(jsonPath("$.code").value("IMPORT_DRAFT_INVALID"))
				.andExpect(jsonPath("$.message").value("User import draft is invalid"))
				.andExpect(jsonPath("$.path").value("/api/imports/users/drafts"))
				.andExpect(jsonPath("$.issues[0].code").value("EMPTY_FILE"))
				.andExpect(jsonPath("$.issues[0].phase").value("FILE"))
				.andExpect(jsonPath("$.issues[0].sourceColumn").isEmpty())
				.andExpect(jsonPath("$.issues[0].message").value("CSV file must contain at least one record"));
	}

	@Test
	void headerUploadReturnsLocationStrongEtagBlankSettingsAndAuthoritativeSamples() throws Exception {
		MvcResult result = mockMvc.perform(upload(new MockHttpSession(), CSV, "{\"firstRow\":\"HEADER\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.draft.firstRow").value("HEADER"))
				.andExpect(jsonPath("$.draft.parsedRowCount").value(1))
				.andExpect(jsonPath("$.draft.columns[0].position").value(1))
				.andExpect(jsonPath("$.draft.columns[0].header").value("Name"))
				.andExpect(jsonPath("$.draft.columns[0].token").value("{Name}"))
				.andExpect(jsonPath("$.draft.columns[1].samples[0]").value("ada@example.com"))
				.andExpect(jsonPath("$.draft.settings.mappings.fullNameTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.emailTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.jobRoleNameTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.managerEmailTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.teamNameTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.supplierNameTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.isAdminColumn").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.fixedIsAdmin").isEmpty())
				.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("ERROR"))
				.andExpect(jsonPath("$.draft.clearedMappings").isEmpty())
				.andExpect(jsonPath("$.draft.filename").doesNotExist())
				.andExpect(jsonPath("$.draft.actorId").doesNotExist())
				.andExpect(jsonPath("$.draft.source").doesNotExist()).andReturn();
		String location = result.getResponse().getHeader("Location");
		assertThat(location).startsWith("/api/imports/users/drafts/");
		String id = location.substring(location.lastIndexOf('/') + 1);
		assertThat(result.getResponse().getHeader("ETag")).isEqualTo("\"draft:" + id + ":0\"");
		assertThat(result.getResponse().getContentAsString()).contains("\"id\":\"" + id + "\"")
				.doesNotContain("private-file-name.csv");
	}

	@Test
	void dataUploadIncludesTheFirstRecordAndCapsEachColumnAtFiveSamples() throws Exception {
		mockMvc.perform(upload(new MockHttpSession(), "Ada,ada@example.com\n".repeat(6), "{\"firstRow\":\"DATA\"}"))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.draft.firstRow").value("DATA"))
				.andExpect(jsonPath("$.draft.parsedRowCount").value(6))
				.andExpect(jsonPath("$.draft.columns[0].header").isEmpty())
				.andExpect(jsonPath("$.draft.columns[0].token").value("#{1}"))
				.andExpect(jsonPath("$.draft.columns[0].samples", hasSize(5)))
				.andExpect(jsonPath("$.draft.columns[1].samples", hasSize(5)))
				.andExpect(jsonPath("$.draft.columns[0].samples[0]").value("Ada"));
	}

	@Test
	void conditionalGetReturnsNoBodyForMatchingValidatorsAndRepresentationForAnotherValidator() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session);
		String location = created.getResponse().getHeader("Location");
		String etag = created.getResponse().getHeader("ETag");
		mockMvc.perform(get(location).session(session).with(localLogin()).header("If-None-Match", "\"other\""))
				.andExpect(status().isOk()).andExpect(header().string("ETag", etag))
				.andExpect(jsonPath("$.draft.columns[0].samples[0]").value("Ada"));
		mockMvc.perform(get(location).session(session).with(localLogin()).header("If-None-Match", "\"other\", W/" + etag))
				.andExpect(status().isNotModified()).andExpect(header().string("ETag", etag)).andExpect(content().string(""));
	}

	@Test
	void settingsReplacementReturnsNewEtagRenderedSamplesAndDiagnosticsThenAcceptsBlanks() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session);
		String location = created.getResponse().getHeader("Location");
		String originalEtag = created.getResponse().getHeader("ETag");
		MvcResult updated = mockMvc.perform(update(session, location, """
				{"mappings":{"fullNameTemplate":"Dr {Name}","emailTemplate":"{private-unknown@example.com}",
				"fixedIsAdmin":false},"existingEmailStrategy":"SKIP"}
				""").header("If-Match", originalEtag))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("SKIP"))
				.andExpect(jsonPath("$.draft.mappingSamples.FULL_NAME[0]").value("Dr Ada"))
				.andExpect(jsonPath("$.draft.mappingSamples.IS_ADMIN[0]").value("false"))
				.andExpect(jsonPath("$.draft.mappingErrors[?(@.field == 'EMAIL')].code").value(hasSize(1))).andReturn();
		assertThat(jsonMapper.readTree(updated.getResponse().getContentAsByteArray())
				.get("draft").get("mappingErrors").get(0).get("message").stringValue())
				.doesNotContain("private-unknown@example.com");
		String newEtag = updated.getResponse().getHeader("ETag");
		assertThat(newEtag).isNotEqualTo(originalEtag).endsWith(":1\"");
		mockMvc.perform(get(location).session(session).with(localLogin()).header("If-None-Match", originalEtag))
				.andExpect(status().isOk()).andExpect(header().string("ETag", newEtag));
		mockMvc.perform(update(session, location, BLANK_SETTINGS).header("If-Match", newEtag))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.settings.mappings.fullNameTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.fixedIsAdmin").isEmpty())
				.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("ERROR"));
	}

	@Test
	void missingStaleAndWrongDraftValidatorsCannotChangeSettings() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session);
		String location = created.getResponse().getHeader("Location");
		String etag = created.getResponse().getHeader("ETag");
		mockMvc.perform(update(session, location, BLANK_SETTINGS))
				.andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"));
		mockMvc.perform(update(session, location, BLANK_SETTINGS).header("If-Match", etag.replace(":0\"", ":1\"")))
				.andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
		mockMvc.perform(update(session, location, BLANK_SETTINGS)
				.header("If-Match", "\"draft:00000000-0000-0000-0000-000000000099:0\""))
				.andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
		MvcResult saved = mockMvc.perform(update(session, location, BLANK_SETTINGS).header("If-Match", etag))
				.andExpect(status().isOk()).andReturn();
		mockMvc.perform(update(session, location, BLANK_SETTINGS).header("If-Match", etag))
				.andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
		mockMvc.perform(get(location).session(session).with(localLogin()))
				.andExpect(status().isOk()).andExpect(header().string("ETag", saved.getResponse().getHeader("ETag")));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "W/\"draft:00000000-0000-0000-0000-000000000011:0\"", "*",
			"\"one\", \"two\"", "\"unterminated", "private-invalid-validator"})
	void malformedWeakWildcardAndMultipleValidatorsLeaveTheDraftUnchanged(String ifMatch) throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session);
		String location = created.getResponse().getHeader("Location");
		MvcResult rejected = mockMvc.perform(update(session, location, BLANK_SETTINGS).header("If-Match", ifMatch))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST")).andReturn();
		assertThat(rejected.getResponse().getContentAsString()).doesNotContain("private-invalid-validator");
		mockMvc.perform(get(location).session(session).with(localLogin()))
				.andExpect(status().isOk()).andExpect(header().string("ETag", created.getResponse().getHeader("ETag")));
	}

	@Test
	void repeatedStrongIfMatchHeadersAreNotAcceptedAsOneValidator() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session);
		String etag = created.getResponse().getHeader("ETag");
		mockMvc.perform(update(session, created.getResponse().getHeader("Location"), BLANK_SETTINGS).header("If-Match", etag, etag))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void multipartRequiresExactlyOneFileAndOneJsonSettingsPart() throws Exception {
		MockMultipartFile file = file(CSV);
		MockMultipartFile settings = settings("{\"firstRow\":\"HEADER\"}");
		MockPart extra = new MockPart("unexpected", "private-value".getBytes(StandardCharsets.UTF_8));
		MockPart duplicate = new MockPart("settings", null, "{}".getBytes(StandardCharsets.UTF_8));
		duplicate.getHeaders().setContentType(MediaType.APPLICATION_JSON);
		List<MockMultipartHttpServletRequestBuilder> invalidRequests = List.of(
				multipart("/api/imports/users/drafts").file(file),
				multipart("/api/imports/users/drafts").file(settings),
				multipart("/api/imports/users/drafts").file(file).file(file).file(settings),
				multipart("/api/imports/users/drafts").file(file).file(settings).file(settings),
				multipart("/api/imports/users/drafts").file(file).file(settings).file(new MockMultipartFile("extra", new byte[] {1})),
				multipart("/api/imports/users/drafts").file(file).file(settings).part(extra),
				multipart("/api/imports/users/drafts").file(file).file(settings).part(duplicate));
		for (MockMultipartHttpServletRequestBuilder request : invalidRequests) {
			mockMvc.perform(request.with(localLogin()).with(csrf()))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"{", "{}", "{\"firstRow\":null}", "{\"firstRow\":\"PRIVATE-INVALID\"}",
			"{\"firstRow\":\"HEADER\",\"inheritFromDraftId\":\"not-a-uuid\"}",
			"{\"firstRow\":\"HEADER\",\"inheritFromDraftId\":\"00000000-0000-0000-0000-000000000001\",\"inheritFromPreviewId\":\"00000000-0000-0000-0000-000000000002\"}"})
	void invalidUploadSettingsReturnSafeInvalidRequest(String json) throws Exception {
		MvcResult result = mockMvc.perform(upload(new MockHttpSession(), CSV, json))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST")).andReturn();
		assertThat(result.getResponse().getContentAsString()).doesNotContain("PRIVATE-INVALID", "not-a-uuid");
	}

	@Test
	void settingsPartRequiresJsonContentType() throws Exception {
		for (String type : new String[] {null, "text/plain"}) {
			mockMvc.perform(multipart("/api/imports/users/drafts").file(file(CSV))
					.file(new MockMultipartFile("settings", "", type, "{}".getBytes(StandardCharsets.UTF_8)))
					.with(localLogin()).with(csrf()))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
	}

	@Test
	void incompleteAndOverlongSettingsRequestsLeaveTheVersionUnchanged() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session);
		String location = created.getResponse().getHeader("Location");
		String etag = created.getResponse().getHeader("ETag");
		for (String json : List.of("{}", "{\"mappings\":{}}", "{\"existingEmailStrategy\":\"ERROR\"}",
				"{\"mappings\":{\"fullNameTemplate\":\"" + "x".repeat(1_001) + "\"},\"existingEmailStrategy\":\"ERROR\"}")) {
			mockMvc.perform(update(session, location, json).header("If-Match", etag))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
		mockMvc.perform(get(location).session(session).with(localLogin()))
				.andExpect(status().isOk()).andExpect(header().string("ETag", etag));
	}

	private MvcResult create(MockHttpSession session) throws Exception {
		return mockMvc.perform(upload(session, CSV, "{\"firstRow\":\"HEADER\"}"))
				.andExpect(status().isCreated()).andReturn();
	}

	private static MockMultipartHttpServletRequestBuilder upload(MockHttpSession session, String csv, String json) {
		return multipart("/api/imports/users/drafts").file(file(csv)).file(settings(json))
				.session(session).with(localLogin()).with(csrf());
	}

	private static MockHttpServletRequestBuilder update(MockHttpSession session, String location, String json) {
		return put(location).session(session).with(localLogin()).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content(json);
	}

	private static MockMultipartFile file(String value) {
		return new MockMultipartFile("file", "private-file-name.csv", "text/csv", value.getBytes(StandardCharsets.UTF_8));
	}

	private static MockMultipartFile settings(String value) {
		return new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE, value.getBytes(StandardCharsets.UTF_8));
	}

	private static RequestPostProcessor localLogin() {
		Instant now = Instant.parse("2026-11-01T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("sub", "draft-admin"));
		LocalOidcUser principal = new LocalOidcUser(ACTOR_ID, new DefaultOidcUser(Set.of(), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
