package com.jm.simpleorgchart.user;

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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@WebMvcTest(UserController.class)
class UserControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private UserService service;

	@Test
	void createsUser() throws Exception {
		User created = user("ada@example.com");
		when(service.create(any(UserCommand.class))).thenReturn(created);

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Ada Lovelace", "Ada@Example.COM", null, null, "Engineer", "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/users/" + created.getId()))
				.andExpect(jsonPath("$.*", hasSize(7)))
				.andExpect(jsonPath("$.id").value(created.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("Example User"))
				.andExpect(jsonPath("$.email").value("ada@example.com"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.teamId").isEmpty())
				.andExpect(jsonPath("$.jobRole").value("Engineer"))
				.andExpect(jsonPath("$.roles[0]").value("USER"))
				.andExpect(jsonPath("$.username").doesNotExist());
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
	void listsUsers() throws Exception {
		User first = user("first@example.com");
		User second = user("second@example.com");
		when(service.list()).thenReturn(List.of(first, second));

		perform(get("/api/users"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$[1].id").value(second.getId().toString()));
	}

	@Test
	void searchesUsersByFullNameWithNarrowResponse() throws Exception {
		User first = user("first@example.com");
		first.replaceDetails("Li Wei", first.getEmail(), null, null, null, Set.of(UserRole.USER));
		User second = user("second@example.com");
		second.replaceDetails("Li Ming", second.getEmail(), null, null, "Director", Set.of(UserRole.USER));
		UserSearchQuery query = UserSearchQuery.of("Li ");
		when(service.search(query)).thenReturn(List.of(first, second));

		perform(get("/api/users/search").queryParam("query", "Li "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].*", hasSize(4)))
				.andExpect(jsonPath("$[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$[0].fullName").value("Li Wei"))
				.andExpect(jsonPath("$[0].email").value("first@example.com"))
				.andExpect(jsonPath("$[0].jobRole").isEmpty())
				.andExpect(jsonPath("$[0].managerId").doesNotExist())
				.andExpect(jsonPath("$[0].roles").doesNotExist())
				.andExpect(jsonPath("$[1].jobRole").value("Director"));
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
	void getsUserTree() throws Exception {
		User manager = user("manager@example.com");
		User report = user("report@example.com", manager.getId());
		when(service.getUserTree()).thenReturn(List.of(
				new UserTree(manager, List.of(new UserTree(report, List.of())))));

		perform(get("/api/users/tree"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].email").value("manager@example.com"))
				.andExpect(jsonPath("$[0].reports", hasSize(1)))
				.andExpect(jsonPath("$[0].reports[0].id").value(report.getId().toString()))
				.andExpect(jsonPath("$[0].reports[0].managerId").value(manager.getId().toString()))
				.andExpect(jsonPath("$[0].reports[0].reports").isEmpty());
	}

	@Test
	void replacesUser() throws Exception {
		User replaced = user("before@example.com");
		replaced.replaceDetails("After Name", EmailAddress.of("after@example.com"), null, null, "Manager", Set.of(UserRole.USER, UserRole.ADMIN));
		when(service.replace(eq(replaced.getId()), any(UserCommand.class))).thenReturn(replaced);

		perform(put("/api/users/{id}", replaced.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("After Name", "after@example.com", null, null, "Manager", "[\"USER\", \"ADMIN\"]")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(replaced.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("After Name"))
				.andExpect(jsonPath("$.email").value("after@example.com"))
				.andExpect(jsonPath("$.jobRole").value("Manager"))
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"));
	}

	@Test
	void deletesUser() throws Exception {
		UUID id = UUID.randomUUID();
		doNothing().when(service).delete(id);

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isNoContent());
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
						.content(requestJson("Ada", "not-an-email", null, null, "Engineer", "[\"USER\"]")),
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
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, "Engineer", "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/users"));
	}

	@Test
	void translatesDatabaseEmailConstraintRace() throws Exception {
		when(service.create(any(UserCommand.class))).thenThrow(new DataIntegrityViolationException(
				"write failed",
				new RuntimeException("constraint ux_app_user_email_lower")));

		perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, "Engineer", "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value("/api/users"));
	}

	@Test
	void returnsNotFoundWhenDeleteTargetIsMissing() throws Exception {
		UUID id = UUID.randomUUID();
		doThrow(new UserNotFoundException(id)).when(service).delete(id);

		perform(delete("/api/users/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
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
		Instant now = Instant.parse("2026-10-18T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "controller-admin"));
		LocalOidcUser principal = new LocalOidcUser(
				UUID.randomUUID(), new DefaultOidcUser(Set.of(), idToken));
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal)).with(csrf()));
	}

	private static User user(String email) {
		return user(email, null);
	}

	private static User user(String email, UUID managerId) {
		return User.create(
				"Example User",
				EmailAddress.of(email),
				managerId,
				null,
				"Engineer",
				Set.of(UserRole.USER));
	}

	private static String requestJson(
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			String jobRole,
			String roles) {
		return """
				{
				  "fullName": "%s",
				  "email": "%s",
				  "managerId": %s,
				  "teamId": %s,
				  "jobRole": %s,
				  "roles": %s
				}
				""".formatted(
				fullName,
				email,
				managerId == null ? "null" : "\"" + managerId + "\"",
				teamId == null ? "null" : "\"" + teamId + "\"",
				jobRole == null ? "null" : "\"" + jobRole + "\"",
				roles);
	}
}
