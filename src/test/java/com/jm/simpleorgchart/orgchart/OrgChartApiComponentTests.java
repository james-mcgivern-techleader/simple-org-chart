package com.jm.simpleorgchart.orgchart;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = { "DELETE FROM app_user", "DELETE FROM team", "DELETE FROM job_role" },
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrgChartApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User reader;
	private JobRole role;

	@BeforeEach
	void setUp() {
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123abc"));
		role = jobRoleRepository.saveAndFlush(JobRole.create("Director"));
		reader = userRepository.saveAndFlush(User.create(
				"Reader", EmailAddress.of("reader@example.com"), null, team.getId(), role,
				"  External Partners Ltd  ", Set.of(UserRole.USER)));
		userRepository.saveAndFlush(User.create(
				"Report", EmailAddress.of("report@example.com"), reader.getId(), null, role, Set.of(UserRole.USER)));
	}

	@Test
	void recognizedUserReadsEnrichedForestAndOldTreeHandlerIsAbsent() throws Exception {
		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].team.name").value("Platform"))
				.andExpect(jsonPath("$[0].jobRole.name").value("Director"))
				.andExpect(jsonPath("$[0].supplierName").value("External Partners Ltd"))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].supplierName").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].team").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].jobRole.name").value("Director"));

		mockMvc.perform(get("/api/users/tree").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void administratorCanReadThroughRequiredUserMembership() throws Exception {
		reader.replaceDetails(reader.getFullName(), reader.getEmail(), null, reader.getTeamId(), reader.getJobRole(),
				Set.of(UserRole.USER, UserRole.ADMIN));
		userRepository.saveAndFlush(reader);

		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk());
	}

	@Test
	void defaultAndDirectReportEndpointsExposeOnlyTheRequestedLevels() throws Exception {
		User directReport = userRepository.findAllByManagerIdOrderByIdAsc(reader.getId()).getFirst();
		User grandchild = userRepository.saveAndFlush(User.create(
				"Grandchild", EmailAddress.of("grandchild@example.com"), directReport.getId(), null, role,
				Set.of(UserRole.USER)));

		mockMvc.perform(get("/api/org-chart/default").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id").value(reader.getId().toString()))
				.andExpect(jsonPath("$[0].reportCount").value(1))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].id").value(directReport.getId().toString()))
				.andExpect(jsonPath("$[0].reports[0].reportCount").value(1))
				.andExpect(jsonPath("$[0].reports[0].reports").isEmpty());

		mockMvc.perform(get("/api/org-chart/managers/{managerId}/reports", directReport.getId())
				.with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id").value(grandchild.getId().toString()))
				.andExpect(jsonPath("$[0].managerId").value(directReport.getId().toString()))
				.andExpect(jsonPath("$[0].reportCount").value(0))
				.andExpect(jsonPath("$[0].reports").isEmpty());
	}

	@Test
	void newEndpointsRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/org-chart/default"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		mockMvc.perform(get("/api/org-chart/managers/{managerId}/reports", reader.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void focusedChartRetainsTheAncestorPathAndSelectedDescendantsWithoutAncestorSiblings() throws Exception {
		User chiefExecutive = userRepository.saveAndFlush(User.create(
				"Chief Executive", EmailAddress.of("chief@example.com"), null, null, role, Set.of(UserRole.USER)));
		User platformDirector = userRepository.saveAndFlush(User.create(
				"Platform Director", EmailAddress.of("director@example.com"), chiefExecutive.getId(), null, role,
				Set.of(UserRole.USER)));
		userRepository.saveAndFlush(User.create(
				"Sales Director", EmailAddress.of("sales@example.com"), chiefExecutive.getId(), null, role,
				Set.of(UserRole.USER)));
		User selected = userRepository.saveAndFlush(User.create(
				"Selected Manager", EmailAddress.of("selected@example.com"), platformDirector.getId(), null, role,
				Set.of(UserRole.USER)));
		userRepository.saveAndFlush(User.create(
				"Platform Peer", EmailAddress.of("peer@example.com"), platformDirector.getId(), null, role,
				Set.of(UserRole.USER)));
		User report = userRepository.saveAndFlush(User.create(
				"Selected Report", EmailAddress.of("report-deep@example.com"), selected.getId(), null, role,
				Set.of(UserRole.USER)));
		User deepReport = userRepository.saveAndFlush(User.create(
				"Deep Report", EmailAddress.of("deep@example.com"), report.getId(), null, role, Set.of(UserRole.USER)));

		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", selected.getId())
				.with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isMap())
				.andExpect(jsonPath("$.id").value(chiefExecutive.getId().toString()))
				.andExpect(jsonPath("$.reports", hasSize(1)))
				.andExpect(jsonPath("$.reports[0].id").value(platformDirector.getId().toString()))
				.andExpect(jsonPath("$.reports[0].reports", hasSize(1)))
				.andExpect(jsonPath("$.reports[0].reports[0].id").value(selected.getId().toString()))
				.andExpect(jsonPath("$.reports[0].reports[0].supplierName").isEmpty())
				.andExpect(jsonPath("$.reports[0].reports[0].reports", hasSize(1)))
				.andExpect(jsonPath("$.reports[0].reports[0].reports[0].id").value(report.getId().toString()))
				.andExpect(jsonPath("$.reports[0].reports[0].reports[0].reports[0].id")
						.value(deepReport.getId().toString()));
	}

	@Test
	void unknownFocusedUserMapsToEstablishedNotFoundError() throws Exception {
		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", java.util.UUID.randomUUID())
				.with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void focusedTeamReturnsExactInducedForestAndPreservesOmittedManagerId() throws Exception {
		jdbcTemplate.update("DELETE FROM app_user");
		jdbcTemplate.update("DELETE FROM team");
		Team teamA = teamRepository.saveAndFlush(Team.create("Team A", "#111111"));
		Team teamB = teamRepository.saveAndFlush(Team.create("Team B", "#222222"));
		User alice = userRepository.saveAndFlush(User.create(
				"Alice", EmailAddress.of("alice@example.com"), null, teamA.getId(), role, Set.of(UserRole.USER)));
		User bob = userRepository.saveAndFlush(User.create(
				"Bob", EmailAddress.of("bob@example.com"), alice.getId(), teamB.getId(), role, Set.of(UserRole.USER)));
		User carol = userRepository.saveAndFlush(User.create(
				"Carol", EmailAddress.of("carol@example.com"), bob.getId(), teamA.getId(), role, Set.of(UserRole.USER)));
		User dana = userRepository.saveAndFlush(User.create(
				"Dana", EmailAddress.of("dana@example.com"), alice.getId(), teamA.getId(), role, Set.of(UserRole.USER)));

		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamA.getId())
				.with(oidcLogin().oidcUser(principal(alice))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].id").value(alice.getId().toString()))
				.andExpect(jsonPath("$[0].managerId").isEmpty())
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].id").value(dana.getId().toString()))
				.andExpect(jsonPath("$[1].id").value(carol.getId().toString()))
				.andExpect(jsonPath("$[1].managerId").value(bob.getId().toString()))
				.andExpect(jsonPath("$[1].reports").isEmpty());
	}

	@Test
	void focusedTeamReturnsEmptyArrayForKnownTeamWithoutMembers() throws Exception {
		Team emptyTeam = teamRepository.saveAndFlush(Team.create("Empty Team", "#333333"));

		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", emptyTeam.getId())
				.with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void oldFocusedPathIsAbsent() throws Exception {
		mockMvc.perform(get("/api/org-chart/focused/{userId}", reader.getId())
				.with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isNotFound());
	}

	@Test
	void anonymousRequestReceivesJsonUnauthorized() throws Exception {
		mockMvc.perform(get("/api/org-chart"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private static LocalOidcUser principal(User user) {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), idToken));
	}
}
