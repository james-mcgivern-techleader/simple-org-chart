package com.jm.simpleorgchart.user;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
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
import com.jm.simpleorgchart.position.PositionNotFoundException;
import com.jm.simpleorgchart.position.PositionOccupiedException;

@WebMvcTest(UserController.class)
class UserControllerTests {

	@MockitoBean private com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts;
	@org.junit.jupiter.api.BeforeEach
	void historyContext() {
		org.mockito.Mockito.lenient().when(contexts.administrator(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull())).thenReturn(administrator());
	}

	@Autowired MockMvc mockMvc;
	@MockitoBean UserService service;

	@Test
	void createContractUsesOnlyPositionIdForStructure() throws Exception {
		UUID positionId = UUID.randomUUID();
		User user = User.create(
				"Person", EmailAddress.of("person@example.com"), positionId, Set.of(UserRole.USER));
		when(service.create(any(), any())).thenReturn(user);

		mockMvc.perform(post("/api/users").with(login(UUID.randomUUID())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fullName":"Person","email":"person@example.com","positionId":"%s","roles":["USER"]}
						""".formatted(positionId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.*", hasSize(6)))
				.andExpect(jsonPath("$.positionId").value(positionId.toString()))
				.andExpect(jsonPath("$.managerId").doesNotExist())
				.andExpect(jsonPath("$.teamId").doesNotExist())
				.andExpect(jsonPath("$.jobRoleId").doesNotExist());
		verify(service).create(any(), any());
	}

	@Test
	void occupiedPositionIsAStableConflict() throws Exception {
		UUID positionId = UUID.randomUUID();
		when(service.create(any(), any())).thenThrow(new PositionOccupiedException(positionId));

		mockMvc.perform(post("/api/users").with(login(UUID.randomUUID())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fullName":"Person","email":"person@example.com","positionId":"%s","roles":["USER"]}
						""".formatted(positionId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_OCCUPIED"));
	}

	@Test
	void translatesStructuredDuplicateEmailConstraint() throws Exception {
		UUID positionId = UUID.randomUUID();
		when(service.create(any(), any())).thenThrow(
				PostgresConstraintTestException.violation("ux_app_user_email_lower"));

		mockMvc.perform(post("/api/users").with(login(UUID.randomUUID())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fullName":"Person","email":"person@example.com","positionId":"%s","roles":["USER"]}
						""".formatted(positionId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
				.andExpect(jsonPath("$.message").value("Email address is already in use"))
				.andExpect(jsonPath("$.path").value("/api/users"));
	}

	@Test
	void translatesStructuredPositionOccupancyConstraint() throws Exception {
		UUID positionId = UUID.randomUUID();
		when(service.create(any(), any())).thenThrow(
				PostgresConstraintTestException.violation("ux_app_user_position_id"));

		mockMvc.perform(post("/api/users").with(login(UUID.randomUUID())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fullName":"Person","email":"person@example.com","positionId":"%s","roles":["USER"]}
						""".formatted(positionId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POSITION_OCCUPIED"))
				.andExpect(jsonPath("$.message").value("Position is already occupied"));
	}

	@Test
	void retainsPositionNotFoundProjection() throws Exception {
		UUID positionId = UUID.randomUUID();
		when(service.create(any(), any())).thenThrow(new PositionNotFoundException(positionId));

		mockMvc.perform(post("/api/users").with(login(UUID.randomUUID())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fullName":"Person","email":"person@example.com","positionId":"%s","roles":["USER"]}
						""".formatted(positionId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POSITION_NOT_FOUND"));
	}

	private static RequestPostProcessor login(UUID userId) {
		Instant now = Instant.parse("2026-11-25T12:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "admin"));
		LocalOidcUser principal = new LocalOidcUser(userId,
				new DefaultOidcUser(Set.of(() -> "ROLE_ADMIN"), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(
					principal, Set.of(() -> "ROLE_ADMIN"), "simple-org-chart"));
			return request;
		};
	}
}
