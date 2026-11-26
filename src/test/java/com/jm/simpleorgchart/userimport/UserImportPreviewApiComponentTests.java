package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ConfiguredApplicationTest
@Sql(statements = {
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role",
		"UPDATE application_setup SET organisation_revision = 0 WHERE id = 1"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportPreviewApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private com.jm.simpleorgchart.position.PositionRepository positionRepository;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private TeamService teamService;

	private JobRole currentRole;
	private User administrator;

	@BeforeEach
	void setUp() {
		currentRole = jobRoleRepository.saveAndFlush(JobRole.create("Current Role"));
		administrator = userRepository.saveAndFlush(ImportTestFixtures.createUser(positionRepository,
				"Preview Administrator",
				EmailAddress.of("preview-admin@example.com"),
				null,
				null,
				currentRole,
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void createsHeaderAndDataPreviewsUsingHeaderAndPositionalMappings() throws Exception {
		MockHttpSession headerSession = new MockHttpSession();
		mockMvc.perform(create(headerSession,
				"First,Last,Email,Role,Admin\nAda,Lovelace,ada@example.com,Engineer,false\n",
				settings("HEADER", "{First} {Last}", "#{3}", "#{4}", "Admin", "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/user-import-previews/")))
				.andExpect(header().exists("ETag"))
				.andExpect(jsonPath("$.firstRow").value("HEADER"))
				.andExpect(jsonPath("$.mappings.isAdminColumn").value("Admin"))
				.andExpect(jsonPath("$.mappings.fixedIsAdmin").isEmpty())
				.andExpect(jsonPath("$.valid").value(true))
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.rows", hasSize(1)))
				.andExpect(jsonPath("$.rows[0].recordNumber").value(2))
				.andExpect(jsonPath("$.rows[0].action").value("CREATE"))
				.andExpect(jsonPath("$.rows[0].values.fullName").value("Ada Lovelace"))
				.andExpect(jsonPath("$.rows[0].values.email").value("ada@example.com"))
				.andExpect(jsonPath("$.rows[0].values.jobRoleName").value("Engineer"))
				.andExpect(jsonPath("$.summary.totalRows").value(1))
				.andExpect(jsonPath("$.summary.createRows").value(1))
				.andExpect(jsonPath("$.summary.newJobRoles").value(1))
				.andExpect(jsonPath("$.summary.proposedAdministratorCount").value(1))
				.andExpect(jsonPath("$.newTeams").isEmpty())
				.andExpect(jsonPath("$.newJobRoles[0].name").value("Engineer"))
				.andExpect(jsonPath("$.newJobRoles[0].referencedRowCount").value(1));

		MockHttpSession dataSession = new MockHttpSession();
		mockMvc.perform(create(dataSession,
				"Grace,Hopper,grace@example.com,Admiral,false\n",
				settings("DATA", "#{1} #{2}", "#{3}", "#{4}", "#{5}", "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.firstRow").value("DATA"))
				.andExpect(jsonPath("$.valid").value(true))
				.andExpect(jsonPath("$.rows[0].recordNumber").value(1))
				.andExpect(jsonPath("$.rows[0].values.fullName").value("Grace Hopper"))
				.andExpect(jsonPath("$.rows[0].values.email").value("grace@example.com"));
	}

	@Test
	void projectsOnlyApplicableCatalogueReferenceCountsAcrossRevalidation() throws Exception {
		String settings = """
				{
				  "firstRow": "HEADER",
				  "mappings": {
				    "fullNameTemplate": "{Name}",
				    "emailTemplate": "{Email}",
				    "jobRoleNameTemplate": "{Role}",
				    "managerEmailTemplate": "{Manager}",
				    "teamNameTemplate": "{Team}",
				    "supplierNameTemplate": null,
				    "isAdminColumn": "Admin"
				  },
				  "existingEmailStrategy": "ERROR"
				}
				""";
		MockHttpSession session = new MockHttpSession();
		MvcResult created = mockMvc.perform(create(session, """
				Name,Email,Role,Manager,Team,Admin
				First,first@example.com,New Role,missing@example.com,New Team,false
				Second,second@example.com,new role,, new team ,true
				""", settings))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.newTeams", hasSize(1)))
				.andExpect(jsonPath("$.newTeams[0].name").value("New Team"))
				.andExpect(jsonPath("$.newTeams[0].colour").value("#ffffff"))
				.andExpect(jsonPath("$.newTeams[0].referencedRowCount").value(1))
				.andExpect(jsonPath("$.newJobRoles", hasSize(1)))
				.andExpect(jsonPath("$.newJobRoles[0].name").value("New Role"))
				.andExpect(jsonPath("$.newJobRoles[0].referencedRowCount").value(1))
				.andExpect(jsonPath("$.summary.proposedAdministratorCount").value(2))
				.andReturn();

		mockMvc.perform(post("/api/user-import-previews/{id}/revalidations", responseId(created))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.newTeams[0].referencedRowCount").value(1))
				.andExpect(jsonPath("$.newJobRoles[0].referencedRowCount").value(1))
				.andExpect(jsonPath("$.summary.proposedAdministratorCount").value(2));
	}

	@Test
	void supportsFixedAdministratorModesAndSanitizesMappingConflicts() throws Exception {
		mockMvc.perform(create(new MockHttpSession(),
				"Name,Email,Role\nAda,ada@example.com,Engineer\n",
				settingsWithFixed("HEADER", "{Name}", "{Email}", "{Role}", null, true, "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(true))
				.andExpect(jsonPath("$.rows[0].values.isAdmin").value(true))
				.andExpect(jsonPath("$.mappings.isAdminColumn").isEmpty())
				.andExpect(jsonPath("$.mappings.fixedIsAdmin").value(true));

		mockMvc.perform(create(new MockHttpSession(),
				"Name,Email,Role,Admin\nAda,ada@example.com,Engineer,true\n",
				settingsWithFixed("HEADER", "{Name}", "{Email}", "{Role}", "Admin", false, "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.errors", hasSize(1)))
				.andExpect(jsonPath("$.errors[0].code").value("MULTIPLE_ADMINISTRATOR_MAPPINGS"))
				.andExpect(jsonPath("$.errors[0].message")
						.value("Administrator mapping must use either a source column or a fixed value"))
				.andExpect(jsonPath("$.errors[0].sourceHeader").isEmpty())
				.andExpect(jsonPath("$.errors[0].sourceColumn").isEmpty())
				.andExpect(jsonPath("$.mappings.isAdminColumn").value("Admin"))
				.andExpect(jsonPath("$.mappings.fixedIsAdmin").value(false));

		mockMvc.perform(create(new MockHttpSession(),
				"Name,Email,Role\nAda,ada@example.com,Engineer\n",
				settings("HEADER", "{Name}", "{Email}", "{Role}", null, "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.errors", hasSize(1)))
				.andExpect(jsonPath("$.errors[0].code").value("MISSING_MAPPING"))
				.andExpect(jsonPath("$.mappings.isAdminColumn").isEmpty())
				.andExpect(jsonPath("$.mappings.fixedIsAdmin").isEmpty());
	}

	@Test
	void invalidRowsRetainValidSiblingActionsOverwriteFieldsErrorsAndSummaries() throws Exception {
		User existing = userRepository.saveAndFlush(ImportTestFixtures.createUser(positionRepository,
				"Existing Name", EmailAddress.of("existing@example.com"), null, null, currentRole,
				Set.of(UserRole.USER)));

		mockMvc.perform(create(new MockHttpSession(), """
				Name,Email,Role,Admin
				Replacement,existing@example.com,New Role,true
				Valid New,new@example.com,New Role,false
				Broken,not-an-email,New Role,false
				""", settings("HEADER", "{Name}", "{Email}", "{Role}", "Admin", "REPLACE")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.confirmable").value(false))
				.andExpect(jsonPath("$.revalidatable").value(true))
				.andExpect(jsonPath("$.rows", hasSize(3)))
				.andExpect(jsonPath("$.rows[0].action").value("REPLACE"))
				.andExpect(jsonPath("$.rows[0].existingUserId").value(existing.getId().toString()))
				.andExpect(jsonPath("$.rows[0].overwriteFields",
						containsInAnyOrder("FULL_NAME", "JOB_ROLE", "ADMINISTRATOR")))
				.andExpect(jsonPath("$.rows[1].action").value("CREATE"))
				.andExpect(jsonPath("$.rows[2].action").value("INVALID"))
				.andExpect(jsonPath("$.rows[2].errorCodes[0]").value("INVALID_EMAIL"))
				.andExpect(jsonPath("$.errors", hasSize(1)))
				.andExpect(jsonPath("$.errors[0].recordNumber").value(4))
				.andExpect(jsonPath("$.errors[0].field").value("EMAIL"))
				.andExpect(jsonPath("$.errors[0].code").value("INVALID_EMAIL"))
				.andExpect(jsonPath("$.summary.totalRows").value(3))
				.andExpect(jsonPath("$.summary.createRows").value(1))
				.andExpect(jsonPath("$.summary.replaceRows").value(1))
				.andExpect(jsonPath("$.summary.invalidRows").value(1))
				.andExpect(jsonPath("$.summary.overwriteRows").value(1))
				.andExpect(jsonPath("$.summary.errorCount").value(1))
				.andExpect(jsonPath("$.summary.newJobRoles").value(1));
	}

	@Test
	void distinguishesParsedMappingFailuresFromStructuralRejections() throws Exception {
		MockHttpSession parsedSession = new MockHttpSession();
		mockMvc.perform(create(parsedSession,
				"Name,Email,Role,Admin\nAda,ada@example.com,Engineer,false\n",
				settings("HEADER", null, "{Email}", "{Role}", "Admin", "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.rows").isEmpty())
				.andExpect(jsonPath("$.errors[0].phase").value("MAPPING"))
				.andExpect(jsonPath("$.errors[0].code").value("MISSING_MAPPING"))
				.andExpect(jsonPath("$.capturedOrganisationRevision").isNumber())
				.andExpect(jsonPath("$.currentOrganisationRevision").isNumber())
				.andExpect(jsonPath("$.revalidatable").value(true));

		MockHttpSession structuralSession = new MockHttpSession();
		MvcResult structural = mockMvc.perform(create(structuralSession,
				"Name,Email,Role,Admin\n",
				settings("HEADER", "{Name}", "{Email}", "{Role}", "Admin", "ERROR")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.confirmed").value(false))
				.andExpect(jsonPath("$.capturedOrganisationRevision").isEmpty())
				.andExpect(jsonPath("$.currentOrganisationRevision").isEmpty())
				.andExpect(jsonPath("$.revalidatable").value(false))
				.andExpect(jsonPath("$.errors[0].code").value("NO_DATA_ROWS"))
				.andReturn();
		UUID id = responseId(structural);

		mockMvc.perform(post("/api/user-import-previews/{id}/revalidations", id)
				.session(structuralSession).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_REVALIDATABLE"));
	}

	@Test
	void newerCreatesAndRevalidationsReplaceThePriorSessionResourceWithUuidV7Ids() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult first = mockMvc.perform(validCreate(session, "first@example.com"))
				.andExpect(status().isCreated()).andReturn();
		UUID firstId = responseId(first);
		MvcResult second = mockMvc.perform(validCreate(session, "second@example.com"))
				.andExpect(status().isCreated()).andReturn();
		UUID secondId = responseId(second);

		assertThat(firstId.version()).isEqualTo(7);
		assertThat(secondId.version()).isEqualTo(7);
		assertThat(secondId).isNotEqualTo(firstId);
		mockMvc.perform(get("/api/user-import-previews/{id}", firstId)
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"));

		MvcResult revalidated = mockMvc.perform(post("/api/user-import-previews/{id}/revalidations", secondId)
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.stale").value(false))
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();
		UUID revalidatedId = responseId(revalidated);
		assertThat(revalidatedId.version()).isEqualTo(7);
		assertThat(revalidatedId).isNotEqualTo(secondId);
		mockMvc.perform(get("/api/user-import-previews/{id}", secondId)
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isNotFound());
	}

	@Test
	void createAndRevalidationAlwaysProduceUnconfirmedPreviews() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = mockMvc.perform(validCreate(session, "confirmation-state@example.com"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.confirmed").value(false))
				.andExpect(jsonPath("$.confirmable").value(true))
				.andReturn();

		mockMvc.perform(post("/api/user-import-previews/{id}/revalidations", responseId(created))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.confirmed").value(false))
				.andExpect(jsonPath("$.confirmable").value(true));
	}

	@Test
	void hidesPreviewIdsAcrossSessionsAndActorsWithIndistinguishableNotFoundResponses() throws Exception {
		MockHttpSession ownerSession = new MockHttpSession();
		UUID id = responseId(mockMvc.perform(validCreate(ownerSession, "private@example.com"))
				.andExpect(status().isCreated()).andReturn());
		User otherAdministrator = userRepository.saveAndFlush(ImportTestFixtures.createUser(positionRepository,
				"Other Administrator", EmailAddress.of("other-admin@example.com"), null, null, currentRole,
				Set.of(UserRole.USER, UserRole.ADMIN)));
		String crossSessionGet = mockMvc.perform(get("/api/user-import-previews/{id}", id)
				.session(new MockHttpSession()).with(localLogin(administrator)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();
		String crossActorGet = mockMvc.perform(get("/api/user-import-previews/{id}", id)
				.session(ownerSession).with(localLogin(otherAdministrator)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();
		String crossSessionRevalidation = mockMvc.perform(
				post("/api/user-import-previews/{id}/revalidations", id)
						.session(new MockHttpSession()).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();
		String crossActorRevalidation = mockMvc.perform(
				post("/api/user-import-previews/{id}/revalidations", id)
						.session(ownerSession).with(localLogin(otherAdministrator)).with(csrf()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();

		mockMvc.perform(validCreate(ownerSession, "replacement-private@example.com"))
				.andExpect(status().isCreated());
		String getBaseline = mockMvc.perform(get("/api/user-import-previews/{id}", id)
				.session(ownerSession).with(localLogin(administrator)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();
		String revalidationBaseline = mockMvc.perform(
				post("/api/user-import-previews/{id}/revalidations", id)
						.session(ownerSession).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_IMPORT_PREVIEW_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();

		assertThat(crossSessionGet).isEqualTo(getBaseline);
		assertThat(crossActorGet).isEqualTo(getBaseline);
		assertThat(crossSessionRevalidation).isEqualTo(revalidationBaseline);
		assertThat(crossActorRevalidation).isEqualTo(revalidationBaseline);
	}

	@Test
	void organisationChangesMakeTheRepresentationStaleAndRevalidationCapturesTheLatestRevision() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult created = mockMvc.perform(validCreate(session, "stale@example.com"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.stale").value(false))
				.andReturn();
		JsonNode createdBody = jsonMapper.readTree(created.getResponse().getContentAsByteArray());
		UUID createdId = UUID.fromString(createdBody.get("id").stringValue());
		String createdEtag = created.getResponse().getHeader("ETag");
		JsonNode createdRows = createdBody.get("rows");

		teamService.create("Mutation Team", "#123abc");

		MvcResult stale = mockMvc.perform(get("/api/user-import-previews/{id}", createdId)
				.session(session).with(localLogin(administrator)).header("If-None-Match", createdEtag))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.stale").value(true))
				.andExpect(jsonPath("$.confirmable").value(false))
				.andReturn();
		String staleEtag = stale.getResponse().getHeader("ETag");
		assertThat(staleEtag).isNotEqualTo(createdEtag);
		assertThat(jsonMapper.readTree(stale.getResponse().getContentAsByteArray()).get("rows"))
				.isEqualTo(createdRows);

		mockMvc.perform(get("/api/user-import-previews/{id}", createdId)
				.session(session).with(localLogin(administrator)).header("If-None-Match", staleEtag))
				.andExpect(status().isNotModified())
				.andExpect(header().string("ETag", staleEtag))
				.andExpect(content().string(""));

		MvcResult revalidated = mockMvc.perform(post("/api/user-import-previews/{id}/revalidations", createdId)
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.stale").value(false))
				.andExpect(jsonPath("$.confirmable").value(true))
				.andExpect(jsonPath("$.capturedOrganisationRevision")
						.value(createdBody.get("capturedOrganisationRevision").longValue() + 1))
				.andExpect(jsonPath("$.currentOrganisationRevision")
						.value(createdBody.get("capturedOrganisationRevision").longValue() + 1))
				.andReturn();
		assertThat(responseId(revalidated)).isNotEqualTo(createdId);
	}

	@Test
	void malformedDuplicateMissingAndUnexpectedMultipartPartsLeaveTheCurrentPreviewUnchanged() throws Exception {
		MockHttpSession session = new MockHttpSession();
		UUID currentId = responseId(mockMvc.perform(validCreate(session, "unchanged@example.com"))
				.andExpect(status().isCreated()).andReturn());
		MockMultipartFile file = csv("Name,Email,Role,Admin\nOther,other@example.com,Current Role,false\n");
		MockMultipartFile settings = settingsPart(settings(
				"HEADER", "{Name}", "{Email}", "{Role}", "Admin", "ERROR"));

		mockMvc.perform(multipart("/api/user-import-previews").file(file)
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{".getBytes(StandardCharsets.UTF_8)))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isBadRequest());
		assertCurrentPreview(session, currentId);
		mockMvc.perform(multipart("/api/user-import-previews").file(file).file(file).file(settings)
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isBadRequest());
		assertCurrentPreview(session, currentId);
		mockMvc.perform(multipart("/api/user-import-previews").file(file)
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isBadRequest());
		assertCurrentPreview(session, currentId);
		mockMvc.perform(multipart("/api/user-import-previews").file(file).file(settings)
				.file(new MockMultipartFile("unexpected", new byte[] {1}))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isBadRequest());
		assertCurrentPreview(session, currentId);
		mockMvc.perform(multipart("/api/user-import-previews").file(file).file(settings)
				.part(new MockPart("unexpected", "ordinary value".getBytes(StandardCharsets.UTF_8)))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isBadRequest());
		assertCurrentPreview(session, currentId);
		MockPart duplicateSettings = new MockPart(
				"settings", null,
				settings("HEADER", "{Name}", "{Email}", "{Role}", "Admin", "ERROR")
						.getBytes(StandardCharsets.UTF_8));
		duplicateSettings.getHeaders().setContentType(MediaType.APPLICATION_JSON);
		mockMvc.perform(multipart("/api/user-import-previews").file(file).file(settings)
				.part(duplicateSettings)
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isBadRequest());
		assertCurrentPreview(session, currentId);
	}

	private void assertCurrentPreview(MockHttpSession session, UUID currentId) throws Exception {
		mockMvc.perform(get("/api/user-import-previews/{id}", currentId)
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(currentId.toString()));
	}

	private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder validCreate(
			MockHttpSession session,
			String email) {
		return create(session,
				"Name,Email,Role,Admin\nImported," + email + ",Current Role,false\n",
				settings("HEADER", "{Name}", "{Email}", "{Role}", "Admin", "ERROR"));
	}

	private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder create(
			MockHttpSession session,
			String csv,
			String settings) {
		return multipart("/api/user-import-previews")
				.file(csv(csv))
				.file(settingsPart(settings))
				.session(session)
				.with(localLogin(administrator))
				.with(csrf());
	}

	private static MockMultipartFile csv(String value) {
		return new MockMultipartFile("file", "users.csv", "text/csv",
				value.getBytes(StandardCharsets.UTF_8));
	}

	private static MockMultipartFile settingsPart(String value) {
		return new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
				value.getBytes(StandardCharsets.UTF_8));
	}

	private static String settings(
			String firstRow,
			String fullName,
			String email,
			String jobRole,
			String isAdmin,
			String strategy) {
		return """
				{
				  "firstRow": "%s",
				  "mappings": {
				    "fullNameTemplate": %s,
				    "emailTemplate": %s,
				    "jobRoleNameTemplate": %s,
				    "managerEmailTemplate": null,
				    "teamNameTemplate": null,
				    "supplierNameTemplate": null,
				    "isAdminColumn": %s
				  },
				  "existingEmailStrategy": "%s"
				}
				""".formatted(firstRow, jsonString(fullName), jsonString(email), jsonString(jobRole),
				jsonString(isAdmin), strategy);
	}

	private static String settingsWithFixed(
			String firstRow,
			String fullName,
			String email,
			String jobRole,
			String isAdmin,
			Boolean fixedIsAdmin,
			String strategy) {
		return """
				{
				  "firstRow": "%s",
				  "mappings": {
				    "fullNameTemplate": %s,
				    "emailTemplate": %s,
				    "jobRoleNameTemplate": %s,
				    "managerEmailTemplate": null,
				    "teamNameTemplate": null,
				    "supplierNameTemplate": null,
				    "isAdminColumn": %s,
				    "fixedIsAdmin": %s
				  },
				  "existingEmailStrategy": "%s"
				}
				""".formatted(firstRow, jsonString(fullName), jsonString(email), jsonString(jobRole),
				jsonString(isAdmin), fixedIsAdmin, strategy);
	}

	private static String jsonString(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsByteArray())
				.get("id").stringValue());
	}

	private static RequestPostProcessor localLogin(User user) {
		Instant now = Instant.parse("2026-10-29T10:00:00Z");
		OidcIdToken token = new OidcIdToken("preview-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		LocalOidcUser principal = new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), token));
		return oidcLogin().oidcUser(principal);
	}
}
