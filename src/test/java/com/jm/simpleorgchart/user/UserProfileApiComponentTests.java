package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = "DELETE FROM app_user", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserProfileApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;

	@BeforeEach
	void clearCatalogues() {
		jobRoleRepository.deleteAll();
		teamRepository.deleteAll();
	}

	@Test
	void authenticatedUserReadsAndUpdatesOnlyTheirOwnEditableProfile() throws Exception {
		User user = saveUser("Profile User", "profile@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		User manager = saveUser("Manager", "manager@example.com", Set.of(UserRole.USER));
		Team team = teamRepository.saveAndFlush(Team.create("Platform", "#123456"));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));

		mockMvc.perform(get("/api/profile").with(localLogin(user.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.email").value("profile@example.com"));

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Updated Profile", manager.getId(), team.getId(), jobRole.getId(), "  External Partners Ltd  ")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("Updated Profile"))
				.andExpect(jsonPath("$.managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$.teamId").value(team.getId().toString()))
				.andExpect(jsonPath("$.jobRoleId").value(jobRole.getId().toString()))
				.andExpect(jsonPath("$.email").value("profile@example.com"))
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"))
				.andExpect(jsonPath("$.supplierName").value("External Partners Ltd"));

		User persisted = userRepository.findById(user.getId()).orElseThrow();
		assertThat(persisted.getEmail()).isEqualTo(EmailAddress.of("profile@example.com"));
		assertThat(persisted.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(persisted.getSupplierName()).isEqualTo("External Partners Ltd");
		assertThat(persisted.getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Updated Profile", manager.getId(), team.getId(), jobRole.getId(), "   ")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.supplierName").isEmpty());
		assertThat(userRepository.findById(user.getId()).orElseThrow().getSupplierName()).isNull();
	}

	@Test
	void rejectsSelfManagerWithoutChangingTheProfile() throws Exception {
		User user = saveUser("Profile User", "profile@example.com", Set.of(UserRole.USER));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed Name", user.getId(), null, jobRole.getId())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		assertThat(userRepository.findById(user.getId()).orElseThrow().getFullName()).isEqualTo("Profile User");
		assertThat(userRepository.findById(user.getId()).orElseThrow().getOnboardingState())
				.isNotEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test
	void rejectsUnknownManagerAndTeamWithoutChangingTheProfile() throws Exception {
		User user = saveUser("Profile User", "profile@example.com", Set.of(UserRole.USER));
		JobRole jobRole = jobRoleRepository.saveAndFlush(JobRole.create("Engineer"));

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed Name", UUID.randomUUID(), null, jobRole.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed Name", null, UUID.randomUUID(), jobRole.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));

		User persisted = userRepository.findById(user.getId()).orElseThrow();
		assertThat(persisted.getFullName()).isEqualTo("Profile User");
		assertThat(persisted.getManagerId()).isNull();
		assertThat(persisted.getTeamId()).isNull();
		assertThat(persisted.getOnboardingState()).isNotEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test
	void rejectsDescendantAsManagerWithoutChangingAnyPersistedProfileField() throws Exception {
		Team originalTeam = teamRepository.saveAndFlush(Team.create("Original Team", "#123456"));
		JobRole originalRole = jobRoleRepository.saveAndFlush(JobRole.create("Original Role"));
		User owner = userRepository.saveAndFlush(User.create(
				"Original Name",
				EmailAddress.of("owner@example.com"),
				null,
				originalTeam.getId(),
				originalRole,
				"Original Supplier",
				Set.of(UserRole.USER, UserRole.ADMIN)));
		User descendant = userRepository.saveAndFlush(User.create(
				"Descendant",
				EmailAddress.of("descendant@example.com"),
				owner.getId(),
				null,
				originalRole,
				Set.of(UserRole.USER)));
		Team changedTeam = teamRepository.saveAndFlush(Team.create("Changed Team", "#654321"));
		JobRole changedRole = jobRoleRepository.saveAndFlush(JobRole.create("Changed Role"));

		mockMvc.perform(put("/api/profile")
				.with(localLogin(owner.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson(
						"Changed Name",
						descendant.getId(),
						changedTeam.getId(),
						changedRole.getId(),
						"Changed Supplier")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("REPORTING_CYCLE"))
				.andExpect(jsonPath("$.message").value("Reporting line would create a cycle"))
				.andExpect(jsonPath("$.path").value("/api/profile"));

		User persisted = userRepository.findById(owner.getId()).orElseThrow();
		assertThat(persisted.getFullName()).isEqualTo("Original Name");
		assertThat(persisted.getEmail()).isEqualTo(EmailAddress.of("owner@example.com"));
		assertThat(persisted.getManagerId()).isNull();
		assertThat(persisted.getTeamId()).isEqualTo(originalTeam.getId());
		assertThat(persisted.getJobRole().getId()).isEqualTo(originalRole.getId());
		assertThat(persisted.getSupplierName()).isEqualTo("Original Supplier");
		assertThat(persisted.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(persisted.getOnboardingState()).isNotEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test
	void protectsProfileReadsAndWritesWithAuthenticationAndCsrf() throws Exception {
		User user = saveUser("Profile User", "profile@example.com", Set.of(UserRole.USER));

		mockMvc.perform(get("/api/profile"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/profile").with(localLogin(UUID.randomUUID())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed Name", null, null, null)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	private User saveUser(String name, String email, Set<UserRole> roles) {
		return userRepository.saveAndFlush(User.provision(name, EmailAddress.of(email), roles));
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-21T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "profile-user"));
		LocalOidcUser principal = new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
		return oidcLogin().oidcUser(principal);
	}

	private static String profileJson(String fullName, UUID managerId, UUID teamId, UUID jobRoleId) {
		return profileJson(fullName, managerId, teamId, jobRoleId, null);
	}

	private static String profileJson(String fullName, UUID managerId, UUID teamId, UUID jobRoleId, String supplierName) {
		return """
				{
				  "fullName": "%s",
				  "managerId": %s,
				  "teamId": %s,
				  "jobRoleId": %s,
				  "supplierName": %s
				}
				""".formatted(
				fullName,
				jsonUuid(managerId),
				jsonUuid(teamId),
				jsonUuid(jobRoleId),
				supplierName == null ? "null" : "\"" + supplierName + "\"");
	}

	private static String jsonUuid(UUID value) {
		return value == null ? "null" : "\"" + value + "\"";
	}
}
