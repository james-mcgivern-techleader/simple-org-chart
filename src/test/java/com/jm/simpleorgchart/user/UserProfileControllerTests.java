package com.jm.simpleorgchart.user;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserProfileController.class)
class UserProfileControllerTests {

	@Autowired MockMvc mockMvc;
	@MockitoBean UserProfileService service;
	@MockitoBean com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts;

	@Test
	void updateUsesPositionStructuralFieldsAndReturnsResolvedProfile() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID positionId = UUID.randomUUID();
		UUID managerPositionId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		UUID jobRoleId = UUID.randomUUID();
		UserProfileResponse response = new UserProfileResponse(
				userId, "Person", "person@example.com", positionId, managerPositionId, teamId, jobRoleId,
				List.of(UserRole.USER), null);
		when(contexts.selfService(any(),any())).thenReturn(com.jm.simpleorgchart.history.HistoryTestContexts.administrator());
		when(service.update(any(), eq(userId), any(), any())).thenReturn(response);

		mockMvc.perform(put("/api/profile").with(login(userId)).with(csrf())
				.header("If-Match", "\"profile-" + "0".repeat(64) + "\"")
                .contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fullName":"Person","managerPositionId":"%s","teamId":"%s","jobRoleId":"%s"}
						""".formatted(managerPositionId, teamId, jobRoleId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.positionId").value(positionId.toString()))
				.andExpect(jsonPath("$.managerPositionId").value(managerPositionId.toString()))
				.andExpect(jsonPath("$.teamId").value(teamId.toString()))
				.andExpect(jsonPath("$.jobRoleId").value(jobRoleId.toString()))
				.andExpect(jsonPath("$.managerId").doesNotExist());
		verify(service).update(eq(com.jm.simpleorgchart.history.HistoryTestContexts.administrator()), eq(userId), any(), any());
	}

	private static RequestPostProcessor login(UUID userId) {
		Instant now = Instant.parse("2026-11-25T12:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "user"));
		LocalOidcUser principal = new LocalOidcUser(userId,
				new DefaultOidcUser(Set.of(() -> "ROLE_USER"), token));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(
					principal, Set.of(() -> "ROLE_USER"), "simple-org-chart"));
			return request;
		};
	}
}
