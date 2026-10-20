package com.jm.simpleorgchart.orgchart;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@AutoConfigureMockMvc
class OrgChartApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	private User reader;

	@BeforeEach
	void setUp() {
		userRepository.deleteAll();
		teamRepository.deleteAll();
		jobRoleRepository.deleteAll();
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123abc"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Director"));
		reader = userRepository.saveAndFlush(User.create(
				"Reader", EmailAddress.of("reader@example.com"), null, team.getId(), role, Set.of(UserRole.USER)));
		userRepository.saveAndFlush(User.create(
				"Report", EmailAddress.of("report@example.com"), reader.getId(), null, null, Set.of(UserRole.USER)));
	}

	@Test
	void recognizedUserReadsEnrichedForestAndOldTreeHandlerIsAbsent() throws Exception {
		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].team.name").value("Platform"))
				.andExpect(jsonPath("$[0].jobRole.name").value("Director"))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].team").isEmpty())
				.andExpect(jsonPath("$[0].reports[0].jobRole").isEmpty());

		mockMvc.perform(get("/api/users/tree").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void administratorCanReadThroughRequiredUserMembership() throws Exception {
		reader.replaceDetails(reader.getFullName(), reader.getEmail(), null, reader.getTeamId(), reader.getJobRole(),
				Set.of(UserRole.USER, UserRole.ADMIN));
		userRepository.saveAndFlush(reader);

		mockMvc.perform(get("/api/org-chart").with(oidcLogin().oidcUser(principal(reader))))
				.andExpect(status().isOk());
	}

	@Test
	void anonymousRequestReceivesJsonUnauthorized() throws Exception {
		mockMvc.perform(get("/api/org-chart"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private static LocalOidcUser principal(User user) {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), idToken));
	}
}
