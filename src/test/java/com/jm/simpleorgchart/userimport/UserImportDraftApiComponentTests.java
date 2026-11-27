package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = {"DELETE FROM app_user",
		"DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role",
		"UPDATE application_setup SET organisation_revision = 0 WHERE id = 1"},
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportDraftApiComponentTests extends PostgresIntegrationTest {

	private static final String CSV = "Name,Email\nPrivate Person,private@example.com\n";
	private static final String BLANK_SETTINGS = "{\"mappings\":{},\"existingEmailStrategy\":\"ERROR\"}";
	private static final String RAW_CSRF_TOKEN_ATTRIBUTE =
			"org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors"
					+ "$CsrfRequestPostProcessor$TestCsrfTokenRepository.TOKEN";

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired MockMvc mockMvc;
	@Autowired JsonMapper jsonMapper;
	@Autowired UserRepository users;
	@Autowired JobRoleRepository roles;
	@MockitoSpyBean UserImportDraftPreviewService draftPreviewService;
	@MockitoSpyBean UserImportPreviewDraftService previewDraftService;
	private JobRole role;
	private User administrator;

	@BeforeEach
	void setUp() {
		role = roles.saveAndFlush(JobRole.create("Engineer"));
		administrator = user("admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
	}

	@Test
	void everyDraftAndDiscoveryEndpointRequiresAnAuthenticatedLocalAdministrator() throws Exception {
		User ordinary = user("ordinary@example.com", Set.of(UserRole.USER));
		String location = "/api/imports/users/drafts/00000000-0000-0000-0000-000000000001";
		for (boolean authenticated : List.of(false, true)) {
			List<AbstractMockHttpServletRequestBuilder<?>> requests = List.of(
					upload(CSV.getBytes(StandardCharsets.UTF_8), "{\"firstRow\":\"HEADER\"}"),
					get(location), get("/api/imports/users/workflow"),
					put(location).contentType(MediaType.APPLICATION_JSON).content(BLANK_SETTINGS)
							.header("If-Match", "\"draft:00000000-0000-0000-0000-000000000001:0\""));
			for (AbstractMockHttpServletRequestBuilder<?> request : requests) {
				request.with(csrf());
				if (authenticated) {
					request.with(localLogin(ordinary));
				}
				MvcResult result = mockMvc.perform(request).andExpect(status().is(authenticated ? 403 : 401)).andReturn();
				assertThat(result.getResponse().getContentAsString()).doesNotContain("private@example.com", "Private Person");
			}
		}
	}

	@Test
	void writesRequireCsrfAndRejectedWritesLeaveDiscoveryUnchanged() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session, CSV, "{\"firstRow\":\"HEADER\"}");
		String before = discover(session);
		mockMvc.perform(upload("Other\nReplacement\n".getBytes(StandardCharsets.UTF_8), "{\"firstRow\":\"HEADER\"}")
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isForbidden());
		mockMvc.perform(put(created.getResponse().getHeader("Location"))
				.session(session).with(localLogin(administrator)).header("If-Match", created.getResponse().getHeader("ETag"))
				.contentType(MediaType.APPLICATION_JSON).content(BLANK_SETTINGS))
				.andExpect(status().isForbidden());
		mockMvc.perform(post(created.getResponse().getHeader("Location") + "/previews")
				.session(session).with(localLogin(administrator))
				.header("If-Match", created.getResponse().getHeader("ETag")))
				.andExpect(status().isForbidden());
		assertThat(discover(session)).isEqualTo(before);
	}

	@Test
	void currentDraftGeneratesANewImmutablePreviewAndAbandonsTheDraftId() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session,
				"Name,Email,Job\nAda,ada@example.com,Engineer\n",
				"{\"firstRow\":\"HEADER\"}");
		String draftLocation = created.getResponse().getHeader("Location");
		MvcResult saved = mockMvc.perform(put(draftLocation)
				.session(session).with(localLogin(administrator)).with(csrf())
				.header("If-Match", created.getResponse().getHeader("ETag"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
						"jobRoleNameTemplate":"{Job}","fixedIsAdmin":true},"existingEmailStrategy":"ERROR"}
						"""))
				.andExpect(status().isOk()).andReturn();

		MvcResult generated = mockMvc.perform(post(draftLocation + "/previews")
				.session(session).with(localLogin(administrator)).with(plainHeaderCsrf())
				.header("If-Match", saved.getResponse().getHeader("ETag")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/imports/users/previews/")))
				.andExpect(header().string("ETag", org.hamcrest.Matchers.startsWith("\"")))
				.andExpect(jsonPath("$.preview.valid").value(true))
				.andExpect(jsonPath("$.preview.mappings.fixedIsAdmin").value(true))
				.andExpect(jsonPath("$.preview.capturedOrganisationRevision").isNumber())
				.andExpect(jsonPath("$.preview.currentOrganisationRevision").isNumber())
				.andReturn();
		assertThat(body(generated).has("etag")).isFalse();
		assertThat(body(generated).get("id").stringValue())
				.isNotEqualTo(body(created).get("id").stringValue());
		mockMvc.perform(get(draftLocation).session(session).with(localLogin(administrator)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("IMPORT_DRAFT_NOT_FOUND"));
	}

	@Test
	void mappingRejectionReturnsFreshDiagnosticsAndRetainsTheExactDraftVersionAndRepresentation() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session, CSV, "{\"firstRow\":\"HEADER\"}");
		String location = created.getResponse().getHeader("Location");
		String etag = created.getResponse().getHeader("ETag");

		MvcResult rejected = mockMvc.perform(post(location + "/previews")
				.session(session).with(localLogin(administrator)).with(plainHeaderCsrf()).header("If-Match", etag))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(header().string("ETag", etag))
				.andExpect(header().doesNotExist("Location"))
				.andExpect(jsonPath("$.workflow.draft.id").value(body(created).get("id").stringValue()))
				.andExpect(jsonPath("$.workflow.draft.etag").doesNotExist())
				.andExpect(jsonPath("$.workflow.draft.mappingErrors", hasSize(4)))
				.andExpect(jsonPath("$.workflow.draft.mappingErrors[0].phase").value("MAPPING"))
				.andReturn();
		MvcResult current = mockMvc.perform(get(location).session(session).with(localLogin(administrator)))
				.andExpect(status().isOk()).andExpect(header().string("ETag", etag)).andReturn();
		assertThat(body(current)).isEqualTo(body(rejected));
		assertThat(jsonMapper.readTree(discover(session)).get("draft")).isEqualTo(body(rejected));
	}

	@Test
	void rowAndWholeOrganisationFailuresStillCreateInspectableImmutablePreviews() throws Exception {
		for (String row : List.of(
				"Ada,not-an-email,Engineer,true",
				"Local User,admin@example.com,Engineer,false")) {
			MockHttpSession session = new MockHttpSession();
			MvcResult created = create(session, "Name,Email,Job,Admin\n" + row + "\n", "{\"firstRow\":\"HEADER\"}");
			MvcResult saved = mockMvc.perform(put(created.getResponse().getHeader("Location"))
					.session(session).with(localLogin(administrator)).with(csrf())
					.header("If-Match", created.getResponse().getHeader("ETag"))
					.contentType(MediaType.APPLICATION_JSON)
					.content("""
							{"mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
							"jobRoleNameTemplate":"{Job}","isAdminColumn":"Admin"},"existingEmailStrategy":"REPLACE"}
							"""))
					.andExpect(status().isOk()).andReturn();

			mockMvc.perform(post(created.getResponse().getHeader("Location") + "/previews")
					.session(session).with(localLogin(administrator)).with(plainHeaderCsrf())
					.header("If-Match", saved.getResponse().getHeader("ETag")))
					.andExpect(status().isCreated())
					.andExpect(jsonPath("$.preview.valid").value(false))
					.andExpect(jsonPath("$.preview.errors[0].phase").value(
							row.contains("not-an-email") ? "ROW" : "PROPOSED_STATE"));
		}
	}

	@ParameterizedTest(name = "draft to preview rejects {0} before mutation")
	@EnumSource(NonEmptyTransitionBody.class)
	void draftPreviewTransitionRejectsEveryDetectableBodyBeforeServiceAndPreservesExactWorkflow(
			NonEmptyTransitionBody bodyKind) throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session,
				"Name,Email,Job\nAda,ada@example.com,Engineer\n",
				"{\"firstRow\":\"HEADER\"}");
		String draftLocation = created.getResponse().getHeader("Location");
		MvcResult saved = mockMvc.perform(put(draftLocation)
				.session(session).with(localLogin(administrator)).with(csrf())
				.header("If-Match", created.getResponse().getHeader("ETag"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{\"mappings\":{\"fullNameTemplate\":\"{Name}\",\"emailTemplate\":\"{Email}\",
						\"jobRoleNameTemplate\":\"{Job}\",\"fixedIsAdmin\":true},\"existingEmailStrategy\":\"ERROR\"}
						"""))
				.andExpect(status().isOk()).andReturn();
		String before = workflow(session);
		clearInvocations(draftPreviewService, previewDraftService);

		mockMvc.perform(nonEmptyTransition(
				draftLocation + "/previews", saved.getResponse().getHeader("ETag"), session, bodyKind))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message").value("Import request is invalid"));

		verify(draftPreviewService, never()).generate(org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
		assertThat(workflow(session)).isEqualTo(before);
	}

	@Test
	void draftPreviewTransitionRejectsUnknownLengthFormParameterCsrfBeforeServiceAndPreservesExactWorkflow()
			throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = create(session,
				"Name,Email,Job\nAda,ada@example.com,Engineer\n",
				"{\"firstRow\":\"HEADER\"}");
		String draftLocation = created.getResponse().getHeader("Location");
		MvcResult saved = mockMvc.perform(put(draftLocation)
				.session(session).with(localLogin(administrator)).with(csrf())
				.header("If-Match", created.getResponse().getHeader("ETag"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{\"mappings\":{\"fullNameTemplate\":\"{Name}\",\"emailTemplate\":\"{Email}\",
						\"jobRoleNameTemplate\":\"{Job}\",\"fixedIsAdmin\":true},\"existingEmailStrategy\":\"ERROR\"}
						"""))
				.andExpect(status().isOk()).andReturn();
		String before = workflow(session);
		clearInvocations(draftPreviewService, previewDraftService);

		mockMvc.perform(unknownLengthFormTransition(draftLocation + "/previews", false)
				.session(session).with(localLogin(administrator))
				.header("If-Match", saved.getResponse().getHeader("ETag")))
				.andExpect(status().isForbidden());

		verify(draftPreviewService, never()).generate(org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
		assertThat(workflow(session)).isEqualTo(before);
	}

	@ParameterizedTest(name = "preview to draft rejects {0} before mutation")
	@EnumSource(NonEmptyTransitionBody.class)
	void previewDraftTransitionRejectsEveryDetectableBodyBeforeServiceAndPreservesExactWorkflow(
			NonEmptyTransitionBody bodyKind) throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult preview = createPreview(session,
				"Name,Email,Job\nAda,ada@example.com,Engineer\n", """
						{\"firstRow\":\"HEADER\",\"mappings\":{\"fullNameTemplate\":\"{Name}\",\"emailTemplate\":\"{Email}\",
						\"jobRoleNameTemplate\":\"{Job}\",\"fixedIsAdmin\":true},\"existingEmailStrategy\":\"ERROR\"}
						""");
		String before = workflow(session);
		clearInvocations(draftPreviewService, previewDraftService);

		mockMvc.perform(nonEmptyTransition(
				preview.getResponse().getHeader("Location") + "/drafts",
				preview.getResponse().getHeader("ETag"), session, bodyKind))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message").value("Import request is invalid"));

		verify(previewDraftService, never()).resume(org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
		assertThat(workflow(session)).isEqualTo(before);
	}

	@Test
	void previewDraftTransitionRejectsUnknownLengthFormParameterCsrfBeforeServiceAndPreservesExactWorkflow()
			throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult preview = createPreview(session,
				"Name,Email,Job\nAda,ada@example.com,Engineer\n", """
						{\"firstRow\":\"HEADER\",\"mappings\":{\"fullNameTemplate\":\"{Name}\",\"emailTemplate\":\"{Email}\",
						\"jobRoleNameTemplate\":\"{Job}\",\"fixedIsAdmin\":true},\"existingEmailStrategy\":\"ERROR\"}
						""");
		String before = workflow(session);
		clearInvocations(draftPreviewService, previewDraftService);

		mockMvc.perform(unknownLengthFormTransition(
				preview.getResponse().getHeader("Location") + "/drafts", false)
				.session(session).with(localLogin(administrator))
				.header("If-Match", preview.getResponse().getHeader("ETag")))
				.andExpect(status().isForbidden());

		verify(previewDraftService, never()).resume(org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
		assertThat(workflow(session)).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = {"HEADER", "DATA"})
	void acceptsExactlyOneThousandDataRowsAndRejectsTheNextWithoutReplacingDiscovery(String firstRow) throws Exception {
		MockHttpSession session = new MockHttpSession();
		String prefix = firstRow.equals("HEADER") ? "Name\n" : "";
		create(session, prefix + "Private\n".repeat(1_000), "{\"firstRow\":\"" + firstRow + "\"}");
		String before = discover(session);
		assertThat(jsonMapper.readTree(before).get("draft").get("parsedRowCount").intValue()).isEqualTo(1_000);
		mockMvc.perform(upload((prefix + "Private\n".repeat(1_001)).getBytes(StandardCharsets.UTF_8),
				"{\"firstRow\":\"" + firstRow + "\"}").session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.issues[0].code").value("TOO_MANY_ROWS"));
		assertThat(discover(session)).isEqualTo(before);
	}

	@Test
	void acceptsExactlyFiveMillionBytesAndRejectsOneMoreWithoutReplacingDiscovery() throws Exception {
		MockHttpSession session = new MockHttpSession();
		// Two bytes for the header, then one data cell: exact byte count without extra rows.
		String exact = "N\n" + "x".repeat(4_999_998);
		create(session, exact, "{\"firstRow\":\"HEADER\"}");
		String before = discover(session);
		mockMvc.perform(upload((exact + "x").getBytes(StandardCharsets.UTF_8), "{\"firstRow\":\"HEADER\"}")
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.issues[0].code").value("FILE_TOO_LARGE"));
		assertThat(discover(session)).isEqualTo(before);
	}

	@ParameterizedTest
	@CsvSource({"EMPTY_FILE,''", "NO_DATA_ROWS,'Name'", "DUPLICATE_HEADER,'Private,Private'",
			"BLANK_HEADER,',Private'", "MALFORMED_CSV,'\"private@example.com'"})
	void structuralFailuresExposeOnlySafeStructuredIssuesAndPreserveDiscovery(String code, String csv) throws Exception {
		MockHttpSession session = new MockHttpSession();
		create(session, CSV, "{\"firstRow\":\"HEADER\"}");
		String before = discover(session);
		MvcResult result = mockMvc.perform(upload(csv.getBytes(StandardCharsets.UTF_8), "{\"firstRow\":\"HEADER\"}")
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422))
				.andExpect(jsonPath("$.code").value("IMPORT_DRAFT_INVALID"))
				.andExpect(jsonPath("$.issues", hasSize(1))).andExpect(jsonPath("$.issues[0].code").value(code))
				.andExpect(jsonPath("$.issues[0].phase").value("FILE"))
				.andExpect(jsonPath("$.issues[0].sourceHeader").isEmpty()).andReturn();
		assertThat(result.getResponse().getContentAsString()).doesNotContain("private@example.com", "Private", "CSVParser");
		assertThat(discover(session)).isEqualTo(before);
	}

	@Test
	void inconsistentColumnsAndInvalidUtf8AreStructuredRejections() throws Exception {
		for (byte[] bytes : List.of("Name,Email\nprivate@example.com\n".getBytes(StandardCharsets.UTF_8),
				new byte[] {(byte) 0xff})) {
			MockHttpSession session = new MockHttpSession();
			mockMvc.perform(upload(bytes, "{\"firstRow\":\"HEADER\"}").session(session)
					.with(localLogin(administrator)).with(csrf()))
					.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.issues", hasSize(1)));
			mockMvc.perform(get("/api/imports/users/workflow").session(session).with(localLogin(administrator)))
					.andExpect(status().isOk()).andExpect(content().json("{\"kind\":\"empty\"}", true));
		}
	}

	@Test
	void anotherSessionOrActorCannotReadUpdateInheritOrDiscoverPrivateSamples() throws Exception {
		MockHttpSession ownerSession = new MockHttpSession();
		MvcResult created = create(ownerSession, CSV, "{\"firstRow\":\"HEADER\"}");
		String location = created.getResponse().getHeader("Location");
		String etag = created.getResponse().getHeader("ETag");
		String id = body(created).get("id").stringValue();
		User other = user("other-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		for (boolean sameSession : List.of(false, true)) {
			MockHttpSession session = sameSession ? ownerSession : new MockHttpSession();
			User actor = sameSession ? other : administrator;
			for (AbstractMockHttpServletRequestBuilder<?> request : List.of(
					get(location).header("If-None-Match", etag),
					put(location).header("If-Match", etag).contentType(MediaType.APPLICATION_JSON).content(BLANK_SETTINGS),
					post(location + "/previews").header("If-Match", etag).with(plainHeaderCsrf()),
					upload("Other\nNew\n".getBytes(StandardCharsets.UTF_8),
							"{\"firstRow\":\"HEADER\",\"inheritFromDraftId\":\"" + id + "\"}"))) {
				MvcResult rejected = mockMvc.perform(request.session(session).with(localLogin(actor)).with(csrf()))
						.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IMPORT_DRAFT_NOT_FOUND"))
						.andExpect(header().doesNotExist("ETag")).andReturn();
				assertThat(rejected.getResponse().getContentAsString()).doesNotContain("private@example.com", "Private Person");
			}
			mockMvc.perform(get("/api/imports/users/workflow").session(session).with(localLogin(actor)))
					.andExpect(status().isOk()).andExpect(content().json("{\"kind\":\"empty\"}", true));
		}
		mockMvc.perform(get(location).session(ownerSession).with(localLogin(administrator)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.columns[1].samples[0]").value("private@example.com"));
	}

	@Test
	void correctedDraftUploadPreservesCompatibleMappingsAndReportsClearedMappingsOnlyOnCreation() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult first = create(session, CSV, "{\"firstRow\":\"HEADER\"}");
		String location = first.getResponse().getHeader("Location");
		mockMvc.perform(put(location).session(session).with(localLogin(administrator)).with(csrf())
				.header("If-Match", first.getResponse().getHeader("ETag")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"mappings\":{\"fullNameTemplate\":\"{Name}\",\"emailTemplate\":\"{Email}\",\"fixedIsAdmin\":false},\"existingEmailStrategy\":\"REPLACE\"}"))
				.andExpect(status().isOk());
		MvcResult replacement = mockMvc.perform(upload("Name\nReplacement\n".getBytes(StandardCharsets.UTF_8),
				"{\"firstRow\":\"HEADER\",\"inheritFromDraftId\":\"" + body(first).get("id").stringValue() + "\"}")
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.draft.clearedMappings[0]").value("EMAIL"))
				.andExpect(jsonPath("$.draft.settings.mappings.fullNameTemplate").value("{Name}"))
				.andExpect(jsonPath("$.draft.settings.mappings.emailTemplate").isEmpty())
				.andExpect(jsonPath("$.draft.settings.mappings.fixedIsAdmin").value(false))
				.andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("REPLACE")).andReturn();
		mockMvc.perform(get(replacement.getResponse().getHeader("Location")).session(session).with(localLogin(administrator)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.draft.clearedMappings").isEmpty());
		mockMvc.perform(get(location).session(session).with(localLogin(administrator)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IMPORT_DRAFT_NOT_FOUND"));
		assertThat(jsonMapper.readTree(discover(session)).get("draft").get("id")).isEqualTo(body(replacement).get("id"));
	}

	@Test
	void correctedUploadCanInheritFromTheCurrentPreviewAndInvalidatesItsId() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult preview = createPreview(session, CSV, """
				{"firstRow":"HEADER","mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
				"jobRoleNameTemplate":"Engineer","fixedIsAdmin":false},"existingEmailStrategy":"SKIP"}
				""");
		mockMvc.perform(upload(CSV.getBytes(StandardCharsets.UTF_8),
				"{\"firstRow\":\"HEADER\",\"inheritFromPreviewId\":\"" + body(preview).get("id").stringValue() + "\"}")
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.draft.settings.existingEmailStrategy").value("SKIP"))
				.andExpect(jsonPath("$.draft.settings.mappings.fullNameTemplate").value("{Name}"))
				.andExpect(jsonPath("$.draft.clearedMappings").isEmpty());
		mockMvc.perform(get(preview.getResponse().getHeader("Location")).session(session).with(localLogin(administrator)))
				.andExpect(status().isNotFound());
	}

	private String discover(MockHttpSession session) throws Exception {
		return mockMvc.perform(get("/api/imports/users/workflow").session(session).with(localLogin(administrator)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("draft"))
				.andReturn().getResponse().getContentAsString();
	}

	private String workflow(MockHttpSession session) throws Exception {
		return mockMvc.perform(get("/api/imports/users/workflow")
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}

	private AbstractMockHttpServletRequestBuilder<?> nonEmptyTransition(
			String path,
			String etag,
			MockHttpSession session,
			NonEmptyTransitionBody bodyKind) throws Exception {
		AbstractMockHttpServletRequestBuilder<?> request;
		switch (bodyKind) {
			case MULTIPART -> request = multipart(path)
					.file(new MockMultipartFile("unexpected", "body.txt", MediaType.TEXT_PLAIN_VALUE,
							"12345678".getBytes(StandardCharsets.UTF_8)))
					.with(plainHeaderCsrf());
			case UNKNOWN_LENGTH_FORM_HEADER_CSRF -> request = unknownLengthFormTransition(path, true);
			default -> throw new IllegalStateException("Unexpected body kind: " + bodyKind);
		}
		return request.session(session)
				.with(localLogin(administrator))
				.header("If-Match", etag);
	}

	private AbstractMockHttpServletRequestBuilder<?> unknownLengthFormTransition(
			String path,
			boolean csrfAsHeader) {
		CsrfConsumingFormPostRequestBuilder request = new CsrfConsumingFormPostRequestBuilder(path);
		request.with(csrfAsHeader ? plainHeaderCsrf() : csrf());
		request
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.content("unexpected=12345678");
		return request;
	}

	private static RequestPostProcessor plainHeaderCsrf() {
		return request -> {
			csrf().asHeader().postProcessRequest(request);
			// csrf().asHeader() exposes a masked token, while the SPA's plain-header path expects the raw value.
			CsrfToken rawToken = (CsrfToken) request.getAttribute(RAW_CSRF_TOKEN_ATTRIBUTE);
			request.removeHeader(rawToken.getHeaderName());
			request.addHeader(rawToken.getHeaderName(), rawToken.getToken());
			return request;
		};
	}

	private MvcResult create(MockHttpSession session, String csv, String json) throws Exception {
		return mockMvc.perform(upload(csv.getBytes(StandardCharsets.UTF_8), json).session(session)
				.with(localLogin(administrator)).with(csrf())).andExpect(status().isCreated()).andReturn();
	}

	private MvcResult createPreview(MockHttpSession session, String csv, String settingsJson) throws Exception {
		MvcResult draft = create(session, csv, "{\"firstRow\":\"HEADER\"}");
		String location = draft.getResponse().getHeader("Location");
		ObjectNode draftSettings = (ObjectNode) jsonMapper.readTree(settingsJson);
		draftSettings.remove("firstRow");
		MvcResult saved = mockMvc.perform(put(location)
				.session(session).with(localLogin(administrator)).with(csrf())
				.header("If-Match", draft.getResponse().getHeader("ETag"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsBytes(draftSettings)))
				.andExpect(status().isOk()).andReturn();
		return mockMvc.perform(post(location + "/previews")
				.session(session).with(localLogin(administrator)).with(plainHeaderCsrf())
				.header("If-Match", saved.getResponse().getHeader("ETag")))
				.andExpect(status().isCreated()).andReturn();
	}

	private static MockMultipartHttpServletRequestBuilder upload(byte[] csv, String json) {
		return multipart("/api/imports/users/drafts").file(file(csv)).file(settings(json));
	}

	private static MockMultipartFile file(byte[] value) {
		return new MockMultipartFile("file", "private-name.csv", "text/csv", value);
	}

	private static MockMultipartFile settings(String value) {
		return new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE, value.getBytes(StandardCharsets.UTF_8));
	}

	private JsonNode body(MvcResult result) throws Exception {
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
		if (body.has("draft")) return body.get("draft");
		if (body.has("preview")) return body.get("preview");
		if (body.has("workflow")) {
			JsonNode workflow = body.get("workflow");
			if (workflow.has("draft")) return workflow.get("draft");
			if (workflow.has("preview")) return workflow.get("preview");
		}
		return body;
	}

	private User user(String email, Set<UserRole> userRoles) {
		User user = ImportTestFixtures.createUser(positionRepository, "Local User", EmailAddress.of(email), null, null, role, userRoles);
		user.completeProfile();
		return users.saveAndFlush(user);
	}

	private static RequestPostProcessor localLogin(User user) {
		Instant now = Instant.parse("2026-11-01T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), token)));
	}

	private enum NonEmptyTransitionBody {
		MULTIPART,
		UNKNOWN_LENGTH_FORM_HEADER_CSRF
	}

	private static final class CsrfConsumingFormPostRequestBuilder
			extends AbstractMockHttpServletRequestBuilder<CsrfConsumingFormPostRequestBuilder> {

		private CsrfConsumingFormPostRequestBuilder(String path) {
			super(org.springframework.http.HttpMethod.POST);
			uri(path);
		}

		@Override
		protected MockHttpServletRequest createServletRequest(ServletContext servletContext) {
			return new MockHttpServletRequest(servletContext) {
				@Override
				public int getContentLength() {
					return -1;
				}

				@Override
				public long getContentLengthLong() {
					return -1;
				}

				@Override
				public String getParameter(String name) {
					try {
						getInputStream().readAllBytes();
					}
					catch (java.io.IOException exception) {
						throw new IllegalStateException(exception);
					}
					return super.getParameter(name);
				}
			};
		}
	}
}
