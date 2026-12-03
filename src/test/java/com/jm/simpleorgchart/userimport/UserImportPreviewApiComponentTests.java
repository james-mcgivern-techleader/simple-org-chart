package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ConfiguredApplicationTest
@Sql(statements = {
		"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role",
		"UPDATE application_setup SET organisation_revision = 0 WHERE id = 1"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportPreviewApiComponentTests extends PostgresIntegrationTest {
	private static final String RAW_CSRF_TOKEN_ATTRIBUTE =
			"org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors"
					+ "$CsrfRequestPostProcessor$TestCsrfTokenRepository.TOKEN";

	@Autowired private com.jm.simpleorgchart.position.PositionRepository positions;
	@Autowired private MockMvc mockMvc;
	@Autowired private JsonMapper jsonMapper;
	@Autowired private UserRepository users;
	@Autowired private JobRoleRepository roles;
	@Autowired private TeamService teams;

	private JobRole role;
	private User administrator;

	@BeforeEach
	void setUp() {
		role = roles.saveAndFlush(JobRole.create("Current Role"));
		administrator = users.saveAndFlush(ImportTestFixtures.createUser(
				positions, "Preview Administrator", EmailAddress.of("preview-admin@example.com"),
				null, null, role, Set.of(UserRole.USER, UserRole.ADMIN)));
	}

	@Test
	void directPreviewCreationIsNotMappedAndCannotReplaceTheCurrentDraft() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult draft = createDraft(session, "draft@example.com");

		mockMvc.perform(multipart("/api/imports/users/previews")
				.file(csv("direct@example.com"))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{}".getBytes(StandardCharsets.UTF_8)))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isNotFound());

		mockMvc.perform(get(draft.getResponse().getHeader(HttpHeaders.LOCATION))
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.draft.id").value(body(draft).get("id").stringValue()));
	}

	@Test
	void draftGeneratedAndRevalidatedPreviewsHaveMandatoryRevisionsAndNoRevalidatableProperty() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult generated = createPreview(session, "generated@example.com");

		assertThat(body(generated).get("capturedOrganisationRevision").isIntegralNumber()).isTrue();
		mockMvc.perform(get(generated.getResponse().getHeader(HttpHeaders.LOCATION))
				.session(session).with(localLogin(administrator)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview." + "revalid" + "atable").doesNotExist())
				.andExpect(jsonPath("$.preview.capturedOrganisationRevision").isNumber())
				.andExpect(jsonPath("$.preview.currentOrganisationRevision").isNumber());

		mockMvc.perform(post(generated.getResponse().getHeader(HttpHeaders.LOCATION) + "/revalidations")
				.session(session).with(localLogin(administrator)).with(plainHeaderCsrf())
				.header(HttpHeaders.IF_MATCH, generated.getResponse().getHeader(HttpHeaders.ETAG)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview." + "revalid" + "atable").doesNotExist())
				.andExpect(jsonPath("$.preview.confirmed").value(false));
	}

	@Test
	void organisationChangesMakeThePreviewStaleWithoutChangingItsEvaluatedRows() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult generated = createPreview(session, "stale@example.com");
		String location = generated.getResponse().getHeader(HttpHeaders.LOCATION);
		String etag = generated.getResponse().getHeader(HttpHeaders.ETAG);
		JsonNode rows = body(generated).get("rows");

		teams.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(),"Mutation Team", "#123abc");

		MvcResult stale = mockMvc.perform(get(location)
				.session(session).with(localLogin(administrator)).header(HttpHeaders.IF_NONE_MATCH, etag))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.preview.stale").value(true))
				.andExpect(jsonPath("$.preview.confirmable").value(false))
				.andExpect(jsonPath("$.preview." + "revalid" + "atable").doesNotExist())
				.andReturn();
		assertThat(body(stale).get("rows")).isEqualTo(rows);

		String staleEtag = stale.getResponse().getHeader(HttpHeaders.ETAG);
		mockMvc.perform(get(location).session(session).with(localLogin(administrator))
				.header(HttpHeaders.IF_NONE_MATCH, staleEtag))
				.andExpect(status().isNotModified())
				.andExpect(header().string(HttpHeaders.ETAG, staleEtag))
				.andExpect(content().string(""));
	}

	private MvcResult createPreview(MockHttpSession session, String email) throws Exception {
		MvcResult draft = createDraft(session, email);
		String location = draft.getResponse().getHeader(HttpHeaders.LOCATION);
		MvcResult saved = mockMvc.perform(put(location)
				.session(session).with(localLogin(administrator)).with(csrf())
				.header(HttpHeaders.IF_MATCH, draft.getResponse().getHeader(HttpHeaders.ETAG))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
						"jobRoleNameTemplate":"{Role}","fixedIsAdmin":true},"existingEmailStrategy":"ERROR"}
						"""))
				.andExpect(status().isOk())
				.andReturn();
		return mockMvc.perform(post(location + "/previews")
				.session(session).with(localLogin(administrator)).with(plainHeaderCsrf())
				.header(HttpHeaders.IF_MATCH, saved.getResponse().getHeader(HttpHeaders.ETAG)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview.valid").value(true))
				.andExpect(jsonPath("$.preview." + "revalid" + "atable").doesNotExist())
				.andReturn();
	}

	private MvcResult createDraft(MockHttpSession session, String email) throws Exception {
		return mockMvc.perform(multipart("/api/imports/users/drafts")
				.file(csv(email))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8)))
				.session(session).with(localLogin(administrator)).with(csrf()))
				.andExpect(status().isCreated())
				.andReturn();
	}

	private static MockMultipartFile csv(String email) {
		return new MockMultipartFile("file", "users.csv", "text/csv",
				("Name,Email,Role\nImported," + email + ",Current Role\n").getBytes(StandardCharsets.UTF_8));
	}

	private JsonNode body(MvcResult result) throws Exception {
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
		if (body.has("draft")) return body.get("draft");
		if (body.has("preview")) return body.get("preview");
		return body;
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

	private static RequestPostProcessor localLogin(User user) {
		Instant now = Instant.parse("2026-10-30T10:00:00Z");
		OidcIdToken token = new OidcIdToken("preview-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", user.getId().toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(
				user.getId(), new DefaultOidcUser(Set.of(), token)));
	}
}
