package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@SpringBootTest
@AutoConfigureMockMvc
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id = NULL, step = 'UNCLAIMED', job_role_id = NULL, team_id = NULL WHERE id = 1",
		"DELETE FROM app_user",
		"DELETE FROM job_role",
		"DELETE FROM team"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class SetupApiComponentTests extends PostgresIntegrationTest {

	@Autowired MockMvc mockMvc;
	@Autowired UserRepository userRepository;
	@Autowired JobRoleRepository jobRoleRepository;
	@Autowired ApplicationSetupRepository setupRepository;
	private User owner;

	@BeforeEach
	void claimSetup() {
		owner = userRepository.saveAndFlush(User.provision(
				"Setup Owner", EmailAddress.of("owner@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));
		ApplicationSetup setup = setupRepository.findSingleton().orElseThrow();
		setup.claim(owner.getId());
		setupRepository.saveAndFlush(setup);
	}

	@Test
	void runsOrderedWorkflowAndRejectsRetriesNonOwnersAndMissingCsrf() throws Exception {
		long expectedRevision = revision();
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.step").value("TEAM"));
		assertThat(jobRoleRepository.count()).isEqualTo(1);
		assertThat(revision()).isEqualTo(++expectedRevision);

		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer 2\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SETUP_STEP_CONFLICT"));
		assertThat(jobRoleRepository.count()).isEqualTo(1);
		assertThat(revision()).isEqualTo(expectedRevision);

		User waiting = userRepository.saveAndFlush(User.provision(
				"Waiting", EmailAddress.of("waiting@example.com"), Set.of(UserRole.USER)));
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(waiting.getId())).with(csrf()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SETUP_OWNER_REQUIRED"));
		assertThat(revision()).isEqualTo(expectedRevision);
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())))
				.andExpect(status().isForbidden());
		assertThat(revision()).isEqualTo(expectedRevision);

		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())).with(csrf()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.step").value("PROFILE"));
		assertThat(revision()).isEqualTo(expectedRevision);
		UUID roleId = jobRoleRepository.findAll().getFirst().getId();
		mockMvc.perform(put("/api/setup/profile").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Configured Admin", null, null, roleId)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.step").value("COMPLETE"));
		assertThat(revision()).isEqualTo(++expectedRevision);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.COMPLETE);
		User completedOwner = userRepository.findById(owner.getId()).orElseThrow();
		assertThat(completedOwner.getFullName()).isEqualTo("Configured Admin");
		assertThat(completedOwner.getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test
	void teamSetupIncrementsRevisionOnce() throws Exception {
		long expectedRevision = revision();
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.step").value("TEAM"));
		assertThat(revision()).isEqualTo(++expectedRevision);

		mockMvc.perform(post("/api/setup/team").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Platform\",\"colour\":\"#123abc\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.step").value("PROFILE"));
		assertThat(revision()).isEqualTo(++expectedRevision);
		assertThat(setupRepository.findSingleton().orElseThrow().getTeamId()).isNotNull();
	}

	@Test
	void failedProfileUpdateRollsBackWithoutCompletingSetup() throws Exception {
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())).with(csrf()))
				.andExpect(status().isOk());
		long revisionBeforeRejectedProfile = revision();

		mockMvc.perform(put("/api/setup/profile").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed", owner.getId(), null, jobRoleRepository.findAll().getFirst().getId())))
				.andExpect(status().isBadRequest());

		assertThat(revision()).isEqualTo(revisionBeforeRejectedProfile);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.PROFILE);
		User persistedOwner = userRepository.findById(owner.getId()).orElseThrow();
		assertThat(persistedOwner.getFullName()).isEqualTo("Setup Owner");
		assertThat(persistedOwner.getOnboardingState()).isNotEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test
	void reportingCycleRollsBackOwnerProfileAndSetupCompletion() throws Exception {
		JobRole descendantRole = jobRoleRepository.saveAndFlush(JobRole.create("Descendant Role"));
		User descendant = userRepository.saveAndFlush(User.create(
				"Descendant",
				EmailAddress.of("descendant@example.com"),
				owner.getId(),
				null,
				descendantRole,
				Set.of(UserRole.USER)));
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())).with(csrf()))
				.andExpect(status().isOk());
		UUID jobRoleId = setupRepository.findSingleton().orElseThrow().getJobRoleId();
		long revisionBeforeRejectedProfile = revision();

		mockMvc.perform(put("/api/setup/profile").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed", descendant.getId(), null, jobRoleId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("REPORTING_CYCLE"))
				.andExpect(jsonPath("$.message").value("Reporting line would create a cycle"))
				.andExpect(jsonPath("$.path").value("/api/setup/profile"));

		assertThat(revision()).isEqualTo(revisionBeforeRejectedProfile);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.PROFILE);
		User persistedOwner = userRepository.findById(owner.getId()).orElseThrow();
		assertThat(persistedOwner.getFullName()).isEqualTo("Setup Owner");
		assertThat(persistedOwner.getManagerId()).isNull();
		assertThat(persistedOwner.getJobRole()).isNull();
		assertThat(persistedOwner.getOnboardingState()).isNotEqualTo(UserOnboardingState.COMPLETE);
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-25T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), token)));
	}

	private static String profileJson(String name, UUID managerId, UUID teamId, UUID jobRoleId) {
		return """
				{"fullName":"%s","managerId":%s,"teamId":%s,"jobRoleId":"%s","supplierName":null}
				""".formatted(name, json(managerId), json(teamId), jobRoleId);
	}

	private static String json(UUID value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private long revision() {
		return setupRepository.findSingleton().orElseThrow().getOrganisationRevision();
	}
}
