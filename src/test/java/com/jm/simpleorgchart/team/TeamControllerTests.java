package com.jm.simpleorgchart.team;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(TeamController.class)
class TeamControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TeamService service;

	@Test
	void translatesDatabaseNameConstraintRace() throws Exception {
		when(service.create(anyString(), anyString())).thenThrow(new DataIntegrityViolationException(
				"write failed",
				new RuntimeException("constraint ux_team_name_lower")));

		mockMvc.perform(post("/api/teams")
				.with(oidcLogin().oidcUser(principal()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Engineering\",\"colour\":\"#ffffff\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_TEAM_NAME"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/teams"));
	}

	private static LocalOidcUser principal() {
		Instant now = Instant.parse("2026-10-19T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "controller-admin"));
		return new LocalOidcUser(UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
	}
}
