package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;

@WebMvcTest(UserController.class)
class UserControllerTests {
	private static final JobRole TEST_ROLE = JobRole.create("Test Role");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private UserService service;

	@Test
	void createsUser() throws Exception {
		JobRole jobRole = JobRole.create("Engineer");
		User created = user("ada@example.com", null, jobRole);
		when(service.create(any(UserCommand.class))).thenReturn(created);

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Ada Lovelace", "Ada@Example.COM", null, null, jobRole.getId(), "  External Partners Ltd  ", "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/users/" + created.getId()))
				.andExpect(jsonPath("$.*", hasSize(8)))
				.andExpect(jsonPath("$.id").value(created.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("Example User"))
				.andExpect(jsonPath("$.email").value("ada@example.com"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.teamId").isEmpty())
				.andExpect(jsonPath("$.jobRoleId").value(jobRole.getId().toString()))
				.andExpect(jsonPath("$.roles[0]").value("USER"))
				.andExpect(jsonPath("$.supplierName").isEmpty())
				.andExpect(jsonPath("$.username").doesNotExist());
		ArgumentCaptor<UserCommand> command = ArgumentCaptor.forClass(UserCommand.class);
		verify(service).create(command.capture());
		assertThat(command.getValue().supplierName()).isEqualTo("External Partners Ltd");
	}

	@Test
	void rejectsMissingOrNullJobRole() throws Exception {
		String explicitNull = requestJson(
				"Ada Lovelace", "ada@example.com", null, null, null, "[\"USER\"]");
		String missing = explicitNull.replace("  \"jobRoleId\": null,\n", "");

		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(explicitNull))
				.andExpect(status().isBadRequest());
		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(missing))
				.andExpect(status().isBadRequest());
	}

	@Test
	void normalizesBlankSupplierNameBeforeCreatingUser() throws Exception {
		when(service.create(any(UserCommand.class))).thenReturn(user("blank@example.com"));

		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Blank", "blank@example.com", null, null, TEST_ROLE.getId(), "   ", "[\"USER\"]")))
				.andExpect(status().isCreated());

		ArgumentCaptor<UserCommand> command = ArgumentCaptor.forClass(UserCommand.class);
		verify(service).create(command.capture());
		assertThat(command.getValue().supplierName()).isNull();
	}

	@Test
	void rejectsMeaningfulOverlongSupplierButAcceptsWhitespaceOnlySupplier() throws Exception {
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Long", "long@example.com", null, null, TEST_ROLE.getId(), "x".repeat(201), "[\"USER\"]")), "/api/users");
		when(service.create(any(UserCommand.class))).thenReturn(user("spaces@example.com"));
		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Spaces", "spaces@example.com", null, null, TEST_ROLE.getId(), " ".repeat(201), "[\"USER\"]")))
				.andExpect(status().isCreated());
	}

	@Test
	void getsUser() throws Exception {
		User user = user("get@example.com");
		when(service.get(user.getId())).thenReturn(user);

		perform(get("/api/users/{id}", user.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.email").value("get@example.com"));
	}

	@Test
	void listsUsersWithDefaultPaging() throws Exception {
		User first = user("first@example.com");
		User second = user("second@example.com");
		UserListQuery query = UserListQuery.of(0, 25, "fullName", "asc", null, null, null);
		when(service.list(query)).thenReturn(new UserListPage(List.of(first, second), 0, 25, 2, 1));

		perform(get("/api/users"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.*", hasSize(5)))
				.andExpect(jsonPath("$.users", hasSize(2)))
				.andExpect(jsonPath("$.users[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$.users[1].id").value(second.getId().toString()))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(25))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.totalPages").value(1));
		verify(service).list(query);
	}

	@Test
	void passesEveryPagingSearchSortAndFilterParameter() throws Exception {
		UserListQuery query = UserListQuery.of(
				2, 50, "jobRole", "desc", "supplierName", "External", "incomplete-profile");
		when(service.list(query)).thenReturn(new UserListPage(List.of(), 2, 50, 101, 3));

		perform(get("/api/users")
				.queryParam("page", "2")
				.queryParam("size", "50")
				.queryParam("sort", "jobRole")
				.queryParam("direction", "desc")
				.queryParam("searchField", "supplierName")
				.queryParam("query", "External")
				.queryParam("healthFilter", "incomplete-profile"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.users").isEmpty())
				.andExpect(jsonPath("$.page").value(2))
				.andExpect(jsonPath("$.size").value(50))
				.andExpect(jsonPath("$.totalElements").value(101))
				.andExpect(jsonPath("$.totalPages").value(3));
		verify(service).list(query);
	}

	@Test
	void rejectsInvalidUserListParameters() throws Exception {
		assertInvalidRequest(get("/api/users").queryParam("page", "-1"), "/api/users");
		for (String size : List.of("0", "24", "26", "101")) {
			assertInvalidRequest(get("/api/users").queryParam("size", size), "/api/users");
		}
		assertInvalidRequest(get("/api/users").queryParam("sort", "manager"), "/api/users");
		assertInvalidRequest(get("/api/users").queryParam("direction", "sideways"), "/api/users");
		assertInvalidRequest(get("/api/users").queryParam("searchField", "manager").queryParam("query", "Ada"),
				"/api/users");
		assertInvalidRequest(get("/api/users").queryParam("healthFilter", "unknown"), "/api/users");
		assertInvalidRequest(get("/api/users").queryParam("searchField", "fullName")
				.queryParam("query", "a".repeat(201)), "/api/users");
		assertInvalidRequest(get("/api/users").queryParam("searchField", "fullName"), "/api/users");
		assertInvalidRequest(get("/api/users").queryParam("query", "Ada"), "/api/users");
	}

	@Test
	void searchesUsersByFullNameWithNarrowResponse() throws Exception {
		User first = User.provision("Li Wei", EmailAddress.of("first@example.com"), Set.of(UserRole.USER));
		JobRole director = JobRole.create("Director");
		User second = user("second@example.com");
		second.replaceDetails("Li Ming", second.getEmail(), null, null, director, Set.of(UserRole.USER));
		UserSearchQuery query = UserSearchQuery.of("Li ");
		when(service.search(query)).thenReturn(List.of(first, second));

		perform(get("/api/users/search").queryParam("query", "Li "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].*", hasSize(5)))
				.andExpect(jsonPath("$[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$[0].fullName").value("Li Wei"))
				.andExpect(jsonPath("$[0].email").value("first@example.com"))
				.andExpect(jsonPath("$[0].jobRoleId").isEmpty())
				.andExpect(jsonPath("$[0].jobRoleName").isEmpty())
				.andExpect(jsonPath("$[0].managerId").doesNotExist())
				.andExpect(jsonPath("$[0].teamId").doesNotExist())
				.andExpect(jsonPath("$[0].roles").doesNotExist())
				.andExpect(jsonPath("$[1].jobRoleId").value(director.getId().toString()))
				.andExpect(jsonPath("$[1].jobRoleName").value("Director"));
		verify(service).search(query);
	}

	@Test
	void acceptsTwoHundredCharacterSearchQuery() throws Exception {
		String query = "A".repeat(200);
		when(service.search(UserSearchQuery.of(query))).thenReturn(List.of());

		perform(get("/api/users/search").queryParam("query", query))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void rejectsMissingOrInvalidSearchQuery() throws Exception {
		assertInvalidRequest(get("/api/users/search"), "/api/users/search");
		assertInvalidRequest(get("/api/users/search").queryParam("query", "Li"), "/api/users/search");
		assertInvalidRequest(get("/api/users/search").queryParam("query", " li"), "/api/users/search");
		assertInvalidRequest(get("/api/users/search").queryParam("query", "   "), "/api/users/search");
		assertInvalidRequest(
				get("/api/users/search").queryParam("query", "A".repeat(201)),
				"/api/users/search");
	}

	@Test
	void noLongerExposesTreeFromUserController() throws Exception {
		perform(get("/api/users/tree"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void replacesUser() throws Exception {
		JobRole manager = JobRole.create("Manager");
		User replaced = user("before@example.com");
		UUID actorId = UUID.randomUUID();
		replaced.replaceDetails("After Name", EmailAddress.of("after@example.com"), null, null, manager, Set.of(UserRole.USER, UserRole.ADMIN));
		when(service.replace(eq(actorId), eq(replaced.getId()), any(UserCommand.class))).thenReturn(replaced);

		perform(put("/api/users/{id}", replaced.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("After Name", "after@example.com", null, null, manager.getId(), "[\"USER\", \"ADMIN\"]")), actorId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(replaced.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("After Name"))
				.andExpect(jsonPath("$.email").value("after@example.com"))
				.andExpect(jsonPath("$.jobRoleId").value(manager.getId().toString()))
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"));
		ArgumentCaptor<UUID> actor = ArgumentCaptor.forClass(UUID.class);
		verify(service).replace(actor.capture(), eq(replaced.getId()), any(UserCommand.class));
		assertThat(actor.getValue()).isEqualTo(actorId);
	}

	@Test
	void deletesUser() throws Exception {
		UUID id = UUID.randomUUID();
		UUID actorId = UUID.randomUUID();
		doNothing().when(service).delete(actorId, id);

		perform(delete("/api/users/{id}", id), actorId)
				.andExpect(status().isNoContent());
		verify(service).delete(actorId, id);
	}

	@Test
	void rejectsBlankRequiredFields() throws Exception {
		assertInvalidRequest(
				post("/api/users").contentType(MediaType.APPLICATION_JSON)
						.content(requestJson(" ", "valid@example.com", null, null, null, "[]")),
				"/api/users");
	}

	@Test
	void rejectsInvalidEmail() throws Exception {
		when(service.create(argThat(command -> command.email().equals("not-an-email"))))
				.thenThrow(new IllegalArgumentException("Email address is invalid"));

		assertInvalidRequest(
				post("/api/users").contentType(MediaType.APPLICATION_JSON)
						.content(requestJson("Ada", "not-an-email", null, null, null, "[\"USER\"]")),
				"/api/users");
	}

	@Test
	void rejectsInvalidRoleArrays() throws Exception {
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("No User", "no-user@example.com", null, null, null, "[\"ADMIN\"]")),
				"/api/users");
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, null, "[\"USER\", \"USER\"]")),
				"/api/users");
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Null", "null@example.com", null, null, null, "[null]")),
				"/api/users");
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Unknown", "unknown@example.com", null, null, null, "[\"USER\", \"OWNER\"]")),
				"/api/users");
	}

	@Test
	void rejectsMalformedJson() throws Exception {
		assertInvalidRequest(
				post("/api/users").contentType(MediaType.APPLICATION_JSON).content("{"),
				"/api/users");
	}

	@Test
	void rejectsMalformedPathUuid() throws Exception {
		assertInvalidRequest(get("/api/users/not-a-uuid"), "/api/users/not-a-uuid");
	}

	@Test
	void returnsNotFoundError() throws Exception {
		UUID id = UUID.randomUUID();
		when(service.get(id)).thenThrow(new UserNotFoundException(id));

		perform(get("/api/users/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void returnsDuplicateEmailError() throws Exception {
		when(service.create(any(UserCommand.class)))
				.thenThrow(new DuplicateEmailException(EmailAddress.of("duplicate@example.com")));

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, TEST_ROLE.getId(), "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/users"));
	}

	@Test
	void returnsReportingCycleConflictWithoutInternalDetails() throws Exception {
		UUID id = UUID.randomUUID();
		when(service.replace(any(UUID.class), eq(id), any(UserCommand.class))).thenThrow(new ReportingCycleException());

		perform(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Cycle", "cycle@example.com", UUID.randomUUID(), null, TEST_ROLE.getId(), "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("REPORTING_CYCLE"))
				.andExpect(jsonPath("$.message").value("Reporting line would create a cycle"))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void returnsSelfAdminChangeConflictWhenReplacingUser() throws Exception {
		UUID id = UUID.randomUUID();
		when(service.replace(any(UUID.class), eq(id), any(UserCommand.class)))
				.thenThrow(new SelfAdminChangeNotAllowedException());

		perform(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Administrator", "administrator@example.com", null, null, TEST_ROLE.getId(), "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("SELF_ADMIN_CHANGE_NOT_ALLOWED"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.message", not(org.hamcrest.Matchers.containsString("SQL"))))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void returnsAdministratorRequiredConflictWhenReplacingUser() throws Exception {
		UUID id = UUID.randomUUID();
		when(service.replace(any(UUID.class), eq(id), any(UserCommand.class)))
				.thenThrow(new AdministratorRequiredException());

		perform(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Administrator", "administrator@example.com", null, null, TEST_ROLE.getId(), "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("ADMINISTRATOR_REQUIRED"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.message", not(org.hamcrest.Matchers.containsString("SQL"))))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void translatesDatabaseEmailConstraintRace() throws Exception {
		when(service.create(any(UserCommand.class))).thenThrow(new DataIntegrityViolationException(
				"write failed",
				new RuntimeException("constraint ux_app_user_email_lower")));

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, TEST_ROLE.getId(), "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/users"));
	}

	@Test
	void returnsNotFoundWhenDeleteTargetIsMissing() throws Exception {
		UUID id = UUID.randomUUID();
		doThrow(new UserNotFoundException(id)).when(service).delete(any(UUID.class), eq(id));

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void returnsConflictWhenDeletingManagerWithReports() throws Exception {
		UUID id = UUID.randomUUID();
		doThrow(new UserInUseException(id)).when(service).delete(any(UUID.class), eq(id));

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("USER_IN_USE"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void returnsSelfAdminChangeConflictWhenDeletingUser() throws Exception {
		UUID id = UUID.randomUUID();
		doThrow(new SelfAdminChangeNotAllowedException()).when(service).delete(any(UUID.class), eq(id));

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("SELF_ADMIN_CHANGE_NOT_ALLOWED"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.message", not(org.hamcrest.Matchers.containsString("SQL"))))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void returnsAdministratorRequiredConflictWhenDeletingUser() throws Exception {
		UUID id = UUID.randomUUID();
		doThrow(new AdministratorRequiredException()).when(service).delete(any(UUID.class), eq(id));

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.*", hasSize(4)))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("ADMINISTRATOR_REQUIRED"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.message", not(org.hamcrest.Matchers.containsString("SQL"))))
				.andExpect(jsonPath("$.path").value("/api/users/" + id));
	}

	@Test
	void translatesDatabaseManagerConstraintRaceWithoutSqlDetails() throws Exception {
		when(service.create(any(UserCommand.class))).thenThrow(new DataIntegrityViolationException(
				"write failed", new RuntimeException("constraint fk_app_user_manager SQL details")));

		perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Unknown", "unknown@example.com", null, null, TEST_ROLE.getId(), "[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("Manager does not exist"))
				.andExpect(jsonPath("$.message").value(not(org.hamcrest.Matchers.containsString("SQL"))));
	}

	private void assertInvalidRequest(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			String path) throws Exception {
		perform(request)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value(path));
	}

	private ResultActions perform(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		return perform(request, UUID.randomUUID());
	}

	private ResultActions perform(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			UUID actorId) throws Exception {
		Instant now = Instant.parse("2026-10-18T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "controller-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				actorId, new DefaultOidcUser(Set.of(), idToken));
		return mockMvc.perform(request.with(localLogin(principal)).with(csrf()));
	}

	private static RequestPostProcessor localLogin(LocalOidcUser principal) {
		return request -> {
			request.setUserPrincipal(new OAuth2AuthenticationToken(principal, Set.of(), "simple-org-chart"));
			return request;
		};
	}

	private static User user(String email) {
		return user(email, null);
	}

	private static User user(String email, UUID managerId) {
		return user(email, managerId, TEST_ROLE);
	}

	private static User user(String email, UUID managerId, JobRole jobRole) {
		return User.create(
				"Example User",
				EmailAddress.of(email),
				managerId,
				null,
				jobRole,
				Set.of(UserRole.USER));
	}

	private static String requestJson(
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			String supplierName,
			String roles) {
		return """
				{
				  "fullName": "%s",
				  "email": "%s",
				  "managerId": %s,
				  "teamId": %s,
				  "jobRoleId": %s,
				  "supplierName": %s,
				  "roles": %s
				}
				""".formatted(
				fullName,
				email,
				managerId == null ? "null" : "\"" + managerId + "\"",
				teamId == null ? "null" : "\"" + teamId + "\"",
				jobRoleId == null ? "null" : "\"" + jobRoleId + "\"",
				supplierName == null ? "null" : "\"" + supplierName + "\"",
				roles);
	}

	private static String requestJson(String fullName, String email, UUID managerId, UUID teamId, UUID jobRoleId, String roles) {
		return requestJson(fullName, email, managerId, teamId, jobRoleId, null, roles);
	}
}
