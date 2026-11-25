package com.jm.simpleorgchart.jobrole;

import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
class JobRoleApiComponentTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JobRoleRepository jobRoleRepository;
	@Autowired
	private PositionRepository positionRepository;

	@Autowired
	private ApplicationSetupRepository setupRepository;

	private User administrator;

	@BeforeEach
	void setUp() {
		userRepository.deleteAll();
		positionRepository.deleteAll();
		jobRoleRepository.deleteAll();
		administrator = userRepository.save(User.provision(
				"Job Role Administrator",
				EmailAddress.of("job-role-admin@example.com"),
				Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void createsReadsListsReplacesAndDeletesJobRoles() throws Exception {
		long expectedRevision = revision();
		MvcResult createResult = perform(post("/api/job-roles")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Engineer")))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/job-roles/")))
				.andExpect(jsonPath("$.*", hasSize(2)))
				.andExpect(jsonPath("$.name").value("Engineer"))
				.andReturn();
		UUID id = responseId(createResult);
		assertThat(id.version()).isEqualTo(7);
		assertThat(revision()).isEqualTo(++expectedRevision);

		perform(get("/api/job-roles/{id}", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.name").value("Engineer"));

		perform(put("/api/job-roles/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Principal Engineer")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id.toString()))
				.andExpect(jsonPath("$.name").value("Principal Engineer"));
		assertThat(revision()).isEqualTo(++expectedRevision);

		perform(delete("/api/job-roles/{id}", id)).andExpect(status().isNoContent());
		assertThat(revision()).isEqualTo(++expectedRevision);
		perform(get("/api/job-roles/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("JOB_ROLE_NOT_FOUND"));
	}

	@Test
	void listsJobRolesInIdentifierOrder() throws Exception {
		List<UUID> createdIds = new ArrayList<>();
		createdIds.add(create("First"));
		createdIds.add(create("Second"));
		createdIds.add(create("Third"));
		createdIds.sort(Comparator.naturalOrder());

		MvcResult result = perform(get("/api/job-roles"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(3)))
				.andReturn();
		JsonNode response = jsonMapper.readTree(result.getResponse().getContentAsString());
		List<UUID> listedIds = new ArrayList<>();
		response.forEach(node -> listedIds.add(UUID.fromString(node.get("id").stringValue())));
		assertThat(listedIds).containsExactlyElementsOf(createdIds);
	}

	@Test
	void rejectsDuplicatesButAllowsCaseOnlySelfRename() throws Exception {
		UUID engineerId = create("Engineer");
		UUID designerId = create("Designer");
		create("CTO");

		long revisionBeforeRequest = revision();
		perform(post("/api/job-roles").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("engineer")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_JOB_ROLE_NAME"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest);
		revisionBeforeRequest = revision();
		perform(put("/api/job-roles/{id}", designerId).contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("ENGINEER")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_JOB_ROLE_NAME"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest);
		revisionBeforeRequest = revision();
		perform(put("/api/job-roles/{id}", engineerId).contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(" ENGINEER ")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("ENGINEER"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest + 1);
		revisionBeforeRequest = revision();
		perform(post("/api/job-roles").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(" CTO ")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_JOB_ROLE_NAME"));
		assertThat(revision()).isEqualTo(revisionBeforeRequest);
	}

	@Test
	void rejectsBlankOversizedAndMalformedIdentifiers() throws Exception {
		perform(post("/api/job-roles").contentType(MediaType.APPLICATION_JSON).content(requestJson(" ")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(post("/api/job-roles").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("N".repeat(201))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		perform(get("/api/job-roles/not-a-uuid"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void knownUsersCanReadButOnlyAdministratorsCanWrite() throws Exception {
		UUID roleId = create("Readable Role");
		User reader = userRepository.save(User.provision(
				"Job Role Reader",
				EmailAddress.of("job-role-reader@example.com"),
				Set.of(UserRole.USER)));

		performAs(get("/api/job-roles"), reader).andExpect(status().isOk());
		performAs(get("/api/job-roles/{id}", roleId), reader).andExpect(status().isOk());
		performAs(post("/api/job-roles").contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Forbidden")), reader)
				.andExpect(status().isForbidden());
		performAs(put("/api/job-roles/{id}", roleId).contentType(MediaType.APPLICATION_JSON)
				.content(requestJson("Forbidden")), reader)
				.andExpect(status().isForbidden());
		performAs(delete("/api/job-roles/{id}", roleId), reader).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/job-roles"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void rejectsDeletingAJobRoleAssignedToAUser() throws Exception {
		UUID roleId = create("Assigned Role");
		JobRole role = jobRoleRepository.findById(roleId).orElseThrow();
		Position position = positionRepository.saveAndFlush(Position.create(null, null, role));
		userRepository.save(User.create(
				"Assigned User",
				EmailAddress.of("assigned@example.com"),
				position.getId(),
				Set.of(UserRole.USER)));
		long revisionBeforeRejectedDelete = revision();

		perform(delete("/api/job-roles/{id}", roleId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("JOB_ROLE_IN_USE"));

		assertThat(jobRoleRepository.existsById(roleId)).isTrue();
		assertThat(revision()).isEqualTo(revisionBeforeRejectedDelete);
	}

	private UUID create(String name) throws Exception {
		return responseId(perform(post("/api/job-roles")
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(name)))
				.andExpect(status().isCreated())
				.andReturn());
	}

	private ResultActions perform(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
		return performAs(request, administrator);
	}

	private ResultActions performAs(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			User user) throws Exception {
		Instant now = Instant.parse("2026-10-20T10:00:00Z");
		OidcIdToken idToken = new OidcIdToken("test-id-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", "job-role-admin"));
		LocalOidcUser principal = new LocalOidcUser(user.getId(), new DefaultOidcUser(Set.of(), idToken));
		return mockMvc.perform(request.with(oidcLogin().oidcUser(principal)).with(csrf()));
	}

	private UUID responseId(MvcResult result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.getResponse().getContentAsString()).get("id").stringValue());
	}

	private long revision() {
		return setupRepository.findSingleton().orElseThrow().getOrganisationRevision();
	}

	private static String requestJson(String name) {
		return "{\"name\":\"" + name + "\"}";
	}
}
