package com.jm.simpleorgchart.setup;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(SetupController.class)
class SetupControllerTests {

	@Autowired MockMvc mockMvc;
	@MockitoBean SetupWorkflowService service;

	@Test
	void createsJobRoleForAuthenticatedOwnerAndReturnsExactProgress() throws Exception {
		UUID owner = UUID.randomUUID();
		UUID role = UUID.randomUUID();
		when(service.createJobRole(eq(owner), any())).thenReturn(
				new SetupStatus(SetupAccess.OWNER, SetupStep.TEAM, role, null));

		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(3)))
				.andExpect(jsonPath("$.access").value("OWNER"))
				.andExpect(jsonPath("$.step").value("TEAM"))
				.andExpect(jsonPath("$.jobRoleId").value(role.toString()));
		verify(service).createJobRole(eq(owner), any());
	}

	@Test
	void validatesInputAndRejectsClientUserId() throws Exception {
		UUID owner = UUID.randomUUID();
		var login = localLogin(owner);
		mockMvc.perform(post("/api/setup/job-role").with(login).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner)).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Engineer\",\"userId\":\"" + UUID.randomUUID() + "\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void mapsOwnershipAndStepErrors() throws Exception {
		UUID owner = UUID.randomUUID();
		when(service.skipTeam(owner)).thenThrow(new SetupOwnerRequiredException());
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner)).with(csrf()))
				.andExpect(status().isForbidden())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("SETUP_OWNER_REQUIRED"))
				.andExpect(jsonPath("$.message").value("The setup owner is required"))
				.andExpect(jsonPath("$.path").value("/api/setup/team/skip"));

		org.mockito.Mockito.reset(service);
		when(service.skipTeam(owner)).thenThrow(new SetupStepConflictException(SetupStep.TEAM, SetupStep.PROFILE));
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner)).with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(content().contentType(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("SETUP_STEP_CONFLICT"))
				.andExpect(jsonPath("$.message").value("Setup step must be TEAM but was PROFILE"))
				.andExpect(jsonPath("$.path").value("/api/setup/team/skip"));
	}

	private static LocalOidcUser principal(UUID userId) {
		Instant now = Instant.parse("2026-10-25T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "setup-owner"));
		return new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), token));
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		LocalOidcUser principal = principal(userId);
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}
}
