package com.jm.simpleorgchart.user;

import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jm.simpleorgchart.PostgresIntegrationTest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Sql(statements = "DELETE FROM app_user", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@Test
	void createsReadsUpdatesAndDeletesUser() throws Exception {
		MvcResult createResult = mockMvc.perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Ada Lovelace", " Ada.Lovelace@Example.COM ", null, null, null, "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").value("ada.lovelace@example.com"))
				.andExpect(jsonPath("$.managerId").isEmpty())
				.andExpect(jsonPath("$.teamId").isEmpty())
				.andExpect(jsonPath("$.jobRole").isEmpty())
				.andExpect(jsonPath("$.roles[0]").value("USER"))
				.andReturn();
		UUID id = responseId(createResult);
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();

		assertThat(id.version()).isEqualTo(7);
		mockMvc.perform(get("/api/users/{id}", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.email").value("ada.lovelace@example.com"));

		mockMvc.perform(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(
						"Ada Byron",
						" ADA.LOVELACE@EXAMPLE.COM ",
						managerId,
						teamId,
						"Senior Software Engineer",
						"[\"USER\", \"ADMIN\"]")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.fullName").value("Ada Byron"))
				.andExpect(jsonPath("$.email").value("ada.lovelace@example.com"))
				.andExpect(jsonPath("$.managerId").value(managerId.toString()))
				.andExpect(jsonPath("$.teamId").value(teamId.toString()))
				.andExpect(jsonPath("$.jobRole").value("Senior Software Engineer"))
				.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
				.andExpect(jsonPath("$.roles[1]").value("USER"));

		mockMvc.perform(delete("/api/users/{id}", id))
				.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/users/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void listsUsersInIdentifierOrder() throws Exception {
		List<UUID> createdIds = new ArrayList<>();
		createdIds.add(create("first@example.com"));
		createdIds.add(create("second@example.com"));
		createdIds.add(create("third@example.com"));
		createdIds.sort(Comparator.naturalOrder());

		MvcResult listResult = mockMvc.perform(get("/api/users"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(3)))
				.andReturn();
		JsonNode response = jsonMapper.readTree(listResult.getResponse().getContentAsString());
		List<UUID> listedIds = new ArrayList<>();
		response.forEach(node -> listedIds.add(UUID.fromString(node.get("id").stringValue())));

		assertThat(listedIds).containsExactlyElementsOf(createdIds);
	}

	@Test
	void rejectsCaseInsensitiveDuplicateEmail() throws Exception {
		create("CaseSensitive@Example.COM");

		mockMvc.perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", " casesensitive@example.com ", null, null, "Engineer", "[\"USER\"]")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
	}

	@Test
	void returnsNotFoundForMissingReadReplaceAndDelete() throws Exception {
		UUID missingId = UUID.randomUUID();

		mockMvc.perform(get("/api/users/{id}", missingId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		mockMvc.perform(put("/api/users/{id}", missingId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Missing", "missing@example.com", null, null, "Engineer", "[\"USER\"]")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		mockMvc.perform(delete("/api/users/{id}", missingId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void rejectsMalformedAndOversizedCreateInputWithStableBadRequest() throws Exception {
		assertInvalidRequest(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Invalid", "a..b@example.com", null, null, "Engineer", "[\"USER\"]")));
		assertInvalidRequest(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("N".repeat(201), "valid@example.com", null, null, "Engineer", "[\"USER\"]")));
		assertInvalidRequest(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Valid", "valid@example.com", null, null, "R".repeat(201), "[\"USER\"]")));
	}

	@Test
	void rejectsOversizedReplaceInputWithStableBadRequest() throws Exception {
		UUID id = create("replace@example.com");

		assertInvalidRequest(put("/api/users/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("N".repeat(201), "replace@example.com", null, null, "Engineer", "[\"USER\"]")));
	}

	@Test
	void rejectsInvalidRoleArraysWithoutMutatingPersistence() throws Exception {
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("No User", "no-user@example.com", null, null, null, "[\"ADMIN\"]")));
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Duplicate", "duplicate-role@example.com", null, null, null, "[\"USER\", \"USER\"]")));
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Null", "null-role@example.com", null, null, null, "[null]")));
		assertInvalidRequest(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Unknown", "unknown-role@example.com", null, null, null, "[\"USER\", \"OWNER\"]")));
		mockMvc.perform(get("/api/users")).andExpect(jsonPath("$", hasSize(0)));
	}

	private UUID create(String email) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/users")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Example User", email, null, null, "Engineer", "[\"USER\"]")))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andReturn();
		return responseId(result);
	}

	private void assertInvalidRequest(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		mockMvc.perform(request)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").stringValue());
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
