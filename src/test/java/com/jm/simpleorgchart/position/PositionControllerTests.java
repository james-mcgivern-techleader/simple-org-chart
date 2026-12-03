package com.jm.simpleorgchart.position;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.api.PostgresConstraintTestException;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleNotFoundException;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserService;

@WebMvcTest(PositionController.class)
class PositionControllerTests {

	@MockitoBean private com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts;
	@org.junit.jupiter.api.BeforeEach
	void historyContext() {
		org.mockito.Mockito.lenient().when(contexts.administrator(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull())).thenReturn(administrator());
	}

	@Autowired MockMvc mockMvc;
	@MockitoBean PositionService positionService;
	@MockitoBean UserService userService;

	@Test
	void createUsesServerPositionIdentityAndReturnsExactNullableResponse() throws Exception {
		JobRole role = JobRole.create("Engineer");
		Position position = Position.create(null, null, role);
		when(positionService.create(org.mockito.ArgumentMatchers.any(), any())).thenReturn(position);
		when(positionService.findOccupant(position.getId())).thenReturn(Optional.empty());

		mockMvc.perform(post("/api/positions").with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"managerPositionId":null,"teamId":null,"jobRoleId":"%s"}
						""".formatted(role.getId())))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/positions/" + position.getId()))
				.andExpect(jsonPath("$.*", hasSize(5)))
				.andExpect(jsonPath("$.id").value(position.getId().toString()))
				.andExpect(jsonPath("$.managerPositionId").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.teamId").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.jobRoleId").value(role.getId().toString()))
				.andExpect(jsonPath("$.occupant").value(org.hamcrest.Matchers.nullValue()));
		verify(positionService).create(administrator(), new PositionCommand(null, null, role.getId()));
	}

	@Test
	void readsIncludeOnlyTheNullableOccupantSummary() throws Exception {
		JobRole role = JobRole.create("Engineer");
		Position position = Position.create(null, null, role);
		User occupant = User.create(
				"Person", EmailAddress.of("person@example.com"), position.getId(), Set.of(UserRole.USER));
		when(positionService.get(position.getId())).thenReturn(position);
		when(positionService.findOccupant(position.getId())).thenReturn(Optional.of(occupant));

		mockMvc.perform(get("/api/positions/{id}", position.getId())
				.with(login(UUID.randomUUID(), UserRole.USER)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.occupant.*", hasSize(3)))
				.andExpect(jsonPath("$.occupant.id").value(occupant.getId().toString()))
				.andExpect(jsonPath("$.occupant.fullName").value("Person"))
				.andExpect(jsonPath("$.occupant.email").value("person@example.com"))
				.andExpect(jsonPath("$.occupant.positionId").doesNotExist())
				.andExpect(jsonPath("$.occupant.roles").doesNotExist());
	}

	@Test
	void assignmentDelegatesToTheOccupancyCommand() throws Exception {
		JobRole role = JobRole.create("Engineer");
		Position position = Position.create(null, null, role);
		User occupant = User.create(
				"Person", EmailAddress.of("person@example.com"), position.getId(), Set.of(UserRole.USER));
		when(userService.assignPosition(administrator(), occupant.getId(), position.getId())).thenReturn(occupant);
		when(positionService.get(position.getId())).thenReturn(position);
		when(positionService.findOccupant(position.getId())).thenReturn(Optional.of(occupant));

		mockMvc.perform(put("/api/positions/{id}/occupant", position.getId())
				.with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"userId":"%s"}
						""".formatted(occupant.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.occupant.id").value(occupant.getId().toString()));
		verify(userService).assignPosition(administrator(), occupant.getId(), position.getId());
	}

	@Test
	void requestsRejectMissingRequiredFieldsAndCallerSelectedIdentity() throws Exception {
		UUID actor = UUID.randomUUID();
		mockMvc.perform(post("/api/positions").with(login(actor, UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"managerPositionId\":null,\"teamId\":null}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(post("/api/positions").with(login(actor, UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"id":"%s","managerPositionId":null,"teamId":null,"jobRoleId":"%s"}
						""".formatted(UUID.randomUUID(), UUID.randomUUID())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(put("/api/positions/{id}/occupant", UUID.randomUUID())
				.with(login(actor, UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		verify(positionService, never()).create(any(), any());
		verify(userService, never()).assignPosition(any(), any(), any());
	}

	@Test
	void thereIsNoStandaloneOccupantRemovalRoute() throws Exception {
		mockMvc.perform(delete("/api/positions/{id}/occupant", UUID.randomUUID())
				.with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf()))
				.andExpect(status().isMethodNotAllowed());
	}

	@Test
	void translatesStructuredManagerConstraint() throws Exception {
		assertPositionConstraint(
				"fk_org_position_manager",
				404,
				"POSITION_NOT_FOUND",
				"Manager position does not exist");
	}

	@Test
	void translatesStructuredTeamConstraint() throws Exception {
		assertPositionConstraint(
				"fk_org_position_team",
				409,
				"TEAM_IN_USE",
				"Team is assigned to one or more positions");
	}

	@Test
	void translatesStructuredJobRoleConstraint() throws Exception {
		assertPositionConstraint(
				"fk_org_position_job_role",
				409,
				"JOB_ROLE_IN_USE",
				"Job role is assigned to one or more positions");
	}

	@Test
	void translatesStructuredOccupancyConstraintForOccupancyCommand() throws Exception {
		UUID positionId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		when(userService.assignPosition(administrator(), userId, positionId))
				.thenThrow(PostgresConstraintTestException.violation("ux_app_user_position_id"));

		mockMvc.perform(put("/api/positions/{id}/occupant", positionId)
				.with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"userId":"%s"}
						""".formatted(userId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_OCCUPIED"))
				.andExpect(jsonPath("$.message").value("Position is already occupied"));
	}

	@Test
	void retainsTeamNotFoundProjection() throws Exception {
		UUID teamId = UUID.randomUUID();
		when(positionService.create(org.mockito.ArgumentMatchers.any(), any())).thenThrow(new TeamNotFoundException(teamId));

		assertPositionCreateNotFound("TEAM_NOT_FOUND");
	}

	@Test
	void retainsJobRoleNotFoundProjection() throws Exception {
		UUID jobRoleId = UUID.randomUUID();
		when(positionService.create(org.mockito.ArgumentMatchers.any(), any())).thenThrow(new JobRoleNotFoundException(jobRoleId));

		assertPositionCreateNotFound("JOB_ROLE_NOT_FOUND");
	}

	@Test
	void retainsUserNotFoundProjectionForOccupancyCommand() throws Exception {
		UUID positionId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		when(userService.assignPosition(administrator(), userId, positionId)).thenThrow(new UserNotFoundException(userId));

		mockMvc.perform(put("/api/positions/{id}/occupant", positionId)
				.with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"userId":"%s"}
						""".formatted(userId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	private void assertPositionConstraint(String constraint, int expectedStatus, String code, String message)
			throws Exception {
		UUID jobRoleId = UUID.randomUUID();
		when(positionService.create(org.mockito.ArgumentMatchers.any(), any())).thenThrow(PostgresConstraintTestException.violation(constraint));

		mockMvc.perform(post("/api/positions").with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"managerPositionId":null,"teamId":null,"jobRoleId":"%s"}
						""".formatted(jobRoleId)))
				.andExpect(status().is(expectedStatus))
				.andExpect(jsonPath("$.code").value(code))
				.andExpect(jsonPath("$.message").value(message));
	}

	private void assertPositionCreateNotFound(String code) throws Exception {
		mockMvc.perform(post("/api/positions").with(login(UUID.randomUUID(), UserRole.ADMIN)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"managerPositionId":null,"teamId":null,"jobRoleId":"%s"}
						""".formatted(UUID.randomUUID())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value(code));
	}

	private static RequestPostProcessor login(UUID userId, UserRole role) {
		Instant now = Instant.parse("2026-11-25T12:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		LocalOidcUser principal = new LocalOidcUser(userId,
				new DefaultOidcUser(Set.of(() -> "ROLE_" + role.name()), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(
					principal, Set.of(() -> "ROLE_" + role.name()), "simple-org-chart"));
			return request;
		};
	}
}
