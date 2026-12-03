package com.jm.simpleorgchart.jobrole;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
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
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.api.PostgresConstraintTestException;

@WebMvcTest(JobRoleController.class)
class JobRoleControllerTests {

	@MockitoBean private com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts;
	@org.junit.jupiter.api.BeforeEach
	void historyContext() {
		org.mockito.Mockito.lenient().when(contexts.administrator(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull())).thenReturn(administrator());
	}

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private JobRoleService service;

	@Test
	void translatesDatabaseNameConstraintRace() throws Exception {
		when(service.create(org.mockito.ArgumentMatchers.any(), anyString())).thenThrow(
				PostgresConstraintTestException.violation("ux_job_role_name_lower"));

		mockMvc.perform(post("/api/job-roles")
				.with(login())
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_JOB_ROLE_NAME"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/job-roles"));
	}

	@Test
	void translatesStructuredPositionReferenceConstraint() throws Exception {
		when(service.create(org.mockito.ArgumentMatchers.any(), anyString())).thenThrow(
				PostgresConstraintTestException.violation("fk_org_position_job_role"));

		mockMvc.perform(post("/api/job-roles")
				.with(login())
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("JOB_ROLE_IN_USE"))
				.andExpect(jsonPath("$.message").value("Job role is assigned to one or more positions"));
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor login() {
		return request -> {
			var principal = principal();
			request.setUserPrincipal(new org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken(principal, principal.getAuthorities(), "test"));
			return request;
		};
	}

	private static LocalOidcUser principal() {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "controller-admin"));
		return new LocalOidcUser(UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
	}
}
