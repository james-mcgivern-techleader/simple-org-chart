package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import com.jm.simpleorgchart.jobrole.JobRole;

@WebMvcTest(UserProfileController.class)
class UserProfileControllerTests {
	private static final JobRole TEST_ROLE = JobRole.create("Test Role");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private UserProfileService service;

	@Test
	void getsTheAuthenticatedUsersProfile() throws Exception {
		User user = user();
		when(service.get(user.getId())).thenReturn(user);

		mockMvc.perform(get("/api/profile").with(localLogin(user.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.*", hasSize(8)))
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("Profile User"))
				.andExpect(jsonPath("$.email").value("profile@example.com"));
		verify(service).get(user.getId());
	}

	@Test
	void updatesOnlyTheAuthenticatedUsersProfile() throws Exception {
		User user = user();
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		JobRole jobRole = JobRole.create("Engineer");
		user.replaceDetails(
				"Updated Name", user.getEmail(), managerId, teamId, jobRole, user.getRoles());
		when(service.update(eq(user.getId()), any(UserProfileCommand.class))).thenReturn(user);

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson("Updated Name", managerId, teamId, jobRole.getId(), "  External Partners Ltd  ")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Updated Name"))
				.andExpect(jsonPath("$.managerId").value(managerId.toString()))
				.andExpect(jsonPath("$.teamId").value(teamId.toString()))
				.andExpect(jsonPath("$.jobRoleId").value(jobRole.getId().toString()))
				.andExpect(jsonPath("$.email").value("profile@example.com"))
				.andExpect(jsonPath("$.roles[0]").value("USER"));
		ArgumentCaptor<UserProfileCommand> command = ArgumentCaptor.forClass(UserProfileCommand.class);
		verify(service).update(eq(user.getId()), command.capture());
		assertThat(command.getValue().supplierName()).isEqualTo("External Partners Ltd");
	}

	@Test
	void normalizesBlankSupplierNameAndRejectsMeaningfulOverlongSupplier() throws Exception {
		User user = user();
		when(service.update(eq(user.getId()), any(UserProfileCommand.class))).thenReturn(user);
		mockMvc.perform(put("/api/profile").with(localLogin(user.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content(profileJson("Profile User", null, null, TEST_ROLE.getId(), " ".repeat(201))))
				.andExpect(status().isOk());
		ArgumentCaptor<UserProfileCommand> command = ArgumentCaptor.forClass(UserProfileCommand.class);
		verify(service).update(eq(user.getId()), command.capture());
		assertThat(command.getValue().supplierName()).isNull();

		mockMvc.perform(put("/api/profile").with(localLogin(user.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content(profileJson("Profile User", null, null, TEST_ROLE.getId(), "x".repeat(201))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void rejectsFieldsOutsideTheProfileContract() throws Exception {
		User user = user();

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "fullName": "Changed",
						  "managerId": null,
						  "teamId": null,
						  "jobRoleId": null,
						  "email": "attacker@example.com",
						  "roles": ["ADMIN"]
						}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void rejectsBlankName() throws Exception {
		User user = user();

		mockMvc.perform(put("/api/profile")
				.with(localLogin(user.getId()))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(profileJson(" ", null, null, null)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void rejectsMissingOrNullJobRole() throws Exception {
		User user = user();
		String explicitNull = profileJson("Profile User", null, null, null);
		String missing = explicitNull.replace("  \"jobRoleId\": null,\n", "");

		mockMvc.perform(put("/api/profile").with(localLogin(user.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content(explicitNull))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/profile").with(localLogin(user.getId())).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content(missing))
				.andExpect(status().isBadRequest());
		verify(service, never()).update(any(), any());
	}

	private static RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-21T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "profile-user"));
		LocalOidcUser principal = new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}

	private static User user() {
		return User.create(
				"Profile User", EmailAddress.of("profile@example.com"), null, null, TEST_ROLE, Set.of(UserRole.USER));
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
				managerId == null ? "null" : "\"" + managerId + "\"",
				teamId == null ? "null" : "\"" + teamId + "\"",
				jobRoleId == null ? "null" : "\"" + jobRoleId + "\"",
				supplierName == null ? "null" : "\"" + supplierName + "\"");
	}
}
