package com.jm.simpleorgchart.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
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
		"DELETE FROM org_position",
		"DELETE FROM job_role",
		"DELETE FROM team"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class SetupApiComponentTests extends PostgresIntegrationTest {

	@Autowired MockMvc mockMvc;
	@Autowired UserRepository userRepository;
	@Autowired JobRoleRepository jobRoleRepository;
	@Autowired PositionRepository positionRepository;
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
	void setupOwnerCanReadOnlyPrivacySafeManagerOptionsWhileOrdinaryEndpointStaysClosed() throws Exception {
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())).with(csrf()))
				.andExpect(status().isOk());

		JobRole managerRole = jobRoleRepository.saveAndFlush(JobRole.create("Director"));
		Position managerPosition = positionRepository.saveAndFlush(Position.create(null, null, managerRole));
		userRepository.saveAndFlush(User.create(
				"Manager Name", EmailAddress.of("private-manager@example.com"), managerPosition.getId(),
				Set.of(UserRole.USER)));
		User waiting = userRepository.saveAndFlush(User.provision(
				"Waiting", EmailAddress.of("waiting@example.com"), Set.of(UserRole.USER)));

		mockMvc.perform(get("/api/setup/position-options").with(localLogin(owner.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].*", hasSize(4)))
				.andExpect(jsonPath("$[0].id").value(managerPosition.getId().toString()))
				.andExpect(jsonPath("$[0].fullName").value("Manager Name"))
				.andExpect(jsonPath("$[0].jobRole").value("Director"))
				.andExpect(jsonPath("$[0].team").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$[0].email").doesNotExist())
				.andExpect(jsonPath("$[0].managerPositionId").doesNotExist());
		mockMvc.perform(get("/api/setup/position-options").with(localLogin(waiting.getId())))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/position-options").with(localLogin(owner.getId())))
				.andExpect(status().isForbidden());
	}

	@Test
	void invalidProfileUpdateDoesNotCompleteSetup() throws Exception {
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())).with(csrf()))
				.andExpect(status().isOk());
		long revisionBeforeRejectedProfile = revision();

		mockMvc.perform(put("/api/setup/profile").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("", UUID.randomUUID(), null, jobRoleRepository.findAll().getFirst().getId())))
				.andExpect(status().isBadRequest());

		assertThat(revision()).isEqualTo(revisionBeforeRejectedProfile);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.PROFILE);
		User persistedOwner = userRepository.findById(owner.getId()).orElseThrow();
		assertThat(persistedOwner.getFullName()).isEqualTo("Setup Owner");
		assertThat(persistedOwner.getOnboardingState()).isNotEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test
	void setupIgnoresSubmittedStructureAndCreatesARootPosition() throws Exception {
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Engineer\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/setup/team/skip").with(localLogin(owner.getId())).with(csrf()))
				.andExpect(status().isOk());
		UUID jobRoleId = setupRepository.findSingleton().orElseThrow().getJobRoleId();
		long revisionBeforeProfile = revision();

		mockMvc.perform(put("/api/setup/profile").with(localLogin(owner.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Changed", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.step").value("COMPLETE"));

		assertThat(revision()).isEqualTo(revisionBeforeProfile + 1);
		assertThat(setupRepository.findSingleton().orElseThrow().getStep()).isEqualTo(SetupStep.COMPLETE);
		User persistedOwner = userRepository.findById(owner.getId()).orElseThrow();
		Position root = positionRepository.findById(persistedOwner.getPositionId()).orElseThrow();
		assertThat(persistedOwner.getFullName()).isEqualTo("Changed");
		assertThat(root.getManagerPositionId()).isNull();
		assertThat(root.getTeamId()).isNull();
		assertThat(root.getJobRole().getId()).isEqualTo(jobRoleId);
		assertThat(persistedOwner.getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-25T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", userId.toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), token)));
	}

	private static String profileJson(String name, UUID managerPositionId, UUID teamId, UUID jobRoleId) {
		return """
				{"fullName":"%s","managerPositionId":%s,"teamId":%s,"jobRoleId":"%s","supplierName":null}
				""".formatted(name, json(managerPositionId), json(teamId), jobRoleId);
	}

	private static String json(UUID value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private long revision() {
		return setupRepository.findSingleton().orElseThrow().getOrganisationRevision();
	}
}
