package com.jm.simpleorgchart.team;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.List;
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
import org.springframework.mock.web.MockHttpServletRequest;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.api.PostgresConstraintTestException;

@WebMvcTest(TeamController.class)
class TeamControllerTests {

	@MockitoBean private com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts;
	@org.junit.jupiter.api.BeforeEach
	void historyContext() {
		org.mockito.Mockito.lenient().when(contexts.administrator(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull())).thenReturn(administrator());
	}

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TeamService service;

	@Test
	void searchesTeamsWithExactResponse() throws Exception {
		Team first = Team.create("Core Platform", "#12ABEF");
		Team second = Team.create("Developer Platform", "#abcdef");
		TeamSearchQuery query = TeamSearchQuery.of("Pla");
		when(service.search(query)).thenReturn(List.of(first, second));

		mockMvc.perform(get("/api/teams/search")
				.with(login())
				.queryParam("query", "Pla"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].*", hasSize(3)))
				.andExpect(jsonPath("$[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$[0].name").value("Core Platform"))
				.andExpect(jsonPath("$[0].colour").value("#12abef"))
				.andExpect(jsonPath("$[1].id").value(second.getId().toString()));
		verify(service).search(query);
	}

	@Test
	void returnsEmptyTeamSearchResults() throws Exception {
		TeamSearchQuery query = TeamSearchQuery.of("Nobody");
		when(service.search(query)).thenReturn(List.of());

		mockMvc.perform(get("/api/teams/search")
				.with(login())
				.queryParam("query", "Nobody"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void listsTeamsWithDirectAssignmentCounts() throws Exception {
		Team assigned = Team.create("Assigned", "#12ABEF");
		Team empty = Team.create("Empty", "#ffffff");
		when(service.listWithTeamSize()).thenReturn(List.of(
				new TeamListItem(assigned, 3),
				new TeamListItem(empty, 0)));

		mockMvc.perform(get("/api/teams").with(login()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].*", hasSize(4)))
				.andExpect(jsonPath("$[0].id").value(assigned.getId().toString()))
				.andExpect(jsonPath("$[0].name").value("Assigned"))
				.andExpect(jsonPath("$[0].colour").value("#12abef"))
				.andExpect(jsonPath("$[0].teamSize").value(3))
				.andExpect(jsonPath("$[1].teamSize").value(0));
		verify(service).listWithTeamSize();
	}

	@Test
	void rejectsMissingOrInvalidTeamSearchQuery() throws Exception {
		assertInvalidSearch(get("/api/teams/search"));
		assertInvalidSearch(get("/api/teams/search").queryParam("query", "Li"));
		assertInvalidSearch(get("/api/teams/search").queryParam("query", " li"));
		assertInvalidSearch(get("/api/teams/search").queryParam("query", "   "));
		assertInvalidSearch(get("/api/teams/search").queryParam("query", "A".repeat(201)));
	}

	@Test
	void translatesDatabaseNameConstraintRace() throws Exception {
		when(service.create(org.mockito.ArgumentMatchers.any(), anyString(), anyString())).thenThrow(
				PostgresConstraintTestException.violation("ux_team_name_lower"));

		mockMvc.perform(post("/api/teams")
				.with(login())
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Engineering\",\"colour\":\"#ffffff\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_TEAM_NAME"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/teams"));
	}

	@Test
	void returnsConflictWhenDeletingAssignedTeam() throws Exception {
		UUID id = UUID.randomUUID();
		doThrow(new TeamInUseException(id)).when(service).delete(administrator(), id);

		mockMvc.perform(delete("/api/teams/{id}", id)
				.with(login()).with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("TEAM_IN_USE"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/teams/" + id));
	}

	@Test
	void translatesDatabasePositionTeamConstraintRaceWithoutSqlDetails() throws Exception {
		when(service.create(org.mockito.ArgumentMatchers.any(), anyString(), anyString())).thenThrow(
				PostgresConstraintTestException.violation("fk_org_position_team"));

		mockMvc.perform(post("/api/teams").with(login()).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Engineering\",\"colour\":\"#ffffff\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TEAM_IN_USE"))
				.andExpect(jsonPath("$.message").value("Team is assigned to one or more positions"))
				.andExpect(jsonPath("$.message").value(not(org.hamcrest.Matchers.containsString("SQL"))));
	}

	@Test
	void rethrowsUnknownStructuredConstraint() {
		var failure = PostgresConstraintTestException.violation("unexpected_constraint");

		assertThatThrownBy(() -> new TeamApiExceptionHandler()
				.handleDataIntegrity(failure, new MockHttpServletRequest()))
				.isSameAs(failure);
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor login() {
		return request -> {
			var principal = principal();
			request.setUserPrincipal(new org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken(principal, principal.getAuthorities(), "test"));
			return request;
		};
	}

	private static LocalOidcUser principal() {
		Instant now = Instant.parse("2026-10-19T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "controller-admin"));
		return new LocalOidcUser(UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
	}

	private void assertInvalidSearch(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		mockMvc.perform(request.with(login()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/teams/search"));
	}
}
