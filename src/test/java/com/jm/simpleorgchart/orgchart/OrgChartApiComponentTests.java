package com.jm.simpleorgchart.orgchart;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.mockito.Mockito.doAnswer;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.jdbc.core.JdbcTemplate;
import org.hibernate.SessionFactory;
import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = { "DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role" }, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrgChartApiComponentTests extends PostgresIntegrationTest {
	@Autowired MockMvc mvc;
	@Autowired PositionRepository positions;
	@MockitoSpyBean TeamService teamService;
	@Autowired UserRepository users;
	@Autowired TeamRepository teams;
	@Autowired JobRoleRepository roles;
	@Autowired UserService userService;
	@Autowired JdbcTemplate jdbc;
	@Autowired EntityManagerFactory emf;
	@Autowired JsonMapper json;
	@Autowired PlatformTransactionManager transactionManager;
	JobRole role;
	Team team;
	Position root, manager, leaf;
	User reader, report;

	@BeforeEach void fixtures() {
		role = roles.saveAndFlush(JobRole.create("Engineer"));
		team = teams.saveAndFlush(Team.create("Platform", "#123abc"));
		root = position(null, team.getId());
		manager = position(root.getId(), team.getId());
		leaf = position(manager.getId(), null);
		reader = users.saveAndFlush(User.create("Reader", EmailAddress.of("reader@example.com"), root.getId(), "Partner", Set.of(UserRole.USER, UserRole.ADMIN)));
		report = users.saveAndFlush(User.create("Report", EmailAddress.of("report@example.com"), leaf.getId(), Set.of(UserRole.USER)));
	}

	@Test void exactRecursiveContractPreservesVacantManagers() throws Exception {
		read("").andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].*", hasSize(8)))
			.andExpect(jsonPath("$[0].id").value(root.getId().toString()))
			.andExpect(jsonPath("$[0].managerPositionId").isEmpty())
			.andExpect(jsonPath("$[0].occupancy").value("OCCUPIED"))
			.andExpect(jsonPath("$[0].occupant.*", hasSize(4)))
			.andExpect(jsonPath("$[0].occupant.roles").doesNotExist())
			.andExpect(jsonPath("$[0].occupant.id").value(reader.getId().toString()))
			.andExpect(jsonPath("$[0].occupant.supplierName").value("Partner"))
			.andExpect(jsonPath("$[0].team.*", hasSize(3)))
			.andExpect(jsonPath("$[0].jobRole.*", hasSize(2)))
			.andExpect(jsonPath("$[0].reports[0].*", hasSize(8)))
			.andExpect(jsonPath("$[0].reports[0].id").value(manager.getId().toString()))
			.andExpect(jsonPath("$[0].reports[0].managerPositionId").value(root.getId().toString()))
			.andExpect(jsonPath("$[0].reports[0].occupancy").value("VACANT"))
			.andExpect(jsonPath("$[0].reports[0].occupant").isEmpty())
			.andExpect(jsonPath("$[0].reports[0].jobRole.name").value("Engineer"))
			.andExpect(jsonPath("$[0].reports[0].reports[0].occupant.id").value(report.getId().toString()))
			.andExpect(jsonPath("$[0].reports[0].reports[0].occupant.supplierName").doesNotExist());
	}

	@Test void defaultAndProgressiveReadOnlyRequestedLevelsUsingPositionIds() throws Exception {
		read("/default").andExpect(jsonPath("$[0].reportCount").value(1))
			.andExpect(jsonPath("$[0].reports[0].id").value(manager.getId().toString()))
			.andExpect(jsonPath("$[0].reports[0].reportCount").value(1))
			.andExpect(jsonPath("$[0].reports[0].reports").isEmpty());
		read("/positions/" + manager.getId() + "/reports")
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(leaf.getId().toString()))
			.andExpect(jsonPath("$[0].managerPositionId").value(manager.getId().toString()))
			.andExpect(jsonPath("$[0].reportCount").value(0)).andExpect(jsonPath("$[0].reports").isEmpty());
		read("/positions/" + leaf.getId() + "/reports").andExpect(jsonPath("$").isEmpty());
	}

	@Test void focusedPositionAndUserKeepVacantAncestorsAndExcludeSiblings() throws Exception {
		position(root.getId(), null);
		for (String route : List.of("/focused-user/" + report.getId(), "/focused-position/" + manager.getId())) {
			read(route).andExpect(jsonPath("$.id").value(root.getId().toString()))
				.andExpect(jsonPath("$.reportCount").value(2)).andExpect(jsonPath("$.reports", hasSize(1)))
				.andExpect(jsonPath("$.reports[0].id").value(manager.getId().toString()))
				.andExpect(jsonPath("$.reports[0].occupancy").value("VACANT"))
				.andExpect(jsonPath("$.reports[0].reports[0].id").value(leaf.getId().toString()));
		}
	}

	@Test void teamFocusIncludesVacanciesAsAnInducedForest() throws Exception {
		Position isolated = position(leaf.getId(), team.getId());
		read("/focused-team/" + team.getId()).andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].reports[0].id").value(manager.getId().toString()))
			.andExpect(jsonPath("$[0].reports[0].reportCount").value(0))
			.andExpect(jsonPath("$[0].reports[0].reports").isEmpty())
			.andExpect(jsonPath("$[1].id").value(isolated.getId().toString()))
			.andExpect(jsonPath("$[1].managerPositionId").value(leaf.getId().toString()));
	}

	@Test void deletingManagerOccupantLeavesIdenticalForestTopology() throws Exception {
		User managerUser = users.saveAndFlush(User.create("Manager", EmailAddress.of("manager@example.com"), manager.getId(), Set.of(UserRole.USER)));
		JsonNode before = body("");
		userService.delete(administrator(reader.getId()), managerUser.getId());
		JsonNode after = body("");
		assertThat(after.at("/0/reports/0/occupancy").stringValue()).isEqualTo("VACANT");
		assertThat(after.at("/0/reports/0/occupant").isNull()).isTrue();
		((tools.jackson.databind.node.ObjectNode) before.at("/0/reports/0")).put("occupancy", "VACANT").putNull("occupant");
		assertThat(after).isEqualTo(before);
	}

	@Test void rejectsDisconnectedCycleBeforeAllRecursiveAndProgressiveReads() throws Exception {
		Position a = position(null, null), b = position(a.getId(), null);
		jdbc.update("UPDATE org_position SET manager_position_id = ? WHERE id = ?", b.getId(), a.getId());
		for (String route : routes()) {
			mvc.perform(get("/api/org-chart" + route).with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORG_CHART_INVALID"))
				.andExpect(jsonPath("$.message").value("Organisation chart is invalid"));
		}
	}

	@Test void queriesStayBoundedAsOccupiedPositionsAndRolesGrow() throws Exception {
		long small = queries("");
		for (int i = 0; i < 12; i++) {
			JobRole other = roles.saveAndFlush(JobRole.create("Role " + i));
			Position p = positions.saveAndFlush(Position.create(root.getId(), null, other));
			users.saveAndFlush(User.create("Person " + i, EmailAddress.of("person" + i + "@example.com"), p.getId(), Set.of(UserRole.USER)));
		}
		assertThat(queries("")).isEqualTo(small);
		assertThat(queries("/positions/" + root.getId() + "/reports")).isLessThanOrEqualTo(small + 1);
	}

	@Test void bulkReadsUseOneSnapshotWhenOccupancyAndRoleChangeConcurrently() throws Exception {
		doAnswer(invocation -> {
			Object snapshot = invocation.callRealMethod();
			try (var executor = Executors.newSingleThreadExecutor()) {
				executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					jdbc.update("UPDATE app_user SET position_id = ? WHERE id = ?", manager.getId(), report.getId());
					jdbc.update("UPDATE job_role SET name = 'Changed role' WHERE id = ?", role.getId());
				})).get(10, TimeUnit.SECONDS);
			}
			return snapshot;
		}).when(teamService).list();
		JsonNode chart = body("");
		assertThat(chart.at("/0/reports/0/occupancy").stringValue()).isEqualTo("VACANT");
		assertThat(chart.at("/0/reports/0/reports/0/occupant/id").stringValue()).isEqualTo(report.getId().toString());
		assertThat(chart.at("/0/jobRole/name").stringValue()).isEqualTo("Engineer");
		assertThat(users.findById(report.getId()).orElseThrow().getPositionId()).isEqualTo(manager.getId());
		assertThat(roles.findById(role.getId()).orElseThrow().getName()).isEqualTo("Changed role");
	}

	@Test void unknownAndUnpositionedReferencesUseStableErrors() throws Exception {
		for (String route : List.of("/focused-position/", "/positions/")) {
			String path = route + UUID.randomUUID() + (route.equals("/positions/") ? "/reports" : "");
			mvc.perform(get("/api/org-chart" + path).with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POSITION_NOT_FOUND"));
		}
		User pending = users.saveAndFlush(User.provision("Pending", EmailAddress.of("pending@example.com"), Set.of(UserRole.USER)));
		for (UUID id : List.of(UUID.randomUUID(), pending.getId())) {
			mvc.perform(get("/api/org-chart/focused-user/" + id).with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		}
	}

	@Test void authenticationAndLegacyRouteAbsenceArePreserved() throws Exception {
		for (String route : routes()) mvc.perform(get("/api/org-chart" + route))
			.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mvc.perform(get("/api/org-chart/managers/" + reader.getId() + "/reports").with(oidcLogin().oidcUser(principal(reader))))
			.andExpect(status().isNotFound());
		User unknown = User.provision("Unknown", EmailAddress.of("unknown@example.com"), Set.of(UserRole.USER));
		mvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(unknown))))
			.andExpect(status().isForbidden());
	}

	private List<String> routes() { return List.of("", "/default", "/positions/" + manager.getId() + "/reports", "/focused-position/" + manager.getId(), "/focused-user/" + report.getId(), "/focused-team/" + team.getId()); }
	private Position position(UUID managerId, UUID teamId) { return positions.saveAndFlush(Position.create(managerId, teamId, role)); }
	private ResultActions read(String route) throws Exception {
		return mvc.perform(get("/api/org-chart" + route).with(oidcLogin().oidcUser(principal(reader)))).andExpect(status().isOk());
	}
	private JsonNode body(String route) throws Exception { return json.readTree(read(route).andReturn().getResponse().getContentAsString()); }
	private long queries(String route) throws Exception {
		var stats = emf.unwrap(SessionFactory.class).getStatistics();
		stats.clear();
		read(route);
		return stats.getPrepareStatementCount();
	}
	private static LocalOidcUser principal(User user) {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), token));
	}
}
