package com.jm.simpleorgchart.importworkflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ConfiguredApplicationTest
@Sql(statements = {
	"DELETE FROM app_user",
	"DELETE FROM org_position",
	"DELETE FROM team",
	"DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ImportHttpContractTests extends PostgresIntegrationTest {

	private static final String ID = "00000000-0000-0000-0000-000000000001";
	private static final String RAW_CSRF_TOKEN_ATTRIBUTE =
			"org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors"
					+ "$CsrfRequestPostProcessor$TestCsrfTokenRepository.TOKEN";

	@Autowired MockMvc mockMvc;
	@Autowired UserRepository users;
	@Autowired JsonMapper jsonMapper;
	private User administrator;

	@BeforeEach
	void setUp() {
		administrator = users.saveAndFlush(User.provision(
				"Admin", EmailAddress.of("admin@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@ParameterizedTest
	@ValueSource(strings = {"users", "organisation"})
	void emptyWorkflowHasOneCanonicalRepresentation(String type) throws Exception {
		mockMvc.perform(get("/api/imports/" + type + "/workflow").with(login(administrator)))
				.andExpect(status().isOk())
				.andExpect(header().doesNotExist("ETag"))
				.andExpect(content().json("{\"kind\":\"empty\"}", true));
	}

	@ParameterizedTest
	@ValueSource(strings = {"users", "organisation"})
	void existingResourceMutationRequiresOneStrongIfMatch(String type) throws Exception {
		String path = "/api/imports/" + type + "/previews/" + ID + "/revalidations";
		mockMvc.perform(post(path).with(login(administrator)).with(plainHeaderCsrf()))
				.andExpect(status().isPreconditionRequired())
				.andExpect(content().contentType("application/json"))
				.andExpect(jsonPath("$.*").value(org.hamcrest.Matchers.hasSize(4)))
				.andExpect(jsonPath("$.status").value(428))
				.andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"))
				.andExpect(jsonPath("$.message").value("If-Match is required"))
				.andExpect(jsonPath("$.path").value(
						"/api/imports/" + type + "/previews/{previewId}/revalidations"));

		mockMvc.perform(post(path).with(login(administrator)).with(plainHeaderCsrf())
				.header("If-Match", "\"one\"", "\"two\""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"/api/" + "user-import-workflow",
		"/api/" + "user-import-drafts/" + ID,
		"/api/" + "user-import-previews/" + ID,
		"/api/" + "organisation-import-workflow",
		"/api/" + "organisation-import-drafts/" + ID,
		"/api/" + "organisation-import-previews/" + ID
	})
	void legacyRoutesAreAbsent(String path) throws Exception {
		mockMvc.perform(get(path).with(login(administrator))).andExpect(status().isNotFound());
	}

	@Test
	void workflowAndErrorEnvelopesOmitNullExtensionsAndUseLowercaseKinds() {
		String workflow = jsonMapper.writeValueAsString(ImportWorkflowResponse.draft(Map.of("id", ID)));
		String error = jsonMapper.writeValueAsString(ImportApiError.basic(
				412, "IMPORT_PRECONDITION_FAILED", "Import resource changed",
				"/api/imports/users/previews/private@example.com/revalidations"));

		assertThat(workflow).isEqualTo("{\"kind\":\"draft\",\"draft\":{\"id\":\"" + ID + "\"}}");
		assertThat(error)
				.contains("\"path\":\"/api/imports/users/previews/{previewId}/revalidations\"")
				.doesNotContain("issues", "workflow", "private@example.com");
	}

	private static RequestPostProcessor login(User user) {
		Instant now = Instant.parse("2026-11-06T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300), Map.of(
				"iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(
				user.getId(), new DefaultOidcUser(Set.of(), token)));
	}

	private static RequestPostProcessor plainHeaderCsrf() {
		return request -> {
			csrf().asHeader().postProcessRequest(request);
			CsrfToken rawToken = (CsrfToken) request.getAttribute(RAW_CSRF_TOKEN_ATTRIBUTE);
			request.removeHeader(rawToken.getHeaderName());
			request.addHeader(rawToken.getHeaderName(), rawToken.getToken());
			return request;
		};
	}
}
