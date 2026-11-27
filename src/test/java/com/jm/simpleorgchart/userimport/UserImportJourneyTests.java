package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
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
@ConfiguredApplicationTest
@Sql(statements = {
		"DELETE FROM user_import_confirmation_receipt",
		"UPDATE application_setup SET organisation_revision = 0, owner_user_id = NULL, "
				+ "job_role_id = NULL, team_id = NULL, step = 'COMPLETE' WHERE id = 1",
		"DELETE FROM user_identity", "DELETE FROM app_user", "DELETE FROM org_position",
		"DELETE FROM team", "DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class UserImportJourneyTests extends PostgresIntegrationTest {

	private static final String RAW_CSRF_TOKEN_ATTRIBUTE =
			"org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors"
					+ "$CsrfRequestPostProcessor$TestCsrfTokenRepository.TOKEN";
	private static final String SETTINGS = """
			{"mappings":{"fullNameTemplate":"{Name}","emailTemplate":"{Email}",
			 "jobRoleNameTemplate":"Journey role","fixedIsAdmin":false},
			 "existingEmailStrategy":"ERROR"}
			""";

	@Autowired MockMvc mvc;
	@Autowired JsonMapper mapper;
	@Autowired UserRepository users;
	@Autowired JobRoleRepository roles;
	@Autowired com.jm.simpleorgchart.position.PositionRepository positions;
	@Autowired TeamService teams;
	private User administrator;

	@BeforeEach
	void seedAdministrator() {
		JobRole role = roles.saveAndFlush(JobRole.create("Journey role"));
		administrator = ImportTestFixtures.createUser(positions, "Journey administrator",
				EmailAddress.of("journey-admin@example.com"), null, null, role,
				Set.of(UserRole.USER, UserRole.ADMIN));
		administrator.completeProfile();
		administrator = users.saveAndFlush(administrator);
	}

	@Test
	void canonicalJourneyKeepsExactEnvelopesAndDurableConfirmationReplay() throws Exception {
		MockHttpSession session = new MockHttpSession();
		MvcResult empty = mvc.perform(get("/api/imports/users/workflow").session(session).with(login()))
				.andExpect(status().isOk()).andReturn();
		assertThat(json(empty)).isEqualTo(mapper.readTree("{\"kind\":\"empty\"}"));
		assertThat(empty.getResponse().getHeader(HttpHeaders.ETAG)).isNull();

		MvcResult uploaded = upload(session, "Journey user", "journey@example.com", null);
		assertWorkflow(uploaded, "draft");
		MvcResult saved = mvc.perform(put(location(uploaded)).session(session).with(login()).with(csrf())
				.header(HttpHeaders.IF_MATCH, etag(uploaded)).contentType(MediaType.APPLICATION_JSON)
				.content(SETTINGS)).andExpect(status().isOk()).andReturn();
		assertWorkflow(saved, "draft");
		assertThat(etag(saved)).isNotEqualTo(etag(uploaded));

		MvcResult firstPreview = generate(location(uploaded), etag(saved), session);
		assertWorkflow(firstPreview, "preview");
		assertThat(body(firstPreview).at("/summary/createRows").intValue()).isEqualTo(1);

		MvcResult returned = mvc.perform(post(location(firstPreview) + "/drafts").session(session)
				.with(login()).with(plainHeaderCsrf()).header(HttpHeaders.IF_MATCH, etag(firstPreview)))
				.andExpect(status().isCreated()).andReturn();
		assertWorkflow(returned, "draft");
		MvcResult secondPreview = generate(location(returned), etag(returned), session);
		String secondPreviewLocation = location(secondPreview);

		teams.create("Intervening team", "#abcdef");
		MvcResult stale = mvc.perform(get(secondPreviewLocation).session(session).with(login()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.preview.stale").value(true)).andReturn();
		MvcResult revalidated = mvc.perform(post(secondPreviewLocation + "/revalidations").session(session)
				.with(login()).with(plainHeaderCsrf()).header(HttpHeaders.IF_MATCH, etag(stale)))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("preview"))
				.andExpect(jsonPath("$.preview.stale").value(false)).andReturn();
		assertWorkflow(revalidated, "preview");
		assertThat(body(revalidated).get("id").asText()).isNotEqualTo(body(secondPreview).get("id").asText());

		String key = UUID.randomUUID().toString();
		MvcResult confirmed = mvc.perform(post(location(revalidated) + "/confirmations").session(session)
				.with(login()).with(plainHeaderCsrf()).header(HttpHeaders.IF_MATCH, etag(revalidated))
				.header("Idempotency-Key", key)).andExpect(status().isOk()).andReturn();
		assertThat(json(confirmed).propertyNames())
				.containsExactlyInAnyOrder("previewId", "organisationRevision", "summary");
		assertThat(json(confirmed).get("summary").propertyNames())
				.containsExactlyInAnyOrder("createdUsers", "updatedUsers", "createdJobRoles", "createdTeams");

		MvcResult replay = mvc.perform(post(location(revalidated) + "/confirmations")
				.session(new MockHttpSession()).with(login()).with(plainHeaderCsrf())
				.header(HttpHeaders.IF_MATCH, etag(revalidated)).header("Idempotency-Key", key))
				.andExpect(status().isOk()).andReturn();
		assertThat(replay.getResponse().getContentAsString()).isEqualTo(confirmed.getResponse().getContentAsString());

		MvcResult replacement = upload(session, "Replacement user", "replacement@example.com",
				body(revalidated).get("id").asText());
		assertWorkflow(replacement, "draft");
		assertThat(body(replacement).at("/settings/mappings/emailTemplate").asText()).isEqualTo("{Email}");
	}

	@Test
	void everyLegacyImportRouteAndDirectUserPreviewCreationAreUnmapped() throws Exception {
		String id = "00000000-0000-0000-0000-000000000001";
		List<AbstractMockHttpServletRequestBuilder<?>> requests = List.of(
				get("/api/" + "user-import-workflow"), post("/api/" + "user-import-drafts"),
				get("/api/" + "user-import-drafts/" + id), put("/api/" + "user-import-drafts/" + id + "/settings"),
				post("/api/" + "user-import-drafts/" + id + "/previews"), post("/api/" + "user-import-previews"),
				get("/api/" + "user-import-previews/" + id), post("/api/" + "user-import-previews/" + id + "/drafts"),
				post("/api/" + "user-import-previews/" + id + "/revalidations"),
				post("/api/" + "user-import-previews/" + id + "/confirmation"),
				get("/api/" + "organisation-import-workflow"), post("/api/" + "organisation-import-drafts"),
				get("/api/" + "organisation-import-drafts/" + id),
				put("/api/" + "organisation-import-drafts/" + id + "/resolutions"),
				post("/api/" + "organisation-import-drafts/" + id + "/previews"),
				get("/api/" + "organisation-import-previews/" + id),
				post("/api/" + "organisation-import-previews/" + id + "/drafts"),
				post("/api/" + "organisation-import-previews/" + id + "/revalidations"),
				post("/api/" + "organisation-import-previews/" + id + "/confirmation"),
				post("/api/imports/users/previews"));
		for (var request : requests) {
			request.with(login()).with(csrf());
			mvc.perform(request).andExpect(status().isNotFound());
		}
	}

	private MvcResult upload(MockHttpSession session, String name, String email, String inheritFromPreviewId)
			throws Exception {
		String settings = inheritFromPreviewId == null ? "{\"firstRow\":\"HEADER\"}"
				: "{\"firstRow\":\"HEADER\",\"inheritFromPreviewId\":\"" + inheritFromPreviewId + "\"}";
		return mvc.perform(multipart("/api/imports/users/drafts")
				.file(new MockMultipartFile("file", "users.csv", "text/csv",
						("Name,Email\n" + name + "," + email + "\n").getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						settings.getBytes(StandardCharsets.UTF_8)))
				.session(session).with(login()).with(csrf())).andExpect(status().isCreated()).andReturn();
	}

	private MvcResult generate(String draftLocation, String draftEtag, MockHttpSession session) throws Exception {
		return mvc.perform(post(draftLocation + "/previews").session(session).with(login())
				.with(plainHeaderCsrf()).header(HttpHeaders.IF_MATCH, draftEtag))
				.andExpect(status().isCreated()).andReturn();
	}

	private void assertWorkflow(MvcResult result, String kind) throws Exception {
		JsonNode json = json(result);
		assertThat(json.propertyNames()).containsExactlyInAnyOrder("kind", kind);
		assertThat(json.get("kind").asText()).isEqualTo(kind);
		assertThat(json.get(kind).has("etag")).isFalse();
		assertThat(etag(result)).startsWith("\"").endsWith("\"");
	}

	private JsonNode body(MvcResult result) throws Exception {
		JsonNode json = json(result);
		return json.has("draft") ? json.get("draft") : json.get("preview");
	}

	private JsonNode json(MvcResult result) throws Exception {
		return mapper.readTree(result.getResponse().getContentAsByteArray());
	}

	private static String location(MvcResult result) {
		return result.getResponse().getHeader(HttpHeaders.LOCATION);
	}

	private static String etag(MvcResult result) {
		return result.getResponse().getHeader(HttpHeaders.ETAG);
	}

	private RequestPostProcessor login() {
		Instant now = Instant.parse("2026-11-01T10:00:00Z");
		OidcIdToken token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", administrator.getId().toString()));
		return oidcLogin().oidcUser(new LocalOidcUser(
				administrator.getId(), new DefaultOidcUser(Set.of(), token)));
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
