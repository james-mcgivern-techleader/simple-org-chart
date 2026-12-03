package com.jm.simpleorgchart.userimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.SimpleOrgChartApplication;
import com.jm.simpleorgchart.auth.CsrfResponse;
import com.jm.simpleorgchart.auth.LocalOidcUser;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Testcontainers
class UserImportConfirmationRestartTests extends PostgresIntegrationTest {

	private static final Instant RECEIPT_TIME = Instant.parse("2026-10-30T12:00:00Z");
	private static final UUID ADMINISTRATOR_ID = UUID.fromString("019b2000-0000-7000-8000-000000000301");
	private static final UUID CURRENT_TEAM_ID = UUID.fromString("019b2000-0000-7000-8000-000000000302");
	private static final UUID CURRENT_ROLE_ID = UUID.fromString("019b2000-0000-7000-8000-000000000303");
	private static final String IDEMPOTENCY_KEY = "019b2000-0000-7000-8000-000000000304";

	@Test
	void replayAfterApplicationRestartUsesThePersistedReceiptWithoutAnyOrganisationWrite() throws Exception {
		Preview preview;
		String initialBody;
		DatabaseSnapshot afterInitialConfirmation;

		try (ConfigurableApplicationContext firstContext = startApplication()) {
			JdbcTemplate jdbcTemplate = firstContext.getBean(JdbcTemplate.class);
			JsonMapper jsonMapper = firstContext.getBean(JsonMapper.class);
			MockMvc mockMvc = mockMvc(firstContext);
			resetAndSeedDatabase(jdbcTemplate);

			MockHttpSession originalSession = new MockHttpSession();
			preview = createPreview(mockMvc, jsonMapper, originalSession);
			MvcResult initial = confirmResult(mockMvc, jsonMapper, originalSession, preview);
			assertThat(initial.getResponse().getStatus()).isEqualTo(200);
			initialBody = initial.getResponse().getContentAsString();
			assertConfirmationBody(jsonMapper, initialBody, preview.id());

			assertExactAppliedOrganisation(jdbcTemplate, preview);
			MvcResult confirmedPreview = mockMvc.perform(get("/api/imports/users/previews/{previewId}", preview.id())
					.session(originalSession)
					.with(localLogin()))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.preview.confirmed").value(true))
					.andExpect(jsonPath("$.preview.confirmable").value(false))
					.andExpect(jsonPath("$.preview.stale").value(true))
					.andReturn();
			assertPreviewEtag(jsonMapper, confirmedPreview, preview.id(), 0, 1, true);
			afterInitialConfirmation = databaseSnapshot(jdbcTemplate);
		}

		try (ConfigurableApplicationContext restartedContext = startApplication()) {
			JdbcTemplate jdbcTemplate = restartedContext.getBean(JdbcTemplate.class);
			JsonMapper jsonMapper = restartedContext.getBean(JsonMapper.class);
			MockMvc mockMvc = mockMvc(restartedContext);
			DatabaseSnapshot beforeReplay = databaseSnapshot(jdbcTemplate);
			assertThat(beforeReplay).isEqualTo(afterInitialConfirmation);

			MvcResult replay = confirmResult(mockMvc, jsonMapper, new MockHttpSession(), preview);

			assertThat(replay.getResponse().getStatus()).isEqualTo(200);
			assertThat(replay.getResponse().getContentAsString()).isEqualTo(initialBody);
			assertConfirmationBody(jsonMapper, replay.getResponse().getContentAsString(), preview.id());
			assertThat(databaseSnapshot(jdbcTemplate)).isEqualTo(beforeReplay);
			assertExactAppliedOrganisation(jdbcTemplate, preview);
		}
	}

	private ConfigurableApplicationContext startApplication() {
		return new SpringApplicationBuilder(SimpleOrgChartApplication.class, FixedClockConfiguration.class)
				.web(WebApplicationType.SERVLET)
				.run(
						"--spring.datasource.url=" + POSTGRESQL.getJdbcUrl(),
						"--spring.datasource.username=" + POSTGRESQL.getUsername(),
						"--spring.datasource.password=" + POSTGRESQL.getPassword(),
						"--app.security.oidc.issuer=https://issuer.example.test",
						"--app.security.oidc.authorization-uri=https://browser.example.test/authorize",
						"--app.security.oidc.token-uri=http://oidc:8080/token",
						"--app.security.oidc.user-info-uri=http://oidc:8080/userinfo",
						"--app.security.oidc.jwk-set-uri=http://oidc:8080/jwks",
						"--app.security.oidc.end-session-uri=https://browser.example.test/logout",
						"--app.security.oidc.client-id=simple-org-chart",
						"--app.security.oidc.client-secret=test-secret",
						"--app.security.oidc.scopes=openid,profile,email",
						"--app.security.oidc.redirect-uri={baseUrl}/login/oauth2/code/{registrationId}",
						"--server.servlet.session.cookie.secure=false",
						"--server.port=0");
	}

	private static MockMvc mockMvc(ConfigurableApplicationContext context) {
		return MockMvcBuilders.webAppContextSetup((WebApplicationContext) context)
				.apply(springSecurity())
				.build();
	}

	private static void resetAndSeedDatabase(JdbcTemplate jdbcTemplate) {
		jdbcTemplate.update("DELETE FROM user_import_confirmation_receipt");
		com.jm.simpleorgchart.ConfiguredApplicationTestSupport.resetBaseline(jdbcTemplate);
		jdbcTemplate.update("DELETE FROM user_identity");
		jdbcTemplate.update("DELETE FROM app_user_role");
		jdbcTemplate.update("DELETE FROM app_user");
		jdbcTemplate.update("DELETE FROM org_position");
		jdbcTemplate.update("DELETE FROM team");
		jdbcTemplate.update("DELETE FROM job_role");
		jdbcTemplate.update("INSERT INTO job_role (id, name) VALUES (?, ?)", CURRENT_ROLE_ID, "Current Role");
		jdbcTemplate.update("INSERT INTO team (id, name, colour) VALUES (?, ?, ?)",
				CURRENT_TEAM_ID, "Current Team", "#112233");
        jdbcTemplate.update("INSERT INTO org_position (id, manager_position_id, team_id, job_role_id, row_version) VALUES (?, NULL, ?, ?, 0)", ImportTestFixtures.positionId(ADMINISTRATOR_ID), CURRENT_TEAM_ID, CURRENT_ROLE_ID);
        jdbcTemplate.update("INSERT INTO app_user (id, full_name, email, position_id, supplier_name, onboarding_state, row_version) VALUES (?, ?, ?, ?, NULL, 'COMPLETE', 0)", ADMINISTRATOR_ID, "Restart Administrator", "restart-admin@example.com", ImportTestFixtures.positionId(ADMINISTRATOR_ID));
		jdbcTemplate.update("INSERT INTO app_user_role (user_id, role) VALUES (?, 'ADMIN'), (?, 'USER')",
				ADMINISTRATOR_ID, ADMINISTRATOR_ID);
	}

	private static Preview createPreview(MockMvc mockMvc, JsonMapper jsonMapper, MockHttpSession session)
			throws Exception {
		String csv = """
				Name,Email,Job,Manager,Team,Supplier,Admin
				Restart User,restarted@example.com,Restart Role,restart-admin@example.com,Restart Team,External Partner,true
				""";
		MvcResult draft = mockMvc.perform(withCsrf(mockMvc, jsonMapper, multipart("/api/imports/users/drafts")
				.file(new MockMultipartFile("file", "users.csv", "text/csv",
						csv.getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("settings", "", MediaType.APPLICATION_JSON_VALUE,
						"{\"firstRow\":\"HEADER\"}".getBytes(StandardCharsets.UTF_8)))
				.session(session)
				.with(localLogin())))
				.andExpect(status().isCreated())
				.andReturn();
		String location = draft.getResponse().getHeader(HttpHeaders.LOCATION);
		ObjectNode draftSettings = (ObjectNode) jsonMapper.readTree(settings());
		draftSettings.remove("firstRow");
		MvcResult saved = mockMvc.perform(withCsrf(mockMvc, jsonMapper, put(location)
				.session(session)
				.with(localLogin())
				.header(HttpHeaders.IF_MATCH, draft.getResponse().getHeader(HttpHeaders.ETAG))
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsBytes(draftSettings))))
				.andExpect(status().isOk())
				.andReturn();
		MvcResult result = mockMvc.perform(withCsrf(mockMvc, jsonMapper, post(location + "/previews")
				.session(session)
				.with(localLogin())
				.header(HttpHeaders.IF_MATCH, saved.getResponse().getHeader(HttpHeaders.ETAG))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.preview.valid").value(true))
				.andExpect(jsonPath("$.preview.confirmed").value(false))
				.andExpect(jsonPath("$.preview.confirmable").value(true))
				.andExpect(jsonPath("$.preview.capturedOrganisationRevision").value(0))
				.andExpect(jsonPath("$.preview.currentOrganisationRevision").value(0))
				.andExpect(jsonPath("$.preview.summary.totalRows").value(1))
				.andExpect(jsonPath("$.preview.summary.createRows").value(1))
				.andExpect(jsonPath("$.preview.summary.newTeams").value(1))
				.andExpect(jsonPath("$.preview.summary.newJobRoles").value(1))
				.andReturn();
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("preview");
		UUID previewId = UUID.fromString(body.get("id").stringValue());
		String expectedEtag = expectedPreviewEtag(previewId, 0L, 0L, false);
		assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo(expectedEtag);
		assertThat(body.has("etag")).isFalse();
		return new Preview(previewId, expectedEtag);
	}

	private static MvcResult confirmResult(
			MockMvc mockMvc,
			JsonMapper jsonMapper,
			MockHttpSession session,
			Preview preview) throws Exception {
		return mockMvc.perform(withCsrf(mockMvc, jsonMapper,
				post("/api/imports/users/previews/{previewId}/confirmations", preview.id())
						.session(session)
						.with(localLogin())
						.header(HttpHeaders.IF_MATCH, preview.etag())
						.header("Idempotency-Key", IDEMPOTENCY_KEY)))
				.andReturn();
	}

	private static <T extends org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<T>> T
			withCsrf(MockMvc mockMvc, JsonMapper jsonMapper, T request) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andReturn();
		CsrfResponse response = jsonMapper.readValue(result.getResponse().getContentAsByteArray(), CsrfResponse.class);
		Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
		request.cookie(cookie);
		request.header(response.headerName(), response.token());
		return request;
	}

	private static void assertConfirmationBody(JsonMapper jsonMapper, String actual, UUID previewId)
			throws Exception {
		ObjectNode expected = jsonMapper.createObjectNode()
				.put("previewId", previewId.toString())
				.put("organisationRevision", 1);
		expected.putObject("summary")
				.put("createdUsers", 1)
				.put("updatedUsers", 0)
				.put("createdJobRoles", 1)
				.put("createdTeams", 1);
		assertThat(actual).isEqualTo(jsonMapper.writeValueAsString(expected));
	}

	private static void assertPreviewEtag(
			JsonMapper jsonMapper,
			MvcResult result,
			UUID previewId,
			long capturedRevision,
			long currentRevision,
			boolean confirmed) throws Exception {
		String expected = expectedPreviewEtag(previewId, capturedRevision, currentRevision, confirmed);
		JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("preview");
		assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo(expected);
		assertThat(body.has("etag")).isFalse();
	}

	private static void assertExactAppliedOrganisation(JdbcTemplate jdbcTemplate, Preview preview) {
		assertThat(userGraph(jdbcTemplate)).containsExactly(
				new UserGraphRow("Restart Administrator", "restart-admin@example.com", null,
						"Current Team", "Current Role", null, "COMPLETE", "ADMIN,USER"),
				new UserGraphRow("Restart User", "restarted@example.com", "restart-admin@example.com",
						"Restart Team", "Restart Role", "External Partner", "PROFILE_PENDING", "ADMIN,USER"));
		assertThat(teams(jdbcTemplate)).containsExactly(
				new TeamRow("Current Team", "#112233"),
				new TeamRow("Restart Team", "#ffffff"));
		assertThat(jobRoles(jdbcTemplate)).containsExactly("Current Role", "Restart Role");
		assertThat(receipts(jdbcTemplate)).containsExactly(new ReceiptRow(
				ADMINISTRATOR_ID,
				UUID.fromString(IDEMPOTENCY_KEY),
				expectedFingerprint(preview.id(), preview.etag()),
				preview.id(),
				1,
				0,
				1,
				1,
				1,
				RECEIPT_TIME));
		assertThat(committedRevision(jdbcTemplate)).isEqualTo(1);
	}

	private static List<UserGraphRow> userGraph(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.query("""
				SELECT u.full_name, u.email, manager.email AS manager_email,
				       team.name AS team_name, job_role.name AS job_role_name,
				       u.supplier_name, u.onboarding_state,
				       string_agg(user_role.role, ',' ORDER BY user_role.role) AS roles
				FROM app_user u
				LEFT JOIN org_position position ON position.id = u.position_id
				LEFT JOIN app_user manager ON manager.position_id = position.manager_position_id
				LEFT JOIN team ON team.id = position.team_id
				LEFT JOIN job_role ON job_role.id = position.job_role_id
				JOIN app_user_role user_role ON user_role.user_id = u.id
				GROUP BY u.id, u.full_name, u.email, manager.email, team.name, job_role.name,
				         u.supplier_name, u.onboarding_state
				ORDER BY u.email
				""", (resultSet, row) -> new UserGraphRow(
				resultSet.getString("full_name"),
				resultSet.getString("email"),
				resultSet.getString("manager_email"),
				resultSet.getString("team_name"),
				resultSet.getString("job_role_name"),
				resultSet.getString("supplier_name"),
				resultSet.getString("onboarding_state"),
				resultSet.getString("roles")));
	}

	private static List<TeamRow> teams(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.query("SELECT name, colour FROM team ORDER BY name",
				(resultSet, row) -> new TeamRow(resultSet.getString("name"), resultSet.getString("colour")));
	}

	private static List<String> jobRoles(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.queryForList("SELECT name FROM job_role ORDER BY name", String.class);
	}

	private static List<ReceiptRow> receipts(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.query("""
				SELECT actor_id, idempotency_key, encode(request_fingerprint, 'hex') AS fingerprint,
				       preview_id, created_users, updated_users, created_job_roles, created_teams,
				       organisation_revision, created_at
				FROM user_import_confirmation_receipt
				ORDER BY actor_id, idempotency_key
				""", (resultSet, row) -> new ReceiptRow(
				resultSet.getObject("actor_id", UUID.class),
				resultSet.getObject("idempotency_key", UUID.class),
				resultSet.getString("fingerprint"),
				resultSet.getObject("preview_id", UUID.class),
				resultSet.getInt("created_users"),
				resultSet.getInt("updated_users"),
				resultSet.getInt("created_job_roles"),
				resultSet.getInt("created_teams"),
				resultSet.getLong("organisation_revision"),
				resultSet.getTimestamp("created_at").toInstant()));
	}

	private static DatabaseSnapshot databaseSnapshot(JdbcTemplate jdbcTemplate) {
		return new DatabaseSnapshot(
				jdbcTemplate.queryForObject("""
						SELECT organisation_revision, owner_user_id, job_role_id, team_id, step
						FROM application_setup WHERE id = 1
						""", (resultSet, row) -> new SetupRow(
						resultSet.getLong("organisation_revision"),
						resultSet.getObject("owner_user_id", UUID.class),
						resultSet.getObject("job_role_id", UUID.class),
						resultSet.getObject("team_id", UUID.class),
						resultSet.getString("step"))),
				jdbcTemplate.query("""
						SELECT u.id, full_name, email, position.manager_position_id AS manager_id, position.team_id, position.job_role_id,
						       supplier_name, onboarding_state, u.row_version
						FROM app_user u LEFT JOIN org_position position ON position.id = u.position_id ORDER BY u.id
						""", (resultSet, row) -> new DatabaseUser(
						resultSet.getObject("id", UUID.class),
						resultSet.getString("full_name"),
						resultSet.getString("email"),
						resultSet.getObject("manager_id", UUID.class),
						resultSet.getObject("team_id", UUID.class),
						resultSet.getObject("job_role_id", UUID.class),
						resultSet.getString("supplier_name"),
						resultSet.getString("onboarding_state"),
						resultSet.getLong("row_version"))),
				jdbcTemplate.query("SELECT user_id, role FROM app_user_role ORDER BY user_id, role",
						(resultSet, row) -> new DatabaseUserRole(
								resultSet.getObject("user_id", UUID.class), resultSet.getString("role"))),
				jdbcTemplate.query("SELECT id, name, colour FROM team ORDER BY id",
						(resultSet, row) -> new DatabaseTeam(
								resultSet.getObject("id", UUID.class), resultSet.getString("name"),
								resultSet.getString("colour"))),
				jdbcTemplate.query("SELECT id, name FROM job_role ORDER BY id",
						(resultSet, row) -> new DatabaseJobRole(
								resultSet.getObject("id", UUID.class), resultSet.getString("name"))),
				jdbcTemplate.query("SELECT id, user_id, issuer, subject FROM user_identity ORDER BY id",
						(resultSet, row) -> new DatabaseIdentity(
								resultSet.getObject("id", UUID.class),
								resultSet.getObject("user_id", UUID.class),
								resultSet.getString("issuer"),
								resultSet.getString("subject"))),
				receipts(jdbcTemplate),
				List.of("organisation_change_set", "organisation_change_event", "organisation_history_checkpoint",
						"organisation_history_checkpoint_fragment", "organisation_history_cursor").stream()
						.map(table -> jdbcTemplate.queryForObject(
								"SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]') FROM " + table + " t",
								String.class)).toList());
	}

	private static long committedRevision(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.queryForObject(
				"SELECT organisation_revision FROM application_setup WHERE id = 1", Long.class);
	}

	private static String settings() {
		return """
				{
				  "firstRow": "HEADER",
				  "mappings": {
				    "fullNameTemplate": "{Name}",
				    "emailTemplate": "{Email}",
				    "jobRoleNameTemplate": "{Job}",
				    "managerEmailTemplate": "{Manager}",
				    "teamNameTemplate": "{Team}",
				    "supplierNameTemplate": "{Supplier}",
				    "isAdminColumn": "Admin"
				  },
				  "existingEmailStrategy": "ERROR"
				}
				""";
	}

	private static RequestPostProcessor localLogin() {
		Instant now = Instant.parse("2026-10-30T10:00:00Z");
		OidcIdToken token = new OidcIdToken("restart-token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", ADMINISTRATOR_ID.toString()));
		LocalOidcUser principal = new LocalOidcUser(
				ADMINISTRATOR_ID, new DefaultOidcUser(Set.of(), token));
		return oidcLogin().oidcUser(principal);
	}

	private static String expectedPreviewEtag(
			UUID previewId,
			Long capturedRevision,
			Long currentRevision,
			boolean confirmed) {
		MessageDigest digest = sha256();
		digest.update((byte) 1);
		digest.update(ByteBuffer.allocate(16)
				.putLong(previewId.getMostSignificantBits())
				.putLong(previewId.getLeastSignificantBits())
				.array());
		updateRevision(digest, capturedRevision);
		updateRevision(digest, currentRevision);
		digest.update(confirmed ? (byte) 1 : (byte) 0);
		return '"' + Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest()) + '"';
	}

	private static void updateRevision(MessageDigest digest, Long revision) {
		if (revision == null) {
			digest.update((byte) 0);
			return;
		}
		digest.update((byte) 1);
		digest.update(ByteBuffer.allocate(Long.BYTES).putLong(revision).array());
	}

	private static String expectedFingerprint(UUID previewId, String etag) {
		MessageDigest digest = sha256();
		digest.update((byte) 1);
		updateFramed(digest, previewId.toString());
		updateFramed(digest, etag);
		return HexFormat.of().formatHex(digest.digest());
	}

	private static void updateFramed(MessageDigest digest, String value) {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
		digest.update(bytes);
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock confirmationClock() {
			return Clock.fixed(RECEIPT_TIME, ZoneOffset.UTC);
		}
	}

	private record Preview(UUID id, String etag) {
	}

	private record UserGraphRow(
			String fullName,
			String email,
			String managerEmail,
			String teamName,
			String jobRoleName,
			String supplierName,
			String onboardingState,
			String roles) {
	}

	private record TeamRow(String name, String colour) {
	}

	private record ReceiptRow(
			UUID actorId,
			UUID idempotencyKey,
			String fingerprint,
			UUID previewId,
			int createdUsers,
			int updatedUsers,
			int createdJobRoles,
			int createdTeams,
			long organisationRevision,
			Instant createdAt) {
	}

	private record DatabaseSnapshot(
			SetupRow setup,
			List<DatabaseUser> users,
			List<DatabaseUserRole> roles,
			List<DatabaseTeam> teams,
			List<DatabaseJobRole> jobRoles,
			List<DatabaseIdentity> identities,
			List<ReceiptRow> receipts,
			List<String> history) {
	}

	private record SetupRow(
			long organisationRevision,
			UUID ownerUserId,
			UUID jobRoleId,
			UUID teamId,
			String step) {
	}

	private record DatabaseUser(
			UUID id,
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			String supplierName,
			String onboardingState,
			long rowVersion) {
	}

	private record DatabaseUserRole(UUID userId, String role) {
	}

	private record DatabaseTeam(UUID id, String name, String colour) {
	}

	private record DatabaseJobRole(UUID id, String name) {
	}

	private record DatabaseIdentity(UUID id, UUID userId, String issuer, String subject) {
	}
}
