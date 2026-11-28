package com.jm.simpleorgchart.orgchart;

import static org.hamcrest.Matchers.hasSize;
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
import com.jm.simpleorgchart.position.PositionNotFoundException;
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


	@Test void returnsExactOccupiedShapeWithSortedRoles() throws Exception {
		JobRole role = JobRole.create("Director");
		User user = User.create("Reader", EmailAddress.of("reader@example.com"), UUID.randomUUID(), "Partner", Set.of(UserRole.USER, UserRole.ADMIN));
		when(service.getOrgChart()).thenReturn(List.of(new OrgChartNode(user.getPositionId(), null, user, null, role, 0, List.of())));
		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(user.getId()))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].*", hasSize(8)))
			.andExpect(jsonPath("$[0].occupancy").value("OCCUPIED"))
			.andExpect(jsonPath("$[0].occupant.*", hasSize(5)))
			.andExpect(jsonPath("$[0].occupant.id").value(user.getId().toString()))
			.andExpect(jsonPath("$[0].occupant.fullName").value("Reader"))
			.andExpect(jsonPath("$[0].occupant.email").value("reader@example.com"))
			.andExpect(jsonPath("$[0].occupant.supplierName").value("Partner"))
			.andExpect(jsonPath("$[0].occupant.roles[0]").value("ADMIN"))
			.andExpect(jsonPath("$[0].occupant.roles[1]").value("USER"));
	}

	@Test void positionProgressiveRouteReturnsAnArrayAndLegacyRoutesAreAbsent() throws Exception {
		UUID id = UUID.randomUUID();
		mockMvc.perform(get("/api/org-chart/positions/{id}/reports", id).with(oidcLogin().oidcUser(principal(id))))
			.andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
		for (String route : List.of("/api/org-chart/managers/" + id + "/reports", "/api/org-chart/focused/" + id)) {
			mockMvc.perform(get(route).with(oidcLogin().oidcUser(principal(id)))).andExpect(status().isNotFound());
		}
	}

	@Test void malformedIdsUseStableInvalidRequestErrors() throws Exception {
		for (String route : List.of("/positions/not-a-uuid/reports", "/focused-position/not-a-uuid", "/focused-user/not-a-uuid", "/focused-team/not-a-uuid")) {
			mockMvc.perform(get("/api/org-chart" + route).with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
		verifyNoInteractions(service);
	}

	@Test void unknownUserTeamAndPositionUseEstablishedNotFoundErrors() throws Exception {
		UUID id = UUID.randomUUID();
		when(service.getFocusedOrgChart(id)).thenThrow(new UserNotFoundException(id));
		when(service.getFocusedTeamOrgChart(id)).thenThrow(new TeamNotFoundException(id));
		when(service.findReportsByPositionId(id)).thenThrow(new PositionNotFoundException(id));
		mockMvc.perform(get("/api/org-chart/focused-user/{id}", id).with(oidcLogin().oidcUser(principal(id))))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
			.andExpect(jsonPath("$.message").value("User not found: " + id))
			.andExpect(jsonPath("$.path").value("/api/org-chart/focused-user/" + id));
		mockMvc.perform(get("/api/org-chart/focused-team/{id}", id).with(oidcLogin().oidcUser(principal(id))))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"))
			.andExpect(jsonPath("$.message").value("Team not found: " + id))
			.andExpect(jsonPath("$.path").value("/api/org-chart/focused-team/" + id));
		mockMvc.perform(get("/api/org-chart/positions/{id}/reports", id).with(oidcLogin().oidcUser(principal(id))))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.code").value("POSITION_NOT_FOUND"))
			.andExpect(jsonPath("$.message").value("Position not found: " + id))
			.andExpect(jsonPath("$.path").value("/api/org-chart/positions/" + id + "/reports"));
	}

	@Test void invalidGraphDoesNotLeakExceptionDetails() throws Exception {
		when(service.getOrgChart()).thenThrow(new InvalidOrgChartException("secret person@example.com"));
		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(UUID.randomUUID()))))
			.andExpect(status().isConflict())
			.andExpect(content().contentType(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.code").value("ORG_CHART_INVALID"))
			.andExpect(jsonPath("$.message").value("Organisation chart is invalid"))
			.andExpect(jsonPath("$.path").value("/api/org-chart"));
	}

	private static LocalOidcUser principal(UUID userId) {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
	}
}
