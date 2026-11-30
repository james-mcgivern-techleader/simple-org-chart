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
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, job_role_id = NULL, team_id = NULL, step = 'COMPLETE' WHERE id = 1",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserApiComponentTests extends PostgresIntegrationTest {

	@Autowired MockMvc mockMvc;
	@Autowired JsonMapper jsonMapper;
	@Autowired UserRepository users;
	@Autowired UserService userService;
	@Autowired PositionRepository positions;
	@Autowired JobRoleRepository roles;

	private User administrator;
	private JobRole role;

	@BeforeEach
	void createAdministrator() {
		role = roles.saveAndFlush(JobRole.create("API Role " + UUID.randomUUID()));
		Position administratorPosition = positions.saveAndFlush(Position.create(null, null, role));
		administrator = users.saveAndFlush(User.create(
				"Test Administrator", EmailAddress.of("test-admin@example.com"), administratorPosition.getId(),
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void createReplaceReadAndDeleteUseVacantPositionsAndPreservePositionRecords() throws Exception {
		Position first = vacancy();
		Position second = vacancy();

		MvcResult created = perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(request("Created Person", "created@example.com", first.getId(), "Supplier", "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.*", hasSize(6)))
				.andExpect(jsonPath("$.positionId").value(first.getId().toString()))
				.andExpect(jsonPath("$.managerId").doesNotExist())
				.andExpect(jsonPath("$.teamId").doesNotExist())
				.andExpect(jsonPath("$.jobRoleId").doesNotExist())
				.andReturn();
		UUID userId = responseId(created);

		perform(put("/api/users/{id}", userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(request("Moved Person", "moved@example.com", second.getId(), null, "[\"USER\"]")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(userId.toString()))
				.andExpect(jsonPath("$.positionId").value(second.getId().toString()));
		perform(get("/api/users/{id}", userId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Moved Person"));

		perform(delete("/api/users/{id}", userId)).andExpect(status().isNoContent());

		assertThat(users.findById(userId)).isEmpty();
		assertThat(positions.findAllById(Set.of(first.getId(), second.getId()))).hasSize(2);
	}

	@Test
	void createAndReplaceRejectMissingOrOccupiedPositionsWithoutMutatingUsers() throws Exception {
		Position occupied = vacancy();
		Position original = vacancy();
		User occupant = users.saveAndFlush(User.create(
				"Occupant", EmailAddress.of("occupant@example.com"), occupied.getId(), Set.of(UserRole.USER)));
		User target = users.saveAndFlush(User.create(
				"Target", EmailAddress.of("target@example.com"), original.getId(), Set.of(UserRole.USER)));
		long countBefore = users.count();

		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(request("Conflict", "conflict@example.com", occupied.getId(), null, "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_OCCUPIED"));
		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(request("Missing", "missing@example.com", UUID.randomUUID(), null, "[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POSITION_NOT_FOUND"));
		perform(put("/api/users/{id}", target.getId()).contentType(MediaType.APPLICATION_JSON)
				.content(request("Changed", "changed@example.com", occupied.getId(), null, "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_OCCUPIED"));
		perform(put("/api/users/{id}", target.getId()).contentType(MediaType.APPLICATION_JSON)
				.content(request("Changed", "changed@example.com", UUID.randomUUID(), null, "[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POSITION_NOT_FOUND"));

		assertThat(users.count()).isEqualTo(countBefore);
		assertThat(users.findById(occupant.getId()).orElseThrow().getPositionId()).isEqualTo(occupied.getId());
		User unchanged = users.findById(target.getId()).orElseThrow();
		assertThat(unchanged.getFullName()).isEqualTo("Target");
		assertThat(unchanged.getEmail()).isEqualTo(EmailAddress.of("target@example.com"));
		assertThat(unchanged.getPositionId()).isEqualTo(original.getId());
	}

	@Test
	void listAndSearchResponsesAreNarrowAndExposePositionIdWithoutUserOwnedStructure() throws Exception {
		Position position = vacancy();
		userService.create(new UserCommand("Search Target", "target@example.com", position.getId(), Set.of(UserRole.USER)));

		perform(get("/api/users").queryParam("searchField", "fullName").queryParam("query", "Search Target"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.users", hasSize(1)))
				.andExpect(jsonPath("$.users[0].*", hasSize(6)))
				.andExpect(jsonPath("$.users[0].positionId").value(position.getId().toString()))
				.andExpect(jsonPath("$.users[0].managerId").doesNotExist())
				.andExpect(jsonPath("$.users[0].teamId").doesNotExist())
				.andExpect(jsonPath("$.users[0].jobRoleId").doesNotExist());
		perform(get("/api/users/search").queryParam("query", "TARGET"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].*", hasSize(4)))
				.andExpect(jsonPath("$[0].positionId").value(position.getId().toString()))
				.andExpect(jsonPath("$[0].roles").doesNotExist())
				.andExpect(jsonPath("$[0].supplierName").doesNotExist());
	}

	@Test
	void invalidRolesAndAdministratorSelfChangesRemainRejectedWithoutMutation() throws Exception {
		Position vacancy = vacancy();
		long countBefore = users.count();

		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(request("No User Role", "invalid@example.com", vacancy.getId(), null, "[\"ADMIN\"]")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(request("Duplicate Role", "duplicate@example.com", vacancy.getId(), null,
						"[\"USER\",\"USER\"]")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(request("Null Role", "null@example.com", vacancy.getId(), null, "[null]")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(request("Unknown Role", "unknown@example.com", vacancy.getId(), null,
						"[\"USER\",\"OWNER\"]")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(put("/api/users/{id}", administrator.getId()).contentType(MediaType.APPLICATION_JSON)
				.content(request("Demoted", "demoted@example.com", administrator.getPositionId(), null, "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SELF_ADMIN_CHANGE_NOT_ALLOWED"));
		perform(delete("/api/users/{id}", administrator.getId()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SELF_ADMIN_CHANGE_NOT_ALLOWED"));

		assertThat(users.count()).isEqualTo(countBefore);
		User unchanged = users.findById(administrator.getId()).orElseThrow();
		assertThat(unchanged.getFullName()).isEqualTo("Test Administrator");
		assertThat(unchanged.getEmail()).isEqualTo(EmailAddress.of("test-admin@example.com"));
		assertThat(unchanged.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	private Position vacancy() {
		return positions.saveAndFlush(Position.create(null, null, role));
	}

	private ResultActions perform(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		Instant now = Instant.parse("2026-11-25T12:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "test-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				administrator.getId(), new DefaultOidcUser(Set.of(), token));
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal)).with(csrf()));
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").stringValue());
	}

	private static String request(String name, String email, UUID positionId, String supplier, String roleJson) {
		return """
				{
				  "fullName": "%s",
				  "email": "%s",
				  "positionId": "%s",
				  "supplierName": %s,
				  "roles": %s
				}
				""".formatted(name, email, positionId, supplier == null ? "null" : "\"" + supplier + "\"", roleJson);
	}
}
