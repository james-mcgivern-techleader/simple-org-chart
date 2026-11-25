package com.jm.simpleorgchart.team;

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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.jdbc.Sql;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = { "DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team" },
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class TeamApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;
	@Autowired
	private ApplicationSetupRepository setupRepository;
	@Autowired
	private JobRoleRepository jobRoleRepository;
	@Autowired
	private PositionRepository positionRepository;

	private User administrator;

	@BeforeEach
	void setUp() {
		administrator = userRepository.save(User.provision(
				"Team Administrator",
				EmailAddress.of("team-admin@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void blocksTeamDeletionUntilUserAssignmentIsCleared() throws Exception {
		UUID teamId = create("Assigned Team");
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Assigned Role"));
		Position position = positionRepository.saveAndFlush(Position.create(null, teamId, role));
		User assigned = userRepository.saveAndFlush(User.create(
				"Assigned User",
				EmailAddress.of("assigned@example.com"),
				position.getId(),
				Set.of(UserRole.USER)));
		long revisionBeforeRejectedDelete = revision();

		perform(delete("/api/teams/{id}", teamId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TEAM_IN_USE"));
		assertThat(teamRepository.existsById(teamId)).isTrue();
		assertThat(userRepository.existsById(assigned.getId())).isTrue();
		assertThat(revision()).isEqualTo(revisionBeforeRejectedDelete);

		position.replaceDetails(null, null, role);
		positionRepository.saveAndFlush(position);
		long revisionBeforeDelete = revision();
		perform(delete("/api/teams/{id}", teamId)).andExpect(status().isNoContent());
		assertThat(teamRepository.existsById(teamId)).isFalse();
		assertThat(revision()).isEqualTo(revisionBeforeDelete + 1);
	}

	@Test
	void createsReadsListsReplacesAndDeletesTeams() throws Exception {
		long expectedRevision = revision();
		MvcResult createResult = perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Platform", "#12ABef")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/teams/")))
				.andExpect(jsonPath("$.*", hasSize(3)))
				.andExpect(jsonPath("$.name").value("Platform"))
				.andExpect(jsonPath("$.colour").value("#12abef"))
				.andReturn();
		UUID id = responseId(createResult);
		assertThat(id.version()).isEqualTo(7);
		assertThat(revision()).isEqualTo(++expectedRevision);

		perform(get("/api/teams/{id}", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.name").value("Platform"))
				.andExpect(jsonPath("$.colour").value("#12abef"));

		perform(put("/api/teams/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Core Platform", "#abcdef")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.name").value("Core Platform"))
				.andExpect(jsonPath("$.colour").value("#abcdef"));
		assertThat(revision()).isEqualTo(++expectedRevision);

		perform(delete("/api/teams/{id}", id)).andExpect(status().isNoContent());
		assertThat(revision()).isEqualTo(++expectedRevision);
		perform(get("/api/teams/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
	}

	@Test
	void listsTeamsInIdentifierOrder() throws Exception {
		List<UUID> createdIds = new ArrayList<>();
		UUID assignedTeamId = create("First");
		createdIds.add(assignedTeamId);
		createdIds.add(create("Second"));
		createdIds.add(create("Third"));
		User assigned = User.provision(
				"Direct Member",
				EmailAddress.of("direct-member@example.com"),
				Set.of(UserRole.USER));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Direct Member Role"));
		Position position = positionRepository.saveAndFlush(Position.create(null, assignedTeamId, role));
		assigned.assignPosition(position.getId());
		userRepository.saveAndFlush(assigned);
		createdIds.sort(Comparator.naturalOrder());

		MvcResult result = perform(get("/api/teams"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(3)))
				.andReturn();
		JsonNode response = jsonMapper.readTree(result.getResponse().getContentAsString());
		List<UUID> listedIds = new ArrayList<>();
		response.forEach(node -> {
			UUID teamId = UUID.fromString(node.get("id").stringValue());
			listedIds.add(teamId);
			assertThat(node.size()).isEqualTo(4);
			assertThat(node.get("teamSize").intValue()).isEqualTo(teamId.equals(assignedTeamId) ? 1 : 0);
		});

		assertThat(listedIds).containsExactlyElementsOf(createdIds);
	}

	@Test
	void searchesTeamsByLiteralNameWithExactResponse() throws Exception {
		create("Platform");
		create("Alpha Platform");
		create("Operations");
		create("Team 100%");
		create("Under_score");
		create("Bang! Team");
		create("Li Wei");

		perform(get("/api/teams/search").queryParam("query", "PLA"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].*", hasSize(3)))
				.andExpect(jsonPath("$[0].name").value("Alpha Platform"))
				.andExpect(jsonPath("$[0].colour").value("#ffffff"))
				.andExpect(jsonPath("$[1].name").value("Platform"));
		perform(get("/api/teams/search").queryParam("query", "100%"))
				.andExpect(jsonPath("$[0].name").value("Team 100%"));
		perform(get("/api/teams/search").queryParam("query", "r_s"))
				.andExpect(jsonPath("$[0].name").value("Under_score"));
		perform(get("/api/teams/search").queryParam("query", "ng!"))
				.andExpect(jsonPath("$[0].name").value("Bang! Team"));
		perform(get("/api/teams/search").queryParam("query", "Li "))
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].name").value("Li Wei"));
		perform(get("/api/teams/search").queryParam("query", "Nobody"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void rejectsInvalidTeamSearchQueries() throws Exception {
		perform(get("/api/teams/search"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(get("/api/teams/search").queryParam("query", "Li"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void rejectsDuplicatesButAllowsCaseOnlySelfRename() throws Exception {
		UUID firstId = create("Engineering");
		UUID secondId = create("Operations");

		long revisionBeforeRequest = revision();
		perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("engineering", "#ffffff")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TEAM_NAME"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest);

		revisionBeforeRequest = revision();
		perform(put("/api/teams/{id}", secondId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("ENGINEERING", "#ffffff")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TEAM_NAME"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest);

		revisionBeforeRequest = revision();
		perform(put("/api/teams/{id}", firstId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(" ENGINEERING ", "#abcdef")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("ENGINEERING"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest + 1);

		revisionBeforeRequest = revision();
		perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(" Operations ", "#ffffff")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_TEAM_NAME"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest);

		perform(get("/api/teams/{id}", firstId))
				.andExpect(jsonPath("$.name").value("ENGINEERING"));
		perform(get("/api/teams/{id}", secondId))
				.andExpect(jsonPath("$.name").value("Operations"));
	}

	@Test
	void rejectsBlankAndOversizedNames() throws Exception {
		perform(post("/api/teams").contentType(MediaType.APPLICATION_JSON).content(requestJson(" ", "#ffffff")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/teams").contentType(MediaType.APPLICATION_JSON).content(requestJson("N".repeat(201), "#ffffff")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void rejectsMissingAndMalformedColours() throws Exception {
		perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Missing colour\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Short colour", "#fff")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Invalid digits", "#gggggg")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void knownUsersCanReadButOnlyAdministratorsCanWrite() throws Exception {
		UUID teamId = create("Readable Team");
		User reader = userRepository.save(User.provision(
				"Team Reader",
				EmailAddress.of("team-reader@example.com"),
				Set.of(UserRole.USER)));

		performAs(get("/api/teams"), reader)
				.andExpect(status().isOk());
		performAs(get("/api/teams/{id}", teamId), reader)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(teamId.toString()));
		performAs(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Forbidden Team", "#ffffff")), reader)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		performAs(put("/api/teams/{id}", teamId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Forbidden Rename", "#ffffff")), reader)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		performAs(delete("/api/teams/{id}", teamId), reader)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(get("/api/teams"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private UUID create(String name) throws Exception {
		return responseId(perform(post("/api/teams")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(name, "#ffffff")))
				.andExpect(status().isCreated())
				.andReturn());
	}

	private ResultActions perform(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		return performAs(request, administrator);
	}

	private ResultActions performAs(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			User user) throws Exception {
		Instant now = Instant.parse("2026-10-19T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "team-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				user.getId(), new DefaultOidcUser(Set.of(), idToken));
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal)).with(csrf()));
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").stringValue());
	}

	private long revision() {
		return setupRepository.findSingleton().orElseThrow().getOrganisationRevision();
	}

	private static String requestJson(String name, String colour) {
		return "{\"name\":\"" + name + "\",\"colour\":\"" + colour + "\"}";
	}
}
