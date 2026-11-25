package com.jm.simpleorgchart.position;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, job_role_id = NULL, team_id = NULL, "
				+ "step = 'COMPLETE', organisation_revision = 0 WHERE id = 1",
		"DELETE FROM app_user",
		"DELETE FROM org_position",
		"DELETE FROM team",
		"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class PositionApiComponentTests extends PostgresIntegrationTest {

	@Autowired MockMvc mockMvc;
	@Autowired JsonMapper jsonMapper;
	@Autowired JdbcTemplate jdbc;
	@Autowired EntityManagerFactory entityManagerFactory;
	@Autowired PositionRepository positions;
	@Autowired UserRepository users;
	@Autowired TeamRepository teams;
	@Autowired JobRoleRepository roles;

	private User administrator;
	private JobRole role;

	@BeforeEach
	void createAdministrator() {
		role = roles.saveAndFlush(JobRole.create("API Role " + UUID.randomUUID()));
		Position administratorPosition = position(null, null, role);
		administrator = users.saveAndFlush(User.create(
				"Test Administrator", EmailAddress.of("test-admin@example.com"), administratorPosition.getId(),
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void userReadsAndAdministratorCreatesReplacesAndDeletesWithServerUuidV7() throws Exception {
		Team team = teams.saveAndFlush(Team.create("Platform", "#123456"));
		Position manager = position(null, team.getId(), role);
		User reader = user("Reader", "reader@example.com", position(null, null, role), Set.of(UserRole.USER));

		MvcResult created = performAs(administrator, post("/api/positions")
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(manager.getId(), team.getId(), role.getId())))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.*", hasSize(5)))
				.andExpect(jsonPath("$.managerPositionId").value(manager.getId().toString()))
				.andExpect(jsonPath("$.teamId").value(team.getId().toString()))
				.andExpect(jsonPath("$.jobRoleId").value(role.getId().toString()))
				.andExpect(jsonPath("$.occupant").value(org.hamcrest.Matchers.nullValue()))
				.andReturn();
		UUID createdId = responseId(created);
		assertThat(createdId.version()).isEqualTo(7);
		assertThat(created.getResponse().getHeader("Location")).isEqualTo("/api/positions/" + createdId);

		performAs(reader, get("/api/positions/{id}", createdId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(createdId.toString()));
		performAs(reader, get("/api/positions"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(4)));

		performAs(administrator, put("/api/positions/{id}", createdId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(null, null, role.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.managerPositionId").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.teamId").value(org.hamcrest.Matchers.nullValue()));

		performAs(reader, post("/api/positions")
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(null, null, role.getId())))
				.andExpect(status().isForbidden());
		performAsWithoutCsrf(administrator, delete("/api/positions/{id}", createdId))
				.andExpect(status().isForbidden());
		assertThat(positions.findById(createdId)).isPresent();

		performAs(administrator, delete("/api/positions/{id}", createdId))
				.andExpect(status().isNoContent());
		assertThat(positions.findById(createdId)).isEmpty();
	}

	@Test
	void listQueryCountIsConstantAndMapsOccupiedAndVacantPositionsInUuidOrder() throws Exception {
		Position occupied = position(null, null, role);
		User occupant = user("Listed Person", "listed@example.com", occupied, Set.of(UserRole.USER));
		Position vacant = position(null, null, role);

		ListResult initial = listWithQueryCount();
		assertPositionRow(initial.body(), occupied.getId(), occupant);
		assertPositionRow(initial.body(), vacant.getId(), null);
		assertUuidOrder(initial.body());

		for (int index = 0; index < 12; index++) {
			position(null, null, role);
		}

		ListResult expanded = listWithQueryCount();
		assertThat(expanded.queryCount()).isEqualTo(initial.queryCount());
		assertPositionRow(expanded.body(), occupied.getId(), occupant);
		assertPositionRow(expanded.body(), vacant.getId(), null);
		assertUuidOrder(expanded.body());
	}

	@Test
	void replacementValidatesReferencesSelfManagementAndReportingCyclesWithoutMutation() throws Exception {
		Position root = position(null, null, role);
		Position child = position(root.getId(), null, role);
		UUID missing = UUID.randomUUID();

		performAs(administrator, put("/api/positions/{id}", root.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(root.getId(), null, role.getId())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		performAs(administrator, put("/api/positions/{id}", root.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(child.getId(), null, role.getId())))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_REPORTING_CYCLE"));
		performAs(administrator, put("/api/positions/{id}", root.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(missing, null, role.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POSITION_NOT_FOUND"));
		performAs(administrator, put("/api/positions/{id}", root.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(null, missing, role.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
		performAs(administrator, put("/api/positions/{id}", root.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(request(null, null, missing)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("JOB_ROLE_NOT_FOUND"));
		performAs(administrator, put("/api/positions/{id}", root.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"managerPositionId\":null,\"teamId\":null,\"jobRoleId\":null}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		Position unchanged = positions.findById(root.getId()).orElseThrow();
		assertThat(unchanged.getManagerPositionId()).isNull();
		assertThat(unchanged.getTeamId()).isNull();
		assertThat(unchanged.getJobRole().getId()).isEqualTo(role.getId());
	}

	@Test
	void assignmentIsIdempotentAndMovingPreservesTheVacantFormerPositionAndItsReports() throws Exception {
		Position former = position(null, null, role);
		Position report = position(former.getId(), null, role);
		Position destination = position(null, null, role);
		User occupant = user("Person", "person@example.com", former, Set.of(UserRole.USER));
		long before = revision();

		performAs(administrator, put("/api/positions/{id}/occupant", destination.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(occupantRequest(occupant.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.occupant.*", hasSize(3)))
				.andExpect(jsonPath("$.occupant.id").value(occupant.getId().toString()))
				.andExpect(jsonPath("$.occupant.fullName").value("Person"))
				.andExpect(jsonPath("$.occupant.email").value("person@example.com"));

		assertThat(users.findByPositionId(former.getId())).isEmpty();
		assertThat(positions.findById(former.getId())).isPresent();
		assertThat(positions.findById(report.getId()).orElseThrow().getManagerPositionId())
				.isEqualTo(former.getId());
		assertThat(revision()).isEqualTo(before + 1);

		performAs(administrator, put("/api/positions/{id}/occupant", destination.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(occupantRequest(occupant.getId())))
				.andExpect(status().isOk());
		assertThat(revision()).isEqualTo(before + 1);
		performAs(administrator, get("/api/positions/{id}", former.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.occupant").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void deletionDistinguishesOccupiedAndReportingPositionsAndDeletesOnlyAVacantLeaf() throws Exception {
		Position occupied = position(null, null, role);
		user("Occupant", "occupant@example.com", occupied, Set.of(UserRole.USER));
		Position manager = position(null, null, role);
		Position report = position(manager.getId(), null, role);
		Position leaf = position(null, null, role);

		performAs(administrator, delete("/api/positions/{id}", occupied.getId()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_OCCUPIED"));
		performAs(administrator, delete("/api/positions/{id}", manager.getId()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_IN_USE"));
		performAs(administrator, delete("/api/positions/{id}", leaf.getId()))
				.andExpect(status().isNoContent());

		assertThat(positions.findById(occupied.getId())).isPresent();
		assertThat(positions.findById(manager.getId())).isPresent();
		assertThat(positions.findById(report.getId())).isPresent();
		assertThat(positions.findById(leaf.getId())).isEmpty();
	}

	@Test
	void thereIsNoStandaloneOccupantRemovalRoute() throws Exception {
		performAs(administrator, delete("/api/positions/{id}/occupant", UUID.randomUUID()))
				.andExpect(status().isMethodNotAllowed());
	}

	private Position position(UUID managerId, UUID teamId, JobRole jobRole) {
		return positions.saveAndFlush(Position.create(managerId, teamId, jobRole));
	}

	private User user(String name, String email, Position position, Set<UserRole> userRoles) {
		return users.saveAndFlush(User.create(name, EmailAddress.of(email), position.getId(), userRoles));
	}

	private ResultActions performAs(User actor, MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal(actor))).with(csrf()));
	}

	private ResultActions performAsWithoutCsrf(User actor, MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal(actor))));
	}

	private static LocalOidcUser principal(User actor) {
		Instant now = Instant.parse("2026-11-25T12:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", actor.getId().toString()));
		return new LocalOidcUser(actor.getId(), new DefaultOidcUser(Set.of(), token));
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").stringValue());
	}

	private ListResult listWithQueryCount() throws Exception {
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.clear();
		MvcResult result = performAs(administrator, get("/api/positions"))
				.andExpect(status().isOk())
				.andReturn();
		return new ListResult(
				jsonMapper.readTree(result.getResponse().getContentAsString()),
				statistics.getPrepareStatementCount());
	}

	private static void assertPositionRow(JsonNode body, UUID positionId, User occupant) {
		JsonNode row = null;
		for (JsonNode candidate : body) {
			if (positionId.toString().equals(candidate.get("id").stringValue())) {
				row = candidate;
				break;
			}
		}
		assertThat(row).isNotNull();
		assertThat(row.size()).isEqualTo(5);
		if (occupant == null) {
			assertThat(row.get("occupant").isNull()).isTrue();
			return;
		}
		assertThat(row.get("occupant").size()).isEqualTo(3);
		assertThat(row.get("occupant").get("id").stringValue()).isEqualTo(occupant.getId().toString());
		assertThat(row.get("occupant").get("fullName").stringValue()).isEqualTo(occupant.getFullName());
		assertThat(row.get("occupant").get("email").stringValue()).isEqualTo(occupant.getEmail().value());
	}

	private static void assertUuidOrder(JsonNode body) {
		List<UUID> ids = new ArrayList<>();
		for (JsonNode row : body) {
			ids.add(UUID.fromString(row.get("id").stringValue()));
		}
		assertThat(ids).isSorted();
	}

	private record ListResult(JsonNode body, long queryCount) {}

	private long revision() {
		return jdbc.queryForObject("SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private static String request(UUID managerId, UUID teamId, UUID jobRoleId) {
		return """
				{
				  "managerPositionId": %s,
				  "teamId": %s,
				  "jobRoleId": "%s"
				}
				""".formatted(jsonUuid(managerId), jsonUuid(teamId), jobRoleId);
	}

	private static String occupantRequest(UUID userId) {
		return "{\"userId\":\"" + userId + "\"}";
	}

	private static String jsonUuid(UUID id) {
		return id == null ? "null" : "\"" + id + "\"";
	}
}
