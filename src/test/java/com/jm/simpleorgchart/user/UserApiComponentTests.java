package com.jm.simpleorgchart.user;

import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = { "DELETE FROM app_user", "DELETE FROM team" },
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private TeamRepository teamRepository;

	private User administrator;

	@BeforeEach
	void createAdministrator() {
		jobRoleRepository.deleteAll();
		administrator = userRepository.saveAndFlush(User.provision(
				"Test Administrator", EmailAddress.of("test-admin@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void createsReadsUpdatesAndDeletesUser() throws Exception {
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Senior Software Engineer"));
		MvcResult createResult = perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Ada Lovelace", " Ada.Lovelace@Example.COM ", null, null, jobRole.getId(), "  External Partners Ltd  ", "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").value("ada.lovelace@example.com"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.teamId").isEmpty())
				.andExpect(jsonPath("$.jobRoleId").value(jobRole.getId().toString()))
				.andExpect(jsonPath("$.roles[0]").value("USER"))
				.andExpect(jsonPath("$.supplierName").value("External Partners Ltd"))
				.andReturn();
		UUID id = responseId(createResult);
		User manager = userRepository.saveAndFlush(User.create(
				"Manager", EmailAddress.of("manager@example.com"), null, null, jobRole, Set.of(UserRole.USER)));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));

		assertThat(id.version()).isEqualTo(7);
		perform(get("/api/users/{id}", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.email").value("ada.lovelace@example.com"))
				.andExpect(jsonPath("$.supplierName").value("External Partners Ltd"));

		perform(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Ada Byron",
						" ADA.LOVELACE@EXAMPLE.COM ",
						manager.getId(),
						team.getId(),
						jobRole.getId(),
						"   ",
						"[\"USER\", \"ADMIN\"]")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.fullName").value("Ada Byron"))
				.andExpect(jsonPath("$.email").value("ada.lovelace@example.com"))
				.andExpect(jsonPath("$.managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$.teamId").value(team.getId().toString()))
				.andExpect(jsonPath("$.jobRoleId").value(jobRole.getId().toString()))
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"))
				.andExpect(jsonPath("$.supplierName").isEmpty());
		assertThat(userRepository.findById(id).orElseThrow().getSupplierName()).isNull();

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isNoContent());
		perform(get("/api/users/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void blocksManagerDeletionUntilDirectReportsAreCleared() throws Exception {
		UUID managerId = create("manager-delete@example.com");
		UUID roleId = jobRoleId();
		MvcResult reportResult = perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Direct Report", "report@example.com", managerId, null, roleId, "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andReturn();
		UUID reportId = responseId(reportResult);

		perform(delete("/api/users/{id}", managerId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("USER_IN_USE"));
		assertThat(userRepository.existsById(managerId)).isTrue();
		assertThat(userRepository.existsById(reportId)).isTrue();

		perform(put("/api/users/{id}", reportId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Direct Report", "report@example.com", null, null, roleId, "[\"USER\"]")))
				.andExpect(status().isOk());
		perform(delete("/api/users/{id}", managerId)).andExpect(status().isNoContent());
		assertThat(userRepository.existsById(managerId)).isFalse();
	}

	@Test
	void allowsAdministratorToEditOwnNonSecurityFieldsWhileRetainingAdmin() throws Exception {
		UUID roleId = jobRoleId();
		perform(put("/api/users/{id}", administrator.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Updated Administrator",
						"updated-admin@example.com",
						null,
						null,
						roleId,
						"[\"USER\", \"ADMIN\"]")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Updated Administrator"))
				.andExpect(jsonPath("$.email").value("updated-admin@example.com"))
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"));

		User persisted = userRepository.findById(administrator.getId()).orElseThrow();
		assertThat(persisted.getFullName()).isEqualTo("Updated Administrator");
		assertThat(persisted.getEmail()).isEqualTo(EmailAddress.of("updated-admin@example.com"));
		assertThat(persisted.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void rejectsSelfDemotionAndPreservesAdministrator() throws Exception {
		UUID roleId = jobRoleId();
		perform(put("/api/users/{id}", administrator.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Demoted Administrator",
						"demoted-admin@example.com",
						null,
						null,
						roleId,
						"[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SELF_ADMIN_CHANGE_NOT_ALLOWED"));

		User persisted = userRepository.findById(administrator.getId()).orElseThrow();
		assertThat(persisted.getFullName()).isEqualTo("Test Administrator");
		assertThat(persisted.getEmail()).isEqualTo(EmailAddress.of("test-admin@example.com"));
		assertThat(persisted.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void rejectsSelfDeletionAndPreservesAdministrator() throws Exception {
		perform(delete("/api/users/{id}", administrator.getId()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SELF_ADMIN_CHANGE_NOT_ALLOWED"));

		User persisted = userRepository.findById(administrator.getId()).orElseThrow();
		assertThat(persisted.getFullName()).isEqualTo("Test Administrator");
		assertThat(persisted.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void allowsDemotingAnotherAdministratorWhenActingAdministratorRemains() throws Exception {
		UUID roleId = jobRoleId();
		User otherAdministrator = userRepository.saveAndFlush(User.provision(
				"Other Administrator",
				EmailAddress.of("other-admin@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));

		perform(put("/api/users/{id}", otherAdministrator.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Former Administrator",
						"other-admin@example.com",
						null,
						null,
						roleId,
						"[\"USER\"]")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roles[0]").value("USER"));

		assertThat(userRepository.findById(administrator.getId()).orElseThrow().getRoles())
				.containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(userRepository.findById(otherAdministrator.getId()).orElseThrow().getRoles())
				.containsExactly(UserRole.USER);
	}

	@Test
	void listsTheDefaultFullNamePage() throws Exception {
		List<UUID> createdIds = new ArrayList<>();
		createdIds.add(create("first@example.com"));
		createdIds.add(create("second@example.com"));
		createdIds.add(create("third@example.com"));
		createdIds.sort(Comparator.naturalOrder());

		MvcResult listResult = perform(get("/api/users"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.users", hasSize(4)))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(25))
				.andExpect(jsonPath("$.totalElements").value(4))
				.andExpect(jsonPath("$.totalPages").value(1))
				.andReturn();
		JsonNode response = jsonMapper.readTree(listResult.getResponse().getContentAsString());
		List<UUID> listedIds = new ArrayList<>();
		response.get("users").forEach(node -> listedIds.add(UUID.fromString(node.get("id").stringValue())));

		assertThat(listedIds).containsExactlyElementsOf(
				java.util.stream.Stream.concat(createdIds.stream(), java.util.stream.Stream.of(administrator.getId()))
						.toList());
	}

	@Test
	void appliesSuppliedPagingSearchSortAndHealthFilter() throws Exception {
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Paged Role"));
		List<User> people = new ArrayList<>();
		for (int index = 0; index < 27; index++) {
			people.add(User.create(
					"Person %02d".formatted(index),
					EmailAddress.of("person%02d@example.com".formatted(index)),
					null,
					null,
					role,
					Set.of(UserRole.USER)));
		}
		userRepository.saveAllAndFlush(people);

		perform(get("/api/users")
				.queryParam("page", "1")
				.queryParam("size", "25")
				.queryParam("sort", "email")
				.queryParam("direction", "asc")
				.queryParam("searchField", "email")
				.queryParam("query", "PERSON")
				.queryParam("healthFilter", "without-team"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.users", hasSize(2)))
				.andExpect(jsonPath("$.users[0].email").value("person25@example.com"))
				.andExpect(jsonPath("$.users[1].email").value("person26@example.com"))
				.andExpect(jsonPath("$.page").value(1))
				.andExpect(jsonPath("$.size").value(25))
				.andExpect(jsonPath("$.totalElements").value(27))
				.andExpect(jsonPath("$.totalPages").value(2));
	}

	@Test
	void searchesUsersByLiteralFullNameWithNarrowResponse() throws Exception {
		JobRole director = jobRoleRepository.saveAndFlush(JobRole.create("Director"));
		JobRole engineer = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));
		JobRole lead = jobRoleRepository.saveAndFlush(JobRole.create("Lead"));
		userRepository.saveAllAndFlush(List.of(
				searchUser("Alison Smith", "zeta@example.com", director),
				searchUser("alison smith", "alpha@example.com", null),
				searchUser("Malison Jones", "malison@example.com", engineer),
				searchUser("Li Wei", "li@example.com", null),
				searchUser("Team 100% Lead", "percent@example.com", lead),
				searchUser("Under_score Lead", "underscore@example.com", lead)));

		perform(get("/api/users/search").queryParam("query", "ALI"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(3)))
				.andExpect(jsonPath("$[0].*", hasSize(5)))
				.andExpect(jsonPath("$[0].email").value("alpha@example.com"))
				.andExpect(jsonPath("$[0].jobRoleId").isEmpty())
				.andExpect(jsonPath("$[0].jobRoleName").isEmpty())
				.andExpect(jsonPath("$[0].managerId").doesNotExist())
				.andExpect(jsonPath("$[0].teamId").doesNotExist())
				.andExpect(jsonPath("$[0].roles").doesNotExist())
				.andExpect(jsonPath("$[1].email").value("zeta@example.com"))
				.andExpect(jsonPath("$[1].jobRoleId").value(director.getId().toString()))
				.andExpect(jsonPath("$[1].jobRoleName").value("Director"))
				.andExpect(jsonPath("$[2].email").value("malison@example.com"))
				.andExpect(jsonPath("$[2].jobRoleId").value(engineer.getId().toString()))
				.andExpect(jsonPath("$[2].jobRoleName").value("Engineer"));

		perform(get("/api/users/search").queryParam("query", "Li "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].fullName").value("Li Wei"));
		perform(get("/api/users/search").queryParam("query", "100%"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].fullName").value("Team 100% Lead"));
		perform(get("/api/users/search").queryParam("query", "r_s"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].fullName").value("Under_score Lead"));
		perform(get("/api/users/search").queryParam("query", "Nobody"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void rejectsCaseInsensitiveDuplicateEmail() throws Exception {
		create("CaseSensitive@Example.COM");

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", " casesensitive@example.com ", null, null, jobRoleId(), "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
	}

	@Test
	void returnsNotFoundForMissingReadReplaceAndDelete() throws Exception {
		UUID missingId = UUID.randomUUID();

		perform(get("/api/users/{id}", missingId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		perform(put("/api/users/{id}", missingId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Missing", "missing@example.com", null, null, jobRoleId(), "[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		perform(delete("/api/users/{id}", missingId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void rejectsMalformedAndOversizedCreateInputWithStableBadRequest() throws Exception {
		assertInvalidRequest(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Invalid", "a..b@example.com", null, null, null, "[\"USER\"]")));
		assertInvalidRequest(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("N".repeat(201), "valid@example.com", null, null, null, "[\"USER\"]")));
	}

	@Test
	void rejectsOversizedReplaceInputWithStableBadRequest() throws Exception {
		UUID id = create("replace@example.com");

		assertInvalidRequest(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("N".repeat(201), "replace@example.com", null, null, null, "[\"USER\"]")));
	}

	@Test
	void rejectsInvalidRoleArraysWithoutMutatingPersistence() throws Exception {
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("No User", "no-user@example.com", null, null, null, "[\"ADMIN\"]")));
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate-role@example.com", null, null, null, "[\"USER\", \"USER\"]")));
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Null", "null-role@example.com", null, null, null, "[null]")));
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Unknown", "unknown-role@example.com", null, null, null, "[\"USER\", \"OWNER\"]")));
		perform(get("/api/users")).andExpect(jsonPath("$.users", hasSize(1)));
	}

	@Test
	void rejectsUnknownJobRoleWithoutCreatingUser() throws Exception {
		UUID missingJobRoleId = UUID.randomUUID();

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Unknown Role",
						"unknown-job-role@example.com",
						null,
						null,
						missingJobRoleId,
						"[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("JOB_ROLE_NOT_FOUND"));

		perform(get("/api/users")).andExpect(jsonPath("$.users", hasSize(1)));
	}

	@Test
	void rejectsUnknownJobRoleWithoutChangingExistingUser() throws Exception {
		UUID userId = create("existing@example.com");
		UUID originalJobRoleId = userRepository.findById(userId).orElseThrow().getJobRole().getId();
		UUID missingJobRoleId = UUID.randomUUID();

		perform(put("/api/users/{id}", userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Changed Name",
						"changed@example.com",
						null,
						null,
						missingJobRoleId,
						"[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("JOB_ROLE_NOT_FOUND"));

		perform(get("/api/users/{id}", userId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Example User"))
				.andExpect(jsonPath("$.email").value("existing@example.com"))
				.andExpect(jsonPath("$.jobRoleId").value(originalJobRoleId.toString()));
	}

	@Test
	void rejectsUnknownManagerAndTeamWithoutCreatingUsers() throws Exception {
		UUID missingManagerId = UUID.randomUUID();
		UUID missingTeamId = UUID.randomUUID();
		UUID roleId = jobRoleId();

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Unknown Manager",
						"unknown-manager@example.com",
						missingManagerId,
						null,
						roleId,
						"[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Unknown Team",
						"unknown-team@example.com",
						null,
						missingTeamId,
						roleId,
						"[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));

		perform(get("/api/users")).andExpect(jsonPath("$.users", hasSize(1)));
	}

	@Test
	void rejectsUnknownManagerAndTeamWithoutChangingExistingUser() throws Exception {
		UUID userId = create("existing@example.com");
		UUID roleId = userRepository.findById(userId).orElseThrow().getJobRole().getId();

		perform(put("/api/users/{id}", userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Changed Name",
						"changed@example.com",
						UUID.randomUUID(),
						null,
						roleId,
						"[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

		perform(put("/api/users/{id}", userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Changed Name",
						"changed@example.com",
						null,
						UUID.randomUUID(),
						roleId,
						"[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));

		perform(get("/api/users/{id}", userId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Example User"))
				.andExpect(jsonPath("$.email").value("existing@example.com"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.teamId").isEmpty());
	}

	@Test
	void rejectsDescendantAsManagerWithoutChangingAnyPersistedField() throws Exception {
		Team originalTeam = teamRepository.saveAndFlush(Team.create("Original Team", "#123456"));
		JobRole originalRole = jobRoleRepository.saveAndFlush(JobRole.create("Original Role"));
		User ancestor = userRepository.saveAndFlush(User.create(
				"Original Name",
				EmailAddress.of("ancestor@example.com"),
				null,
				originalTeam.getId(),
				originalRole,
				"Original Supplier",
				Set.of(UserRole.USER, UserRole.ADMIN)));
		User descendant = userRepository.saveAndFlush(User.create(
				"Descendant",
				EmailAddress.of("descendant@example.com"),
				ancestor.getId(),
				null,
				originalRole,
				Set.of(UserRole.USER)));
		Team changedTeam = teamRepository.saveAndFlush(Team.create("Changed Team", "#654321"));
		JobRole changedRole = jobRoleRepository.saveAndFlush(JobRole.create("Changed Role"));

		perform(put("/api/users/{id}", ancestor.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Changed Name",
						"changed@example.com",
						descendant.getId(),
						changedTeam.getId(),
						changedRole.getId(),
						"Changed Supplier",
						"[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("REPORTING_CYCLE"))
				.andExpect(jsonPath("$.message").value("Reporting line would create a cycle"))
				.andExpect(jsonPath("$.path").value("/api/users/" + ancestor.getId()));

		User persisted = userRepository.findById(ancestor.getId()).orElseThrow();
		assertThat(persisted.getFullName()).isEqualTo("Original Name");
		assertThat(persisted.getEmail()).isEqualTo(EmailAddress.of("ancestor@example.com"));
		assertThat(persisted.getManagerId()).isNull();
		assertThat(persisted.getTeamId()).isEqualTo(originalTeam.getId());
		assertThat(persisted.getJobRole().getId()).isEqualTo(originalRole.getId());
		assertThat(persisted.getSupplierName()).isEqualTo("Original Supplier");
		assertThat(persisted.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	private UUID create(String email) throws Exception {
		MvcResult result = perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Example User", email, null, null, jobRoleId(), "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andReturn();
		return responseId(result);
	}

	private UUID jobRoleId() {
		return jobRoleRepository.findAll().stream().findFirst()
				.orElseGet(() -> jobRoleRepository.saveAndFlush(JobRole.create("Default Role")))
				.getId();
	}

	private static String requestJson(String fullName, String email, UUID managerId, UUID teamId, UUID jobRoleId, String supplierName, String roles) {
		return """
				{
				  "fullName": "%s",
				  "email": "%s",
				  "managerId": %s,
				  "teamId": %s,
				  "jobRoleId": %s,
				  "supplierName": %s,
				  "roles": %s
				}
				""".formatted(fullName, email, jsonUuid(managerId), jsonUuid(teamId), jsonUuid(jobRoleId),
				supplierName == null ? "null" : "\"" + supplierName + "\"", roles);
	}

	private static User searchUser(String fullName, String email, JobRole jobRole) {
		return jobRole == null
				? User.provision(fullName, EmailAddress.of(email), Set.of(UserRole.USER))
				: User.create(fullName, EmailAddress.of(email), null, null, jobRole, Set.of(UserRole.USER));
	}

	private static String jsonUuid(UUID value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private void assertInvalidRequest(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		perform(request)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	private ResultActions perform(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		Instant now = Instant.parse("2026-10-18T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "test-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				administrator.getId(), new DefaultOidcUser(Set.of(), idToken));
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal)).with(csrf()));
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").stringValue());
	}

	private static String requestJson(
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			String roles) {
		return """
				{
				  "fullName": "%s",
				  "email": "%s",
				  "managerId": %s,
				  "teamId": %s,
				  "jobRoleId": %s,
				  "roles": %s
				}
				""".formatted(
				fullName,
				email,
				managerId == null ? "null" : "\"" + managerId + "\"",
				teamId == null ? "null" : "\"" + teamId + "\"",
				jobRoleId == null ? "null" : "\"" + jobRoleId + "\"",
				roles);
	}
}
