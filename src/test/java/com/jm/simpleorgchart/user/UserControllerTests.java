package com.jm.simpleorgchart.user;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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

		mockMvc.perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Ada Lovelace", "Ada@Example.COM", null, null, "Engineer")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/users/" + created.getId()))
				.andExpect(jsonPath("$.*", hasSize(6)))
				.andExpect(jsonPath("$.id").value(created.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("Example User"))
				.andExpect(jsonPath("$.email").value("ada@example.com"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.teamId").isEmpty())
				.andExpect(jsonPath("$.role").value("Engineer"))
				.andExpect(jsonPath("$.username").doesNotExist());
	}

	@Test
	void getsUser() throws Exception {
		User user = user("get@example.com");
		when(service.get(user.getId())).thenReturn(user);

		mockMvc.perform(get("/api/users/{id}", user.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.email").value("get@example.com"));
	}

	@Test
	void listsUsers() throws Exception {
		User first = user("first@example.com");
		User second = user("second@example.com");
		when(service.list()).thenReturn(List.of(first, second));

		mockMvc.perform(get("/api/users"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].id").value(first.getId().toString()))
				.andExpect(jsonPath("$[1].id").value(second.getId().toString()));
	}

	@Test
	void replacesUser() throws Exception {
		User replaced = user("before@example.com");
		replaced.replaceDetails("After Name", EmailAddress.of("after@example.com"), null, null, "Manager");
		when(service.replace(eq(replaced.getId()), any(UserCommand.class))).thenReturn(replaced);

		mockMvc.perform(put("/api/users/{id}", replaced.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("After Name", "after@example.com", null, null, "Manager")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(replaced.getId().toString()))
				.andExpect(jsonPath("$.fullName").value("After Name"))
				.andExpect(jsonPath("$.email").value("after@example.com"))
				.andExpect(jsonPath("$.role").value("Manager"));
	}

	@Test
	void deletesUser() throws Exception {
		UUID id = UUID.randomUUID();
		doNothing().when(service).delete(id);

		mockMvc.perform(delete("/api/users/{id}", id))
				.andExpect(status().isNoContent());
	}

	@Test
	void rejectsBlankRequiredFields() throws Exception {
		assertInvalidRequest(
				post("/api/users").contentType(MediaType.APPLICATION_JSON)
						.content(requestJson(" ", "valid@example.com", null, null, " ")),
				"/api/users");
	}

	@Test
	void rejectsInvalidEmail() throws Exception {
		when(service.create(argThat(command -> command.email().equals("not-an-email"))))
				.thenThrow(new IllegalArgumentException("Email address is invalid"));

		assertInvalidRequest(
				post("/api/users").contentType(MediaType.APPLICATION_JSON)
						.content(requestJson("Ada", "not-an-email", null, null, "Engineer")),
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

		mockMvc.perform(get("/api/users/{id}", id))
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

		mockMvc.perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, "Engineer")))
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

		mockMvc.perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate@example.com", null, null, "Engineer")))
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

		mockMvc.perform(delete("/api/users/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	private void assertInvalidRequest(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			String path) throws Exception {
		mockMvc.perform(request)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message", not(blankOrNullString())))
				.andExpect(jsonPath("$.path").value(path));
	}

	private static User user(String email) {
		return User.create("Example User", EmailAddress.of(email), null, null, "Engineer");
	}

	private static String requestJson(
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			String role) {
		return """
				{
				  "fullName": "%s",
				  "email": "%s",
				  "managerId": %s,
				  "teamId": %s,
				  "role": "%s"
				}
				""".formatted(
				fullName,
				email,
				managerId == null ? "null" : "\"" + managerId + "\"",
				teamId == null ? "null" : "\"" + teamId + "\"",
				role);
	}
}
