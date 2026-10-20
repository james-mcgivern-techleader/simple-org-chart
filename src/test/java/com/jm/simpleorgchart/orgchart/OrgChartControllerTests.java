package com.jm.simpleorgchart.orgchart;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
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
				Set.of(UserRole.USER, UserRole.ADMIN));
		User report = user("Report", "report@example.com", manager.getId(), null, null,
				Set.of(UserRole.USER));
		when(service.getOrgChart()).thenReturn(List.of(
				new OrgChartNode(manager, team, role, List.of(
						new OrgChartNode(report, null, null, List.of())))));

		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(manager.getId()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].*", hasSize(8)))
				.andExpect(jsonPath("$[0].id").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].fullName").value("Manager"))
				.andExpect(jsonPath("$[0].email").value("manager@example.com"))
				.andExpect(jsonPath("$[0].managerId").isEmpty())
				.andExpect(jsonPath("$[0].roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$[0].roles[1]").value("USER"))
				.andExpect(jsonPath("$[0].team.id").value(team.getId().toString()))
				.andExpect(jsonPath("$[0].team.name").value("Platform"))
				.andExpect(jsonPath("$[0].team.colour").value("#123abc"))
				.andExpect(jsonPath("$[0].jobRole.id").value(role.getId().toString()))
				.andExpect(jsonPath("$[0].jobRole.name").value("Director"))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].reports[0].team").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].jobRole").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].reports").isEmpty())
				.andExpect(jsonPath("$[0].teamId").doesNotExist())
				.andExpect(jsonPath("$[0].jobRoleId").doesNotExist());
	}

	private static User user(
			String name,
			String email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			Set<UserRole> roles) {
		return User.create(name, EmailAddress.of(email), managerId, teamId, jobRole, roles);
	}

	private static LocalOidcUser principal(UUID userId) {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
	}
}
