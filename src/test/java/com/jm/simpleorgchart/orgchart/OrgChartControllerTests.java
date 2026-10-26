package com.jm.simpleorgchart.orgchart;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRole;

@WebMvcTest(OrgChartController.class)
class OrgChartControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OrgChartService service;

	@Test
	void returnsExactEnrichedRecursiveShapeWithSortedRoles() throws Exception {
		Team team = Team.create("Platform", "#123abc");
		JobRole role = JobRole.create("Director");
		User manager = user("Manager", "manager@example.com", null, team.getId(), role,
				"  External Partners Ltd  ", Set.of(UserRole.USER, UserRole.ADMIN));
		User report = user("Report", "report@example.com", manager.getId(), null, null,
				null, Set.of(UserRole.USER));
		when(service.getOrgChart()).thenReturn(List.of(
				new OrgChartNode(manager, team, role, List.of(
						new OrgChartNode(report, null, null, List.of())))));

		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(manager.getId()))))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].*", hasSize(10)))
				.andExpect(jsonPath("$[0].id").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].fullName").value("Manager"))
				.andExpect(jsonPath("$[0].email").value("manager@example.com"))
				.andExpect(jsonPath("$[0].supplierName").value("External Partners Ltd"))
				.andExpect(jsonPath("$[0].managerId").isEmpty())
				.andExpect(jsonPath("$[0].roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$[0].roles[1]").value("USER"))
				.andExpect(jsonPath("$[0].team.id").value(team.getId().toString()))
				.andExpect(jsonPath("$[0].team.name").value("Platform"))
				.andExpect(jsonPath("$[0].team.colour").value("#123abc"))
				.andExpect(jsonPath("$[0].jobRole.id").value(role.getId().toString()))
				.andExpect(jsonPath("$[0].jobRole.name").value("Director"))
				.andExpect(jsonPath("$[0].reportCount").value(1))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].reports[0].supplierName").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].team").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].jobRole").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].reportCount").value(0))
				.andExpect(jsonPath("$[0].reports[0].reports").isEmpty())
				.andExpect(jsonPath("$[0].teamId").doesNotExist())
				.andExpect(jsonPath("$[0].jobRoleId").doesNotExist());
	}

	@Test
	void returnsFocusedRecursiveObjectAndDelegatesSelectedUserId() throws Exception {
		Team team = Team.create("Platform", "#123abc");
		JobRole role = JobRole.create("Director");
		User manager = user("Manager", "manager@example.com", null, team.getId(), role,
				"External Partners Ltd", Set.of(UserRole.USER, UserRole.ADMIN));
		User selected = user("Selected", "selected@example.com", manager.getId(), null, null,
				null, Set.of(UserRole.USER));
		when(service.getFocusedOrgChart(selected.getId())).thenReturn(new OrgChartNode(manager, team, role, List.of(
				new OrgChartNode(selected, null, null, List.of()))));

		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", selected.getId())
				.with(oidcLogin().oidcUser(principal(manager.getId()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.*", hasSize(10)))
				.andExpect(jsonPath("$.id").value(manager.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("Manager"))
				.andExpect(jsonPath("$.email").value("manager@example.com"))
				.andExpect(jsonPath("$.supplierName").value("External Partners Ltd"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"))
				.andExpect(jsonPath("$.team.name").value("Platform"))
				.andExpect(jsonPath("$.jobRole.name").value("Director"))
				.andExpect(jsonPath("$.reportCount").value(1))
				.andExpect(jsonPath("$.reports", hasSize(1)))
				.andExpect(jsonPath("$.reports[0].*", hasSize(10)))
				.andExpect(jsonPath("$.reports[0].id").value(selected.getId().toString()))
				.andExpect(jsonPath("$.reports[0].fullName").value("Selected"))
				.andExpect(jsonPath("$.reports[0].email").value("selected@example.com"))
				.andExpect(jsonPath("$.reports[0].supplierName").isEmpty())
				.andExpect(jsonPath("$.reports[0].managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$.reports[0].roles[0]").value("USER"))
				.andExpect(jsonPath("$.reports[0].team").isEmpty())
				.andExpect(jsonPath("$.reports[0].jobRole").isEmpty())
				.andExpect(jsonPath("$.reports[0].reports").isEmpty());

		verify(service).getFocusedOrgChart(selected.getId());
	}

	@Test
	void returnsFocusedTeamForestAndDelegatesSelectedTeamId() throws Exception {
		Team team = Team.create("Platform", "#123abc");
		User outsideManager = user("Outside", "outside@example.com", null, null, null, null,
				Set.of(UserRole.USER));
		User first = user("First", "first@example.com", null, team.getId(), null, null,
				Set.of(UserRole.USER));
		User second = user("Second", "second@example.com", outsideManager.getId(), team.getId(), null, null,
				Set.of(UserRole.USER));
		when(service.getFocusedTeamOrgChart(team.getId())).thenReturn(List.of(
				new OrgChartNode(first, team, null, List.of()),
				new OrgChartNode(second, team, null, List.of())));

		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", team.getId())
				.with(oidcLogin().oidcUser(principal(first.getId()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].*", hasSize(10)))
				.andExpect(jsonPath("$[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$[0].team.id").value(team.getId().toString()))
				.andExpect(jsonPath("$[0].reports").isEmpty())
				.andExpect(jsonPath("$[1].id").value(second.getId().toString()))
				.andExpect(jsonPath("$[1].managerId").value(outsideManager.getId().toString()))
				.andExpect(jsonPath("$[1].reports").isEmpty());

		verify(service).getFocusedTeamOrgChart(team.getId());
	}

	@Test
	void returnsDefaultForestWithDirectReportsAndIndependentCounts() throws Exception {
		User manager = user("Manager", "manager@example.com", null, null, null, null, Set.of(UserRole.USER));
		User report = user("Report", "report@example.com", manager.getId(), null, null, null, Set.of(UserRole.USER));
		when(service.getDefaultOrgChart()).thenReturn(List.of(
				new OrgChartNode(manager, null, null, 1, List.of(
						new OrgChartNode(report, null, null, 2, List.of())))));

		mockMvc.perform(get("/api/org-chart/default")
				.with(oidcLogin().oidcUser(principal(manager.getId()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].*", hasSize(10)))
				.andExpect(jsonPath("$[0].id").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].reportCount").value(1))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].id").value(report.getId().toString()))
				.andExpect(jsonPath("$[0].reports[0].reportCount").value(2))
				.andExpect(jsonPath("$[0].reports[0].reports").isEmpty());

		verify(service).getDefaultOrgChart();
	}

	@Test
	void returnsDirectReportsForManagerAndEmptyArrayForLeaf() throws Exception {
		User manager = user("Manager", "manager@example.com", null, null, null, null, Set.of(UserRole.USER));
		User report = user("Report", "report@example.com", manager.getId(), null, null, null, Set.of(UserRole.USER));
		when(service.findUsersByManagerId(manager.getId())).thenReturn(List.of(
				new OrgChartNode(report, null, null, 3, List.of())));
		when(service.findUsersByManagerId(report.getId())).thenReturn(List.of());

		mockMvc.perform(get("/api/org-chart/managers/{managerId}/reports", manager.getId())
				.with(oidcLogin().oidcUser(principal(manager.getId()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].reportCount").value(3))
				.andExpect(jsonPath("$[0].reports").isEmpty());

		mockMvc.perform(get("/api/org-chart/managers/{managerId}/reports", report.getId())
				.with(oidcLogin().oidcUser(principal(manager.getId()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void mapsUnknownAndMalformedManagerIdsToEstablishedErrors() throws Exception {
		UUID managerId = UUID.randomUUID();
		when(service.findUsersByManagerId(managerId)).thenThrow(new UserNotFoundException(managerId));

		mockMvc.perform(get("/api/org-chart/managers/{managerId}/reports", managerId)
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

		mockMvc.perform(get("/api/org-chart/managers/not-a-uuid/reports")
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void mapsInvalidFocusedChartToStableConflictErrorWithoutExceptionDetails() throws Exception {
		UUID selectedUserId = UUID.randomUUID();
		when(service.getFocusedOrgChart(selectedUserId))
				.thenThrow(new InvalidOrgChartException("Missing manager for manager@example.com with ADMIN role"));

		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", selectedUserId)
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("ORG_CHART_INVALID"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/focused-user/" + selectedUserId))
				.andExpect(jsonPath("$.message").value("Organisation chart is invalid"));
	}

	@Test
	void mapsMalformedFocusedUserIdToInvalidRequest() throws Exception {
		mockMvc.perform(get("/api/org-chart/focused-user/not-a-uuid")
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verifyNoInteractions(service);
	}

	@Test
	void mapsMalformedFocusedTeamIdToInvalidRequest() throws Exception {
		mockMvc.perform(get("/api/org-chart/focused-team/not-a-uuid")
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		verifyNoInteractions(service);
	}

	@Test
	void mapsUnknownFocusedTeamToNotFound() throws Exception {
		UUID teamId = UUID.randomUUID();
		when(service.getFocusedTeamOrgChart(teamId)).thenThrow(new TeamNotFoundException(teamId));

		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamId)
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"))
				.andExpect(jsonPath("$.path").value("/api/org-chart/focused-team/" + teamId));
	}

	@Test
	void mapsInvalidFocusedTeamChartToStableConflictError() throws Exception {
		UUID teamId = UUID.randomUUID();
		when(service.getFocusedTeamOrgChart(teamId)).thenThrow(new InvalidOrgChartException("cycle details"));

		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamId)
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ORG_CHART_INVALID"))
				.andExpect(jsonPath("$.message").value("Organisation chart is invalid"));
	}

	@Test
	void oldFocusedUserPathIsAbsent() throws Exception {
		mockMvc.perform(get("/api/org-chart/focused/{userId}", UUID.randomUUID())
				.with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isNotFound());

		verifyNoInteractions(service);
	}

	private static User user(
			String name,
			String email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles) {
		return User.create(name, EmailAddress.of(email), managerId, teamId,
				jobRole == null ? JobRole.create("Test Role") : jobRole, supplierName, roles);
	}

	private static LocalOidcUser principal(UUID userId) {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
	}
}
