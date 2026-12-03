package com.jm.simpleorgchart.auth;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;

import jakarta.servlet.http.Cookie;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
		"app.mcp.enabled=true",
		"app.mcp.cursor-encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
		"app.mcp.clients[0].id=codex",
		"app.mcp.clients[0].token-digest=sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
		"app.mcp.clients[0].enabled=true"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ConfiguredApplicationTest
@Sql(statements = { "DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM job_role" },
		executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class SecurityComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;
	@Autowired
	private JobRoleRepository jobRoleRepository;
	@Autowired
	private PositionRepository positionRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void historyRequiresAKnownLocalAdministratorAndNeverCachesDenials() throws Exception {
		User reader = saveUser("history-reader@example.com", Set.of(UserRole.USER));
		for (String path : java.util.List.of("/api/history", "/api/history/head", "/api/history/00000000-0000-0000-0000-000000000012")) {
			mockMvc.perform(get(path).with(localLogin(reader))).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"));
			mockMvc.perform(get(path).with(localLogin(UUID.randomUUID()))).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"));
			mockMvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control", "no-store"));
		}
	}

	@Test
	void browserAdminSessionCannotAuthenticateMcp() throws Exception {
		User admin = saveUser("mcp-browser-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		MockHttpSession session = new MockHttpSession();
		mockMvc.perform(get("/api/users").session(session).with(localLogin(admin)))
				.andExpect(status().isOk());
		mockMvc.perform(post("/mcp").secure(true).session(session))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", "Bearer realm=\"simple-org-chart-mcp\""))
				.andExpect(header().doesNotExist("Location"))
				.andExpect(content().string(""));
		mockMvc.perform(get("/api/users").session(session))
				.andExpect(status().isOk());
	}

	@Test
	void mcpTokenCannotAuthenticateBrowserApi() throws Exception {
		mockMvc.perform(get("/api/users").header("Authorization", "Bearer abc"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(header().doesNotExist("WWW-Authenticate"));
	}

	@Test
	void gatesOwnerAndWaitingUsersUntilSetupCompletes() throws Exception {
		User owner = saveUser("setup-owner@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		User waiting = saveUser("setup-waiting@example.com", Set.of(UserRole.USER));
		jdbcTemplate.update("""
				UPDATE application_setup
				SET owner_user_id = ?, step = 'JOB_ROLE', job_role_id = NULL, team_id = NULL
				WHERE id = 1
				""", owner.getId());
		CsrfExchange csrf = csrfExchange();

		mockMvc.perform(get("/api/teams").with(localLogin(owner))).andExpect(status().isOk());
		mockMvc.perform(post("/api/users").with(localLogin(owner))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content(userJson("blocked-owner@example.com")))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/setup/job-role").with(localLogin(owner))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Initial role\"}"))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/users").with(localLogin(waiting))).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/session").with(localLogin(waiting))).andExpect(status().isOk())
				.andExpect(jsonPath("$.setup.access").value("WAITING"));
		mockMvc.perform(get("/api/csrf").with(localLogin(waiting))).andExpect(status().isOk());
		mockMvc.perform(get("/org-chart").with(localLogin(waiting)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk());

		com.jm.simpleorgchart.ConfiguredApplicationTestSupport.resetBaseline(jdbcTemplate);
		mockMvc.perform(get("/api/users").with(localLogin(waiting))).andExpect(status().isForbidden());
	}

	@Test
	void keepsLandingAndStaticAssetsPublicWhileApiRequiresJsonAuthentication() throws Exception {
		mockMvc.perform(get("/").accept(MediaType.TEXT_HTML)).andExpect(status().isOk());
		mockMvc.perform(get("/index.html").accept(MediaType.TEXT_HTML)).andExpect(status().isOk());
		mockMvc.perform(get("/app-config.js")).andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith("application/javascript"));
		mockMvc.perform(get("/favicon.svg")).andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith("image/svg+xml"));
		mockMvc.perform(get("/api/users").accept(MediaType.TEXT_HTML))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void organisationHealthUsesPersistedLocalRolesForAttentionDetails() throws Exception {
		User user = saveUser("health-user@example.com", Set.of(UserRole.USER));
		User admin = saveUser("health-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Health root"));
		positionRepository.saveAndFlush(Position.create(null, null, role));
		positionRepository.saveAndFlush(Position.create(null, null, role));

		mockMvc.perform(get("/api/organisation-health"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/organisation-health").with(localLogin(user)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.overview.totalPeople").value(2))
				.andExpect(jsonPath("$.attention").doesNotExist());
		mockMvc.perform(get("/api/organisation-health").with(localLogin(admin)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.overview.totalPeople").value(2))
				.andExpect(jsonPath("$.attention").exists())
				.andExpect(jsonPath("$.attention.additionalRootCount").value(1))
				.andExpect(jsonPath("$.attention.rootCandidates[0].vacant").value(true));
	}

	@Test
	void publishesConventionalCsrfTokenWithoutAuthentication() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.parameterName").value("_csrf"))
				.andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie()
						.exists("XSRF-TOKEN"))
				.andReturn();
		CsrfResponse response = jsonMapper.readValue(
				result.getResponse().getContentAsByteArray(), CsrfResponse.class);
		org.assertj.core.api.Assertions.assertThat(result.getResponse().getCookies())
				.singleElement()
				.extracting(Cookie::getValue)
				.isEqualTo(response.token());
	}

	@Test
	void advertisedCsrfHeaderAndTokenAuthorizeARealUnsafeRequest() throws Exception {
		User admin = saveUser("round-trip-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		CsrfExchange csrf = csrfExchange();

		mockMvc.perform(post("/api/users")
				.with(localLogin(admin))
				.cookie(csrf.cookie())
				.header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON)
				.content(userJson("round-trip-created@example.com")))
				.andExpect(status().isCreated());
	}

	@Test
	void spaCsrfMasksRequestAttributeWhileRawHeaderAndMaskedFormRemainAccepted() throws Exception {
		User admin = saveUser("spa-csrf-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		MockHttpSession session = new MockHttpSession();
		MvcResult exposure = mockMvc.perform(get("/api/session")
				.session(session)
				.with(localLogin(admin)))
				.andExpect(status().isOk())
				.andReturn();
		CsrfToken exposedToken = (CsrfToken) exposure.getRequest()
				.getAttribute(CsrfToken.class.getName());
		String maskedToken = exposedToken.getToken();
		Cookie rawCookie = exposure.getResponse().getCookie("XSRF-TOKEN");

		org.assertj.core.api.Assertions.assertThat(rawCookie).isNotNull();
		org.assertj.core.api.Assertions.assertThat(maskedToken)
				.isNotBlank()
				.isNotEqualTo(rawCookie.getValue());
		mockMvc.perform(previewCreate()
				.session(session)
				.with(localLogin(admin))
				.cookie(rawCookie)
				.header(exposedToken.getHeaderName(), rawCookie.getValue()))
				.andExpect(status().isCreated());
		mockMvc.perform(post("/logout")
				.session(session)
				.with(localLogin(admin))
				.cookie(rawCookie)
				.param(exposedToken.getParameterName(), maskedToken))
				.andExpect(status().is3xxRedirection());
	}

	@Test
	void anonymousUnsafeApiRequestsReturnJsonUnauthorizedBeforeCsrfDenial() throws Exception {
		UUID id = UUID.randomUUID();
		mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(userJson("anonymous-post@example.com")))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(put("/api/users/{id}", id).contentType(MediaType.APPLICATION_JSON)
				.content(userJson("anonymous-put@example.com")))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(delete("/api/users/{id}", id))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void authenticatedUserCanReadButCannotWriteAndMissingLocalUserIsDenied() throws Exception {
		User user = saveUser("reader@example.com", Set.of(UserRole.USER));
		CsrfExchange csrf = csrfExchange();
		mockMvc.perform(get("/api/users").with(localLogin(user)))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/users").with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content(userJson("blocked@example.com")))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(post("/api/users").with(localLogin(UUID.randomUUID()))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content(userJson("missing@example.com")))
				.andExpect(status().isForbidden());
	}

	@Test
	void manageUsersPageAndUserReadApiRequireAdmin() throws Exception {
		User user = saveUser("page-reader@example.com", Set.of(UserRole.USER));
		User admin = saveUser("page-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));

		mockMvc.perform(get("/users").with(localLogin(user)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/users/").with(localLogin(user)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/users").with(localLogin(user)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/users").with(localLogin(admin)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk());
	}

	@Test
	void manageTeamsPageRequiresAdminWhileTeamReadApiRemainsAvailable() throws Exception {
		User user = saveUser("team-page-reader@example.com", Set.of(UserRole.USER));
		User admin = saveUser("team-page-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));

		mockMvc.perform(get("/teams").with(localLogin(user)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/teams/").with(localLogin(user)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/teams").with(localLogin(user)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/teams").with(localLogin(admin)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk());
	}

	@Test
	void manageJobRolesPageRequiresAdminWhileJobRoleReadApiRemainsAvailable() throws Exception {
		User user = saveUser("job-role-page-reader@example.com", Set.of(UserRole.USER));
		User admin = saveUser("job-role-page-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));

		mockMvc.perform(get("/job-roles").with(localLogin(user)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/job-roles/").with(localLogin(user)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/job-roles").with(localLogin(user)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/job-roles").with(localLogin(admin)).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk());
	}

	@Test
	void userSearchRequiresAdmin() throws Exception {
		User user = saveUser("search-reader@example.com", Set.of(UserRole.USER));
		User admin = saveUser("search-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));

		mockMvc.perform(get("/api/users/search").queryParam("query", "Local").with(localLogin(user)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/users/search").queryParam("query", "Local").with(localLogin(admin)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/users/search").queryParam("query", "Local"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/users/search").queryParam("query", "Local")
				.with(localLogin(UUID.randomUUID())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void teamSearchRequiresKnownUserButNotAdmin() throws Exception {
		User user = saveUser("team-search-reader@example.com", Set.of(UserRole.USER));
		User admin = saveUser("team-search-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));

		mockMvc.perform(get("/api/teams/search").queryParam("query", "Local").with(localLogin(user)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/teams/search").queryParam("query", "Local").with(localLogin(admin)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/teams/search").queryParam("query", "Local"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/teams/search").queryParam("query", "Local")
				.with(localLogin(UUID.randomUUID())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void focusedOrgChartRequiresKnownUserButNotAdmin() throws Exception {
		User user = saveUser("focused-reader@example.com", Set.of(UserRole.USER));
		User admin = saveUser("focused-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		UUID teamId = teamRepository.saveAndFlush(com.jm.simpleorgchart.team.Team.create("Focused Team", "#123abc")).getId();
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Focused Role"));
		Position position = positionRepository.saveAndFlush(Position.create(null, teamId, role));
		user.assignPosition(position.getId());
		userRepository.saveAndFlush(user);
		jdbcTemplate.update("UPDATE app_user SET onboarding_state='PROFILE_PENDING' WHERE id=?", user.getId());

		for (String route : java.util.List.of("/api/org-chart/focused-position/" + position.getId(),
				"/api/org-chart/positions/" + position.getId() + "/reports")) {
			mockMvc.perform(get(route).with(localLogin(user))).andExpect(status().isOk());
			mockMvc.perform(get(route).with(localLogin(admin))).andExpect(status().isOk());
			mockMvc.perform(get(route)).andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
			mockMvc.perform(get(route).with(localLogin(UUID.randomUUID()))).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		}


		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", user.getId()).with(localLogin(user)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", user.getId()).with(localLogin(admin)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", user.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/org-chart/focused-user/{userId}", user.getId())
				.with(localLogin(UUID.randomUUID())))
				.andExpect(status().isForbidden())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamId).with(localLogin(user)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamId).with(localLogin(admin)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamId))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/org-chart/focused-team/{teamId}", teamId)
				.with(localLogin(UUID.randomUUID())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void adminWriteRequiresCsrfAndCurrentDatabaseRole() throws Exception {
		User user = saveUser("roles@example.com", Set.of(UserRole.USER));
		CsrfExchange csrf = csrfExchange();
		mockMvc.perform(post("/api/users").with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content(userJson("before@example.com")))
				.andExpect(status().isForbidden());

		user.replacePersonDetails(user.getFullName(), user.getEmail(), user.getSupplierName(),
				Set.of(UserRole.USER, UserRole.ADMIN));
		user = userRepository.saveAndFlush(user);
		mockMvc.perform(post("/api/users").with(localLogin(user))
				.contentType(MediaType.APPLICATION_JSON).content(userJson("without-csrf@example.com")))
				.andExpect(status().isForbidden())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(post("/api/users").with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), "invalid-token")
				.contentType(MediaType.APPLICATION_JSON).content(userJson("invalid-csrf@example.com")))
				.andExpect(status().isForbidden())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(post("/api/users").with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content(userJson("created@example.com")))
				.andExpect(status().isCreated());

		user.replacePersonDetails(user.getFullName(), user.getEmail(), user.getSupplierName(), Set.of(UserRole.USER));
		userRepository.saveAndFlush(user);
		mockMvc.perform(post("/api/users").with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token())
				.contentType(MediaType.APPLICATION_JSON).content(userJson("after@example.com")))
				.andExpect(status().isForbidden());
	}

	@Test
	void userImportPreviewEndpointsRequireAKnownAdministrator() throws Exception {
		UUID previewId = UUID.randomUUID();
		User user = saveUser("preview-reader@example.com", Set.of(UserRole.USER));
		UUID unknownUserId = UUID.randomUUID();
		CsrfExchange csrf = csrfExchange();

		mockMvc.perform(previewCreate()).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/imports/users/previews/{id}", previewId))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/imports/users/previews/{id}/revalidations", previewId))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(confirmation(previewId))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(previewCreate().with(localLogin(unknownUserId))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/imports/users/previews/{id}", previewId).with(localLogin(unknownUserId)))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/imports/users/previews/{id}/revalidations", previewId)
				.with(localLogin(unknownUserId))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isForbidden());
		mockMvc.perform(confirmation(previewId).with(localLogin(unknownUserId))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isForbidden());

		mockMvc.perform(previewCreate().with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/imports/users/previews/{id}", previewId).with(localLogin(user)))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/imports/users/previews/{id}/revalidations", previewId)
				.with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isForbidden());
		mockMvc.perform(confirmation(previewId).with(localLogin(user))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isForbidden());
	}

	@Test
	void userImportPreviewPostsRequireValidCsrf() throws Exception {
		User admin = saveUser("preview-csrf-admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		UUID previewId = UUID.randomUUID();
		CsrfExchange csrf = csrfExchange();

		mockMvc.perform(previewCreate().with(localLogin(admin)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(previewCreate().with(localLogin(admin))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), "invalid-token"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(post("/api/imports/users/previews/{id}/revalidations", previewId)
				.with(localLogin(admin)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(post("/api/imports/users/previews/{id}/revalidations", previewId)
				.with(localLogin(admin))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), "invalid-token"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(confirmation(previewId).with(localLogin(admin)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(confirmation(previewId).with(localLogin(admin))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), "invalid-token"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(confirmation(previewId).with(localLogin(admin))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("IMPORT_PREVIEW_NOT_FOUND"));
	}

	@Test
	void anonymousHtmlLandingRemainsSafe() throws Exception {
		mockMvc.perform(get("/").queryParam("loginError", "details-that-must-not-render").accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("details-that-must-not-render"))));
	}

	@Test
	void callbackFailureRedirectsSafelyWithoutEstablishingAuthenticatedSession() throws Exception {
		MockHttpSession callbackSession = new MockHttpSession();
		try (AuthenticationLogCapture logs = new AuthenticationLogCapture()) {
			mockMvc.perform(get("/login/oauth2/code/simple-org-chart").session(callbackSession)
					.queryParam("error", "access_denied")
					.queryParam("error_description", "provider-secret-detail")
					.queryParam("state", "invalid-state")
					.accept(MediaType.TEXT_HTML))
					.andExpect(status().is3xxRedirection())
					.andExpect(header().string("Location", "/?loginError"));
			mockMvc.perform(get("/api/session").session(callbackSession))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.authenticated").value(false))
					.andExpect(jsonPath("$.user").doesNotExist());
			org.assertj.core.api.Assertions.assertThat(logs.events()).singleElement().satisfies(event -> {
				org.assertj.core.api.Assertions.assertThat(event.getKeyValuePairs())
						.anySatisfy(pair -> {
							org.assertj.core.api.Assertions.assertThat(pair.key).isEqualTo("category");
							org.assertj.core.api.Assertions.assertThat(pair.value).isEqualTo("protocol");
						});
				org.assertj.core.api.Assertions.assertThat(event.getFormattedMessage()).doesNotContain("provider-secret-detail", "invalid-state");
				org.assertj.core.api.Assertions.assertThat(event.getThrowableProxy()).isNull();
			});
		}
	}

	@Test
	void logoutInvalidatesLocalSessionAndRedirectsToProviderEndSession() throws Exception {
		User admin = saveUser("admin@example.com", Set.of(UserRole.USER, UserRole.ADMIN));
		CsrfExchange csrf = csrfExchange();
		MockHttpSession session = new MockHttpSession();
		mockMvc.perform(previewCreate().session(session).with(localLogin(admin))
				.cookie(csrf.cookie()).header(csrf.response().headerName(), csrf.response().token()))
				.andExpect(status().isCreated());
		mockMvc.perform(post("/logout").session(session).with(localLogin(admin))
				.cookie(csrf.cookie()).param(csrf.response().parameterName(), csrf.response().token()))
				.andExpect(status().is3xxRedirection())
				.andExpect(header().string("Location", startsWith("https://browser.example.test/logout?")));
		org.assertj.core.api.Assertions.assertThat(session.isInvalid()).isTrue();
	}

	private static org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder previewCreate() {
		MockMultipartFile file = new MockMultipartFile("file", "users.csv", "text/csv",
				"Name,Email,Role,Admin\nImported,imported@example.com,Imported Role,false\n"
						.getBytes(StandardCharsets.UTF_8));
		MockMultipartFile settings = new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
				"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8));
		return multipart("/api/imports/users/drafts").file(file).file(settings);
	}

	private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder confirmation(UUID previewId) {
		return post("/api/imports/users/previews/{id}/confirmations", previewId)
				.header("If-Match", "\"security-preview-etag\"")
				.header("Idempotency-Key", "00000000-0000-0000-0000-000000000021");
	}

	private User saveUser(String email, Set<UserRole> roles) {
		return userRepository.saveAndFlush(User.provision("Local User", EmailAddress.of(email), roles));
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor localLogin(User user) {
		return localLogin(user.getId());
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor localLogin(UUID userId) {
		Instant now = Instant.parse("2026-10-18T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("id-token-value", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "subject-123", "email", "local@example.com"));
		LocalOidcUser principal = new LocalOidcUser(userId, new DefaultOidcUser(Set.of(), idToken));
		return oidcLogin().oidcUser(principal).clientRegistration(clientRegistration());
	}

	private CsrfExchange csrfExchange() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie()
						.exists("XSRF-TOKEN"))
				.andReturn();
		CsrfResponse response = jsonMapper.readValue(result.getResponse().getContentAsByteArray(), CsrfResponse.class);
		return new CsrfExchange(response, result.getResponse().getCookie("XSRF-TOKEN"));
	}

	private record CsrfExchange(CsrfResponse response, Cookie cookie) {
	}

	private static ClientRegistration clientRegistration() {
		return ClientRegistration.withRegistrationId("simple-org-chart")
				.clientId("simple-org-chart")
				.clientSecret("secret")
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
				.redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
				.scope("openid", "profile", "email")
				.authorizationUri("https://browser.example.test/authorize")
				.tokenUri("http://oidc:8080/token")
				.userInfoUri("http://oidc:8080/userinfo")
				.userNameAttributeName("sub")
				.jwkSetUri("http://oidc:8080/jwks")
				.issuerUri("https://issuer.example.test")
				.providerConfigurationMetadata(Map.of("end_session_endpoint", "https://browser.example.test/logout"))
				.clientName("Simple Org Chart")
				.build();
	}

	private String userJson(String email) {
		Position position = positionRepository.saveAndFlush(Position.create(null, null, requiredRole()));
		return """
				{"fullName":"Created User","email":"%s","positionId":"%s","roles":["USER"]}
				""".formatted(email, position.getId());
	}

	private JobRole requiredRole() {
		return jobRoleRepository.findAll().stream().findFirst()
				.orElseGet(() -> jobRoleRepository.saveAndFlush(JobRole.create("Security Test Role")));
	}
}
